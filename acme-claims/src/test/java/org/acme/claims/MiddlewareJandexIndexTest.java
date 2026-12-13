package org.acme.claims;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URL;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the jars of {@code acme-middleware} carry a Jandex index and no {@code beans.xml}.
 */
class MiddlewareJandexIndexTest {

    private static List<String> middlewareResources(String name) throws IOException {
        return Collections.list(Thread.currentThread().getContextClassLoader().getResources(name)).stream()
                .map(URL::toString)
                .filter(url -> url.contains("acme-middleware"))
                .toList();
    }

    @Test
    void mainJarHasJandexIndex() throws IOException {
        assertThat(middlewareResources("META-INF/jandex.idx"))
                .anyMatch(url -> url.contains("acme-middleware") && !url.contains("-tests"));
    }

    @Test
    void testJarHasJandexIndex() throws IOException {
        assertThat(middlewareResources("META-INF/jandex.idx"))
                .anyMatch(url -> url.contains("-tests"));
    }

    @Test
    void noBeansXmlInMiddleware() throws IOException {
        assertThat(middlewareResources("META-INF/beans.xml")).isEmpty();
    }
}
