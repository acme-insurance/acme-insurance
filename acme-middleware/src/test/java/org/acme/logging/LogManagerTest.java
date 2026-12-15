package org.acme.logging;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks where the JBoss log manager setting lives: in the Quarkus modules, not in the parent pom.
 */
@QuarkusTest
class LogManagerTest {

    private static final String PROPERTY = "java.util.logging.manager";

    @Test
    void parentSurefireConfigurationDoesNotSetTheLogManager() throws IOException {
        assertThat(Files.readString(Path.of("..", "pom.xml"))).doesNotContain(PROPERTY);
    }

    @Test
    void surefireSetsTheJbossLogManagerInAcmeMiddleware() {
        assertThat(System.getProperty(PROPERTY)).isEqualTo("org.jboss.logmanager.LogManager");
    }

    @Test
    void acmeApiPomHasNoLogManagerOverride() throws IOException {
        assertThat(Files.readString(Path.of("..", "acme-api", "pom.xml"))).doesNotContain(PROPERTY);
    }
}
