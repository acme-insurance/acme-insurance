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
import org.acme.claims.security.ClaimsSecurityProfile;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.Test;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;

/**
 * The claim-approved message carries the person and the workload in its headers, with security on (ADR 0019).
 */
@QuarkusTest
@TestProfile(ClaimsSecurityProfile.class)
class ClaimEventHeadersTest {

    @Test
    void ac1TheApprovedMessageNamesDupontAndTheClaimsWorkload() {
        ClaimCleanup.deleteAll();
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

        given().auth().preemptive().basic("dupont", "demo").contentType(ContentType.JSON)
                .body(Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "dupont",
                        "rationale", "The repair estimate is fair."))
                .post("/claims/{id}/decision", id).then().statusCode(200);

        List<ConsumerRecord<String, String>> messages = await().atMost(Duration.ofSeconds(60)).until(
                () -> KafkaTopic.recordsWithKey("claim-approved", id.toString()), records -> !records.isEmpty());
        assertThat(value(messages.getFirst().headers().lastHeader("acme-on-behalf-of"))).isEqualTo("dupont");
        assertThat(value(messages.getFirst().headers().lastHeader("acme-workload"))).isEqualTo("acme-claims");
    }

    private static String value(Header header) {
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
