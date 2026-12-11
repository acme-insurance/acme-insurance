package org.acme.promptversion;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Objects;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Prompt versions computed as a SHA-256 hash of the message templates. The methods are read in name order, so the
 * version does not depend on the order of declaration.
 */
@ApplicationScoped
public class HashedPromptVersions implements PromptVersions {

    private static final char SEPARATOR = '\u0000';

    @Override
    public String of(Class<?> agent) {
        Objects.requireNonNull(agent, "agent");
        MessageDigest digest = newDigest();
        Arrays.stream(agent.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(SystemMessage.class)
                        || method.isAnnotationPresent(UserMessage.class))
                .sorted(Comparator.comparing(Method::getName)
                        .thenComparing(method -> Arrays.toString(method.getParameterTypes())))
                .forEach(method -> {
                    update(digest, method.getName());
                    update(digest, system(method));
                    update(digest, user(method));
                });
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String system(Method method) {
        SystemMessage annotation = method.getAnnotation(SystemMessage.class);
        return annotation == null ? "" : String.join(annotation.delimiter(), annotation.value());
    }

    private static String user(Method method) {
        UserMessage annotation = method.getAnnotation(UserMessage.class);
        return annotation == null ? "" : String.join(annotation.delimiter(), annotation.value());
    }

    private static void update(MessageDigest digest, String text) {
        digest.update(text.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) SEPARATOR);
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
