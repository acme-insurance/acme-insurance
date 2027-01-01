package org.acme.crm.offer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.identity.SecurityOnProfile;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;

/**
 * With security on, the offer of an approved claim is written for the person of the event (ADR 0019).
 */
@QuarkusTest
@TestProfile(SecurityOnProfile.class)
class HailOfferPersonTest {

    private static final String ANSWER = """
            {"text":"Add hail protection to your car policy.",
             "rationale":"Hail claim approved on a car policy without the option."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    AuditLog auditLog;

    @BeforeEach
    void resetModel() {
        model.reset();
        model.answerWith(() -> ANSWER);
    }

    @Test
    void ac1_theOfferAgentEntryHasThePersonAndTheWorkload() {
        UUID claimId = UUID.randomUUID();

        HailOfferAgentCallTest.publish(claimId, Map.of("acme-on-behalf-of", "dupont", "acme-workload", "acme-claims"));

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(HailOfferAgentCallTest.offersOf(claimId)).hasSize(1));
        List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("OfferAgent");
        assertThat(entries.getFirst().onBehalfOf()).isEqualTo("dupont");
        assertThat(entries.getFirst().workload()).isEqualTo("acme-crm");
    }

    @Test
    void ac2_aMessageWithoutTheHeadersGivesAnEntryWithoutPerson() {
        UUID claimId = UUID.randomUUID();

        HailOfferAgentCallTest.publish(claimId, Map.of());

        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(HailOfferAgentCallTest.offersOf(claimId)).hasSize(1));
        assertThat(auditLog.entriesOf(claimId.toString()).getFirst().onBehalfOf()).isNull();
    }
}
