package org.acme.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

/**
 * Checks the JBoss log manager is set by the surefire configuration of this module itself,
 * not only inherited from the parent pom.
 */
@QuarkusTest
class LogManagerTest {

    @Test
    void ac2_surefireSetsTheJbossLogManager() {
        assertThat(System.getProperty("java.util.logging.manager")).isEqualTo("org.jboss.logmanager.LogManager");
    }

    @Test
    void ac2_modulePomDeclaresTheJbossLogManager() throws Exception {
        var pom = Path.of(System.getProperty("basedir", "."), "pom.xml");
        try (var in = Files.newInputStream(pom)) {
            var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
            var values = document.getElementsByTagName("java.util.logging.manager");
            assertThat(values.getLength()).isEqualTo(1);
            assertThat(values.item(0).getTextContent().trim()).isEqualTo("org.jboss.logmanager.LogManager");
        }
    }
}
