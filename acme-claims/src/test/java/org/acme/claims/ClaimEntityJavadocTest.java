package org.acme.claims;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the Javadoc of the decision fields of {@link ClaimEntity}, read from its source.
 */
class ClaimEntityJavadocTest {

    private static final Path SOURCE = Path.of("src/main/java/org/acme/claims/ClaimEntity.java");

    @Test
    void decisionAdjusterAndRationaleAreNullUntilDecided() throws IOException {
        assertThat(javadocOf("decisionAdjuster")).contains("null").contains("until the claim is decided");
        assertThat(javadocOf("decisionRationale")).contains("null").contains("until the claim is decided");
    }

    @Test
    void decisionAdjusterJavadocSaysItIsPersonalDataNotToLog() throws IOException {
        assertThat(javadocOf("decisionAdjuster")).contains("personal data").contains("must not be logged");
    }

    private static String javadocOf(String field) throws IOException {
        String source = Files.readString(SOURCE);
        Matcher matcher = Pattern.compile(
                "/\\*\\*((?:(?!\\*/).)*?)\\*/\\s*(?:@\\w+(?:\\([^)]*\\))?\\s*)*public\\s+\\S+\\s+" + field + "\\s*;",
                Pattern.DOTALL).matcher(source);
        assertThat(matcher.find()).as("Javadoc of " + field).isTrue();
        String javadoc = matcher.group(1);
        assertThat(javadoc.lines().count()).as("multi-line Javadoc of " + field).isGreaterThan(2);
        return javadoc.replaceAll("(?m)^\\s*\\*\\s?", "").replaceAll("\\s+", " ");
    }
}
