package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimRejected;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The decision events reach their Kafka topics through the transactional outbox (ADR 0007).
 */
@QuarkusTest
class ClaimDecisionEventsTest {

    private static final String APPROVED_TOPIC = "claim-approved";
    private static final String REJECTED_TOPIC = "claim-rejected";

    @Inject
    ObjectMapper mapper;

    private static UUID awaitingAdjuster(String policyNumber) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = policyNumber;
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.persist();
            return claim.id;
        });
    }

    private static ValidatableResponse decide(UUID id, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/claims/{id}/decision", id).then();
    }

    private static Map<String, Object> approval() {
        return Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair.");
    }

    private static Map<String, Object> rejection() {
        return Map.of("outcome", "REJECTED", "adjuster", "j.dupont", "rationale", "The estimate does not match.");
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static List<ConsumerRecord<String, String>> awaitMessages(String topic, UUID claimId) {
        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey(topic, claimId.toString())).isNotEmpty());
        return KafkaTopic.recordsWithKey(topic, claimId.toString());
    }

    @Test
    void ac1ApprovingSendsOneClaimApprovedMessageKeyedByTheClaim() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(200);

        List<ConsumerRecord<String, String>> messages = awaitMessages(APPROVED_TOPIC, id);
        assertThat(messages).hasSize(1);
        assertThat(messages.getFirst().key()).isEqualTo(id.toString());
        ClaimApproved event = mapper.readValue(messages.getFirst().value(), ClaimApproved.class);
        assertThat(event.claimId()).isEqualTo(id);
        assertThat(event.customerId()).isEqualTo("C-1001");
        assertThat(event.amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(event.approvedAt()).isEqualTo(read(id).decision().decidedAt());
    }

    @Test
    void ac1TheApprovedMessageHoldsTheIncidentTypeOfTheClaimAndTheRegionOfThePolicy() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(200);

        ClaimApproved event = mapper.readValue(awaitMessages(APPROVED_TOPIC, id).getFirst().value(),
                ClaimApproved.class);
        assertThat(event.incidentType()).isEqualTo(IncidentType.HAIL);
        assertThat(event.region()).isEqualTo("FR-69");
    }

    @Test
    void ac2TheApprovedMessageHoldsOnlyTheDocumentedFieldsAndNoFreeText() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(200);

        String value = awaitMessages(APPROVED_TOPIC, id).getFirst().value();
        Set<String> documented = Arrays.stream(ClaimApproved.class.getRecordComponents())
                .map(RecordComponent::getName).collect(Collectors.toSet());
        assertThat(mapper.readTree(value).propertyNames()).containsExactlyInAnyOrderElementsOf(documented);
        assertThat(value).doesNotContain("Hail damaged the roof").doesNotContain("Carrosserie")
                .doesNotContain("The repair estimate is fair.");
    }

    @Test
    void ac2TheMessageCarriesAnOutboxIdHeader() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(200);

        ConsumerRecord<String, String> message = awaitMessages(APPROVED_TOPIC, id).getFirst();
        Header header = message.headers().lastHeader("outbox-id");
        assertThat(header).isNotNull();
        assertThat(new String(header.value(), StandardCharsets.UTF_8)).isNotBlank();
    }

    @Test
    void ac3RejectingSendsOneClaimRejectedMessageAndNoClaimApproved() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, rejection()).statusCode(200);

        List<ConsumerRecord<String, String>> messages = awaitMessages(REJECTED_TOPIC, id);
        assertThat(messages).hasSize(1);
        ClaimRejected event = mapper.readValue(messages.getFirst().value(), ClaimRejected.class);
        assertThat(event.claimId()).isEqualTo(id);
        assertThat(event.customerId()).isEqualTo("C-1001");
        assertThat(event.rejectedAt()).isEqualTo(read(id).decision().decidedAt());
        assertThat(KafkaTopic.recordsWithKey(APPROVED_TOPIC, id.toString())).isEmpty();
    }

    @Test
    void ac3TheRejectedMessageHoldsNeitherTheAdjusterNorTheRationale() {
        UUID id = awaitingAdjuster("CAR-2024-0042");

        decide(id, rejection()).statusCode(200);

        String value = awaitMessages(REJECTED_TOPIC, id).getFirst().value();
        assertThat(value).doesNotContain("j.dupont").doesNotContain("The estimate does not match.");
    }

    @Test
    void ac4AnUnknownPolicyFailsTheRequestAndSendsNothing() {
        UUID id = awaitingAdjuster("UNKNOWN-0000");
        // A valid claim decided afterwards: once its message is read, a message of the failed claim would be too.
        UUID other = awaitingAdjuster("CAR-2024-0042");

        decide(id, approval()).statusCode(500);
        decide(other, approval()).statusCode(200);

        awaitMessages(APPROVED_TOPIC, other);
        assertThat(read(id).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(KafkaTopic.recordsWithKey(APPROVED_TOPIC, id.toString())).isEmpty();
        assertThat(KafkaTopic.recordsWithKey(REJECTED_TOPIC, id.toString())).isEmpty();
    }
}
