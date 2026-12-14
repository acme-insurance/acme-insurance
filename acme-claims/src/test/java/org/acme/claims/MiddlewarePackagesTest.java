package org.acme.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * ADR 0008: the audit and prompt version packages live only in acme-middleware. The test scans
 * the classes compiled in acme-claims and fails when one is in those packages.
 */
class MiddlewarePackagesTest {

    private static final List<String> MIDDLEWARE_PACKAGES = List.of("org/acme/audit", "org/acme/promptversion");

    @Test
    void claimsDoesNotContainMiddlewareClasses() throws IOException, URISyntaxException {
        Path classes = Path.of(ClaimEntity.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertThat(classes).isDirectory();
        assertThat(offendingClasses(classes)).isEmpty();
    }

    @Test
    void detectsClassesInMiddlewarePackages(@org.junit.jupiter.api.io.TempDir Path dir) throws IOException {
        Files.createDirectories(dir.resolve("org/acme/audit"));
        Files.createFile(dir.resolve("org/acme/audit/AuditLog.class"));
        Files.createDirectories(dir.resolve("org/acme/claims"));
        Files.createFile(dir.resolve("org/acme/claims/Claim.class"));
        assertThat(offendingClasses(dir)).containsExactly("org/acme/audit/AuditLog.class");
    }

    private static List<String> offendingClasses(Path classes) throws IOException {
        try (Stream<Path> files = Files.walk(classes)) {
            return files.filter(p -> p.toString().endsWith(".class"))
                    .map(p -> classes.relativize(p).toString().replace('\\', '/'))
                    .filter(name -> MIDDLEWARE_PACKAGES.stream().anyMatch(pkg -> name.startsWith(pkg + "/")))
                    .toList();
        }
    }
}
