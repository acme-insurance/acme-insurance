package org.acme.claims.llm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoHandWrittenTimeoutTest {

    private static List<Path> mainSources() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            return files.filter(f -> f.toString().endsWith(".java")).toList();
        }
    }

    @Test
    void ac5LlmCallsIsGone() throws IOException {
        assertThat(Path.of("src/main/java/org/acme/claims/llm/LlmCalls.java")).doesNotExist();
        for (Path file : mainSources()) {
            assertThat(Files.readString(file)).as(file.toString()).doesNotContain("LlmCalls");
        }
    }

    @Test
    void ac5NoLlmClassTakesAnExecutorService() throws IOException {
        for (Path file : mainSources()) {
            if (file.getFileName().toString().startsWith("Llm")) {
                assertThat(Files.readString(file)).as(file.toString()).doesNotContain("ExecutorService");
            }
        }
    }
}
