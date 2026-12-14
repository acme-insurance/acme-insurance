package org.acme.pricing;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the JBoss log manager is active when surefire runs the tests of this module.
 */
@QuarkusTest
class LogManagerConfigTest {

    @Test
    void surefireSetsTheJbossLogManager() {
        assertThat(System.getProperty("java.util.logging.manager"))
                .isEqualTo("org.jboss.logmanager.LogManager");
    }
}
