package org.acme.api.claims;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Checks the javadoc of {@link AdjusterClaimResponse} says when a component is null.
 */
class AdjusterClaimResponseDocTest {

    private static final Path SOURCE = Path.of("src/main/java/org/acme/api/claims/AdjusterClaimResponse.java");

    @Test
    void valueTierDocSaysNullWithoutCustomerStep() throws IOException {
        assertThat(paramLine("valueTier")).contains("null").contains("customer step");
    }

    @Test
    void fraudLevelDocSaysNullWithoutFraudStep() throws IOException {
        assertThat(paramLine("fraudLevel")).contains("null").contains("fraud step");
    }

    private static String paramLine(String name) throws IOException {
        return Files.readAllLines(SOURCE).stream()
                .filter(line -> line.contains("@param " + name + " "))
                .findFirst()
                .orElseThrow();
    }
}
