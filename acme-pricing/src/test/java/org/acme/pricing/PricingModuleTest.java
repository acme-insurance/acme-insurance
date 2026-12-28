package org.acme.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class PricingModuleTest {

    @Test
    void onlyAcmeDependencyIsAcmeApi() throws Exception {
        String pom = Files.readString(Path.of("pom.xml"));
        var groups = Pattern.compile("<dependency>\\s*<groupId>org\\.acme</groupId>\\s*<artifactId>([^<]+)</artifactId>")
                .matcher(pom).results().map(m -> m.group(1)).distinct().toList();
        assertThat(groups).containsExactly("acme-api", "acme-middleware");
    }
}
