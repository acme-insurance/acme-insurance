package org.acme.crm.offer;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Checks the mapping from a decision outcome to an offer status.
 */
class OfferDecisionOutcomeTest {

    @Test
    void approvedGivesApprovedStatus() {
        assertThat(OfferDecisionOutcome.APPROVED.toStatus()).isEqualTo(HailOfferStatus.APPROVED);
    }

    @Test
    void rejectedGivesRejectedStatus() {
        assertThat(OfferDecisionOutcome.REJECTED.toStatus()).isEqualTo(HailOfferStatus.REJECTED);
    }

    @Test
    void toStatusDoesNotMapByConstantName() throws IOException {
        String source = Files.readString(Path.of("src/main/java/org/acme/crm/offer/OfferDecisionOutcome.java"));
        String body = source.substring(source.indexOf("toStatus()"));

        assertThat(body).doesNotContain("valueOf").doesNotContain("name()");
    }
}
