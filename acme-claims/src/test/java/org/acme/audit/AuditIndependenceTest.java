package org.acme.audit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the audit log component and its tests do not depend on the claims application logic.
 */
class AuditIndependenceTest {

    private static final String CLAIMS_PACKAGE = "org.acme." + "claims";

    private static List<Path> javaFiles(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }

    @Test
    void auditTestsUseNoClaimsClass() throws IOException {
        List<Path> files = javaFiles(Path.of("src/test/java/org/acme/audit"));

        assertThat(files).isNotEmpty();
        for (Path file : files) {
            assertThat(Files.readString(file)).as(file.toString()).doesNotContain(CLAIMS_PACKAGE);
        }
    }

    @Test
    void auditMainCodeUsesNoClaimsClass() throws IOException {
        List<Path> files = javaFiles(Path.of("src/main/java/org/acme/audit"));

        assertThat(files).isNotEmpty();
        for (Path file : files) {
            assertThat(Files.readString(file)).as(file.toString()).doesNotContain(CLAIMS_PACKAGE);
        }
    }
}
