package org.acme.crm;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class CrmDependenciesTest {

    private static final Pattern DEPENDENCY = Pattern
            .compile("<dependency>\\s*<groupId>org\\.acme</groupId>\\s*<artifactId>([^<]+)</artifactId>");

    @Test
    void ac1_theOnlyAcmeDependenciesAreAcmeApiAndAcmeMiddleware() throws Exception {
        String pom = Files.readString(Path.of("pom.xml"));
        Matcher matcher = DEPENDENCY.matcher(pom);
        List<String> acmeDependencies = matcher.results().map(result -> result.group(1)).distinct().toList();

        assertThat(acmeDependencies).containsExactly("acme-api", "acme-middleware");
    }
}
