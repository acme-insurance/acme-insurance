package org.acme.pricing;

import java.nio.file.Path;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the pom.xml of this module sets the JBoss log manager in its own surefire configuration,
 * without relying on the parent pom.xml.
 */
class LogManagerConfigTest {

    @Test
    void surefireSetsTheJbossLogManager() throws Exception {
        Document pom = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(Path.of("pom.xml").toFile());

        String manager = (String) XPathFactory.newInstance().newXPath().evaluate(
                "/project/build/plugins/plugin[artifactId='maven-surefire-plugin']"
                        + "/configuration/systemPropertyVariables/*[local-name()='java.util.logging.manager']",
                pom, XPathConstants.STRING);

        assertThat(manager.trim()).isEqualTo("org.jboss.logmanager.LogManager");
    }
}
