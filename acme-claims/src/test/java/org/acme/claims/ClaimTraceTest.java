package org.acme.claims;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.Test;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

/**
 * The trace of the request that approves a claim travels in the Kafka message (ADR 0016).
 */
@QuarkusTest
class ClaimTraceTest {

    @Test
    void ac1TheClaimApprovedMessageCarriesTheTraceIdOfTheApprovingRequest() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.persist();
            return claim.id;
        });
        String traceId = "0af7651916cd43dd8448eb211c80319c";

        given().contentType(ContentType.JSON)
                .header("traceparent", "00-" + traceId + "-b7ad6b7169203331-01")
                .body(Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                        "rationale", "The repair estimate is fair."))
                .when().post("/claims/{id}/decision", id).then().statusCode(200);

        List<ConsumerRecord<String, String>> messages = await().atMost(Duration.ofSeconds(60)).until(
                () -> KafkaTopic.recordsWithKey("claim-approved", id.toString()), records -> !records.isEmpty());
        Header header = messages.getFirst().headers().lastHeader("traceparent");
        assertThat(header).isNotNull();
        assertThat(new String(header.value(), StandardCharsets.UTF_8)).startsWith("00-" + traceId + "-");
    }

    @Test
    void ac2WithSecurityOffTheMessageHasTheWorkloadAndNoPerson() {
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.parse("2026-11-21T10:00:00Z");
            claim.incidentDate = LocalDate.parse("2026-11-20");
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = Proposals.generous();
            claim.persist();
            return claim.id;
        });

        given().contentType(ContentType.JSON)
                .body(Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                        "rationale", "The repair estimate is fair."))
                .when().post("/claims/{id}/decision", id).then().statusCode(200);

        List<ConsumerRecord<String, String>> messages = await().atMost(Duration.ofSeconds(60)).until(
                () -> KafkaTopic.recordsWithKey("claim-approved", id.toString()), records -> !records.isEmpty());
        Header workload = messages.getFirst().headers().lastHeader("acme-workload");
        assertThat(workload).isNotNull();
        assertThat(new String(workload.value(), StandardCharsets.UTF_8)).isEqualTo("acme-claims");
        assertThat(messages.getFirst().headers().lastHeader("acme-on-behalf-of")).isNull();
    }
}
