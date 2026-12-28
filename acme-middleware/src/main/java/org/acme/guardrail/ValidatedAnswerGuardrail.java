package org.acme.guardrail;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Output guardrail that reads an answer into the return type of the AI Service method and applies the Bean
 * Validation constraints of that record. It asks the model again, naming the invalid fields.
 *
 * <p>
 * When the invocation context has no return type, the type is read from the AI Service method. Overloads with the
 * same name and argument count must share a return type.
 */
@ApplicationScoped
public class ValidatedAnswerGuardrail implements OutputGuardrail {

    private final ObjectMapper mapper;

    private final Validator validator;

    private final Function<String, Class<?>> interfaceLookup;

    private final Map<MethodKey, Type> returnTypes = new ConcurrentHashMap<>();

    /**
     * Creates the guardrail.
     *
     * @param mapper the JSON mapper used to read the answer
     * @param validator the Bean Validation validator
     */
    @Inject
    public ValidatedAnswerGuardrail(ObjectMapper mapper, Validator validator) {
        this(mapper, validator, ValidatedAnswerGuardrail::loadInterface);
    }

    /**
     * Creates the guardrail with its own lookup of the AI Service interface.
     *
     * @param mapper the JSON mapper used to read the answer
     * @param validator the Bean Validation validator
     * @param interfaceLookup finds an AI Service interface by name
     */
    ValidatedAnswerGuardrail(ObjectMapper mapper, Validator validator, Function<String, Class<?>> interfaceLookup) {
        this.mapper = mapper;
        this.validator = validator;
        this.interfaceLookup = interfaceLookup;
    }

    @Override
    public OutputGuardrailResult validate(OutputGuardrailRequest request) {
        Type type = returnType(request.requestParams().invocationContext());
        Object answer;
        try {
            answer = mapper.readValue(stripCodeFence(request.responseFromLLM().aiMessage().text()),
                    mapper.constructType(type));
        } catch (JacksonException e) {
            return reprompt("The answer is not valid JSON",
                    "The answer is not valid JSON. Answer again with only a JSON object.");
        }
        if (answer == null) {
            return reprompt("The answer is empty", "The answer is empty. Answer again with a JSON object.");
        }
        Set<ConstraintViolation<Object>> violations = validator.validate(answer);
        if (!violations.isEmpty()) {
            Set<String> fields = new TreeSet<>();
            violations.forEach(violation -> fields.add(violation.getPropertyPath().toString()));
            String names = String.join(", ", fields);
            return reprompt("The answer breaks the constraints of: " + names,
                    "These fields are invalid: " + names + ". Answer again with only a JSON object with valid values "
                            + "for them.");
        }
        return successWithResult(answer);
    }

    /**
     * Quarkus LangChain4j does not fill the return type of the invocation context, so it is read from the AI Service
     * method when it is missing. The result is cached per method and argument count. A failed lookup is not cached.
     */
    private Type returnType(InvocationContext context) {
        Type type = context.methodReturnType();
        if (type != null) {
            return type;
        }
        MethodKey key = new MethodKey(context.interfaceName(), context.methodName(), context.methodArguments().size());
        return returnTypes.computeIfAbsent(key, this::findReturnType);
    }

    private Type findReturnType(MethodKey key) {
        Class<?> service = interfaceLookup.apply(key.interfaceName());
        Set<Type> types = new HashSet<>();
        for (Method method : service.getMethods()) {
            if (method.getName().equals(key.methodName()) && method.getParameterCount() == key.argumentCount()) {
                types.add(method.getGenericReturnType());
            }
        }
        if (types.size() > 1) {
            throw new IllegalStateException("Cannot find the return type of " + key.interfaceName() + "."
                    + key.methodName() + ": the overloads with " + key.argumentCount()
                    + " arguments have different return types");
        }
        if (types.isEmpty()) {
            throw new IllegalStateException(
                    "Cannot find the return type of " + key.interfaceName() + "." + key.methodName());
        }
        return types.iterator().next();
    }

    private static Class<?> loadInterface(String name) {
        try {
            return Class.forName(name, false, Thread.currentThread().getContextClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("AI Service not found: " + name, e);
        }
    }

    private record MethodKey(String interfaceName, String methodName, int argumentCount) {
    }

    private static String stripCodeFence(String text) {
        String trimmed = text == null ? "" : text.strip();
        if (trimmed.startsWith("```")) {
            int firstLine = trimmed.indexOf('\n');
            int end = trimmed.lastIndexOf("```");
            if (firstLine > 0 && end > firstLine) {
                return trimmed.substring(firstLine + 1, end).strip();
            }
        }
        return trimmed;
    }
}
