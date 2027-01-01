package org.acme.pricing.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.identity.SecurityOnProfile;
import org.acme.llm.StubChatModel;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import jakarta.inject.Inject;

/**
 * The risk assessment of Pricing runs for the person named in the headers of the event (ADR 0019), with security on.
 */
@QuarkusTest
@TestProfile(SecurityOnProfile.class)
@WithTestResource(KafkaCompanionResource.class)
class RiskActorTest {

    @InjectKafkaCompanion
    KafkaCompanion companion;

    @Inject
    StubChatModel model;

    @Inject
    Risks risks;

    @Inject
    AuditLog auditLog;

    @BeforeEach
    void resetModel() {
        model.reset();
        model.answerWith(() -> "{\"level\":\"LOW\",\"rationale\":\"Few losses.\"}");
    }

    @Test
    void ac1TheRiskAgentEntryHasThePersonOfTheEventAndTheWorkloadOfPricing() {
        UUID claimId = UUID.randomUUID();

        publish(claimId, true);

        AuditEntry entry = agentEntry(claimId);
        assertThat(entry.onBehalfOf()).isEqualTo("dupont");
        assertThat(entry.workload()).isEqualTo("acme-pricing");
    }

    @Test
    void ac2AnEventWithoutTheHeadersIsProcessedAndTheEntryHasNoPerson() {
        UUID claimId = UUID.randomUUID();

        publish(claimId, false);

        AuditEntry entry = agentEntry(claimId);
        assertThat(entry.onBehalfOf()).isNull();
        assertThat(entry.workload()).isEqualTo("acme-pricing");
    }

    private AuditEntry agentEntry(UUID claimId) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(risks.ofClaim(claimId)).hasSize(1));
        List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("RiskAgent");
        return entries.getFirst();
    }

    private void publish(UUID claimId, boolean withHeaders) {
        var record = new ProducerRecord<String, String>("claim-approved", "key", """
                {"claimId":"%s","policyNumber":"CAR-2024-0042","customerId":"CUST-1001","amount":4800.00,\
                "currency":"EUR","approvedAt":"2026-12-10T10:15:30Z","incidentType":"HAIL","region":"FR-69"}"""
                .formatted(claimId));
        record.headers().add("outbox-id", ("actor-" + claimId).getBytes(StandardCharsets.UTF_8));
        if (withHeaders) {
            record.headers().add("acme-on-behalf-of", "dupont".getBytes(StandardCharsets.UTF_8));
            record.headers().add("acme-workload", "acme-claims".getBytes(StandardCharsets.UTF_8));
        }
        companion.produceStrings().fromRecords(record).awaitCompletion();
    }
}
