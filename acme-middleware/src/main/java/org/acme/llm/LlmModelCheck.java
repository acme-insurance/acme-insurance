package org.acme.llm;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.BeanManager;

/**
 * Checks at startup that every {@code acme.llm.models.<agent>} setting names an agent of the application.
 */
@ApplicationScoped
public class LlmModelCheck {

    private static final String REGISTER_AI_SERVICE = "io.quarkiverse.langchain4j.RegisterAiService";

    private final LlmConfig config;
    private final BeanManager beans;

    /**
     * Creates the check.
     *
     * @param config the LLM configuration
     * @param beans finds the agents of the application
     */
    public LlmModelCheck(LlmConfig config, BeanManager beans) {
        this.config = config;
        this.beans = beans;
    }

    /**
     * Runs the check when the application starts.
     *
     * @param event the startup event
     */
    void onStart(@Observes StartupEvent event) {
        Set<String> agents = beans.getBeans(Object.class, Any.Literal.INSTANCE).stream()
                .flatMap(bean -> bean.getTypes().stream())
                .filter(type -> type instanceof Class<?> c && c.isInterface() && isAiService(c))
                .map(type -> ((Class<?>) type).getSimpleName())
                .collect(Collectors.toSet());
        check(config, agents);
    }

    /**
     * Whether the interface is an AI Service. The annotation is matched by name: middleware does not depend on the
     * Quarkus LangChain4j extension at compile time.
     */
    private static boolean isAiService(Class<?> type) {
        return Arrays.stream(type.getAnnotations())
                .anyMatch(annotation -> annotation.annotationType().getName().equals(REGISTER_AI_SERVICE));
    }

    /**
     * Fails when a setting names something that is not an agent.
     *
     * @param config the LLM configuration
     * @param agents the names of the agents of the application
     * @throws IllegalStateException naming the first unknown setting
     */
    public static void check(LlmConfig config, Set<String> agents) {
        for (String agent : new TreeSet<>(config.models().keySet())) {
            if (!agents.contains(agent)) {
                throw new IllegalStateException("acme.llm.models." + agent + " names no agent of this application. "
                        + "The agents are " + new TreeSet<>(agents));
            }
        }
    }
}
