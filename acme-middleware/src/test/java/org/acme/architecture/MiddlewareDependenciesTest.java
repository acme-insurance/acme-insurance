package org.acme.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * ADR 0008: acme-middleware depends on no other Acme module. The test reads the class path of
 * the test JVM and fails when an entry is a sibling Acme module.
 */
class MiddlewareDependenciesTest {

    private static final List<String> SIBLINGS = List.of("acme-api", "acme-claims", "acme-pricing", "acme-crm");

    @Test
    void middlewareHasNoSiblingAcmeModuleOnItsClasspath() {
        assertThat(siblingEntries(System.getProperty("java.class.path"))).isEmpty();
    }

    @Test
    void detectsSiblingJarsAndClassDirectories() {
        String sep = File.pathSeparator;
        String classPath = String.join(sep,
                "/repo/acme-middleware/target/classes",
                "/repo/acme-middleware/target/test-classes",
                "/m2/org/acme/acme-api/1.0-SNAPSHOT/acme-api-1.0-SNAPSHOT.jar",
                "/repo/acme-claims/target/classes",
                "/m2/acme-crm.jar",
                "/m2/quarkus-core-1.0.jar");
        assertThat(siblingEntries(classPath)).containsExactly(
                "/m2/org/acme/acme-api/1.0-SNAPSHOT/acme-api-1.0-SNAPSHOT.jar",
                "/repo/acme-claims/target/classes",
                "/m2/acme-crm.jar");
    }

    @Test
    void allowsMiddlewareItself() {
        String classPath = String.join(File.pathSeparator,
                "/repo/acme-middleware/target/classes",
                "/repo/acme-middleware/target/test-classes",
                "/m2/acme-middleware-1.0-SNAPSHOT.jar");
        assertThat(siblingEntries(classPath)).isEmpty();
    }

    private static List<String> siblingEntries(String classPath) {
        return List.of(classPath.split(Pattern.quote(File.pathSeparator))).stream()
                .filter(entry -> !entry.isBlank())
                .filter(MiddlewareDependenciesTest::isSibling)
                .toList();
    }

    private static boolean isSibling(String entry) {
        Path path = Path.of(entry);
        String fileName = String.valueOf(path.getFileName());
        for (String module : SIBLINGS) {
            if (fileName.matches(Pattern.quote(module) + "(-.*)?\\.jar")) {
                return true;
            }
            if (entry.replace('\\', '/').endsWith("/" + module + "/target/classes")) {
                return true;
            }
        }
        return false;
    }
}
