package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.FraudLevel;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.acme.claims.KafkaTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.acme.claims.estimate.EstimateLineItem;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.fraud.FraudAssessment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A claim with no routing reason is approved by code, in the transaction that stores the proposal.
 */
@QuarkusTest
@TestProfile(AssessmentProfile.class)
class AutoApprovalTest {

    private static final List<String> DOCUMENTS =
            List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003");

    @Inject
    StubEstimateExtractor estimates;

    @Inject
    StubFraudAgent frauds;

    @Inject
    StubDamageAssessor damages;

    @Inject
    StubCustomerViewer customers;

    @Inject
    StubPolicyService policies;

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    @AfterEach
    void reset() {
        estimates.reset();
        frauds.reset();
        damages.reset();
        customers.reset();
        policies.reset();
        ClaimCleanup.deleteAll();
    }

    /**
     * Programs a claim of 1,200.00 EUR with the deductible of the sample policy: 900.00 EUR payable.
     */
    private void lowRiskClaim() {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
                List.of(new EstimateLineItem("Repair", new BigDecimal("1200.00"))), new BigDecimal("1200.00"),
                "EUR", true));
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));
    }

    private static UUID register() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", DOCUMENTS);
        return given().contentType(ContentType.JSON).body(body).when().post("/claims").as(ClaimResponse.class).id();
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static ClaimResponse awaitEnd(UUID id) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(50)).untilAsserted(() ->
                assertThat(read(id).status()).isIn(ClaimStatus.AWAITING_ADJUSTER, ClaimStatus.APPROVED, ClaimStatus.PAID,
                        ClaimStatus.ASSESSMENT_FAILED));
        return read(id);
    }

    private static List<ConsumerRecord<String, String>> messagesOf(UUID id) {
        return KafkaTopic.recordsWithKey("claim-approved", id.toString());
    }

    private List<AuditEntry> decisionEntries(UUID id) {
        return auditLog.entriesOf(id.toString()).stream().filter(entry -> entry.action().equals("decision"))
                .toList();
    }

    @Test
    void ac1ALowRiskClaimIsApprovedAutomaticallyWithItsRationale() {
        lowRiskClaim();

        ClaimResponse claim = awaitEnd(register());

        assertThat(claim.status()).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
        assertThat(claim.decision().outcome()).isEqualTo(ClaimOutcome.APPROVED);
        assertThat(claim.decision().amount()).isEqualByComparingTo("900.00");
        assertThat(claim.decision().adjuster()).isEqualTo("automatic");
        assertThat(claim.decision().decidedAt()).isNotNull();
        assertThat(claim.decision().rationale()).contains("LOW", "900.00", "2,000.00");
    }

    @Test
    void ac5AnAutomaticApprovalReservesTheApprovedAmount() {
        lowRiskClaim();

        ClaimResponse claim = awaitEnd(register());

        assertThat(claim.reserveAmount()).isEqualByComparingTo("900.00");
    }

    @Test
    void ac2AnAutomaticApprovalSendsOneClaimApprovedMessage() {
        lowRiskClaim();
        UUID id = register();
        awaitEnd(id);

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(messagesOf(id)).isNotEmpty());
        List<ConsumerRecord<String, String>> messages = messagesOf(id);

        assertThat(messages).hasSize(1);
        ClaimApproved event = mapper.readValue(messages.getFirst().value(), ClaimApproved.class);
        assertThat(event.claimId()).isEqualTo(id);
        assertThat(event.amount()).isEqualByComparingTo("900.00");
        assertThat(event.approvedAt()).isEqualTo(read(id).decision().decidedAt());
    }

    @Test
    void ac3AnAutomaticApprovalRecordsOneDecisionEntryByAutomatic() {
        lowRiskClaim();
        UUID id = register();
        awaitEnd(id);

        List<AuditEntry> entries = decisionEntries(id);

        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().actor()).isEqualTo("automatic");
    }

    @Test
    void ac4APolicyThatVanishesBeforeTheDecisionEndsTheAssessmentWithoutDecisionOrMessage() {
        lowRiskClaim();
        // The assessment reads the policy once; the decision reads it a second time and finds nothing.
        policies.forgetPoliciesAfter(1);
        UUID id = register();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.ASSESSMENT_FAILED);
        assertThat(claim.decision()).isNull();
        assertThat(messagesOf(id)).isEmpty();
        assertThat(decisionEntries(id)).isEmpty();
    }

    @Test
    void ac2ACoveredLowFraudClaimOf1000EurIsApprovedWhenTheSettingIsNotSet() {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
                List.of(new EstimateLineItem("Repair", new BigDecimal("1000.00"))), new BigDecimal("1000.00"),
                "EUR", true));
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));

        ClaimResponse claim = awaitEnd(register());

        assertThat(claim.status()).isIn(ClaimStatus.APPROVED, ClaimStatus.PAID);
    }

    @Test
    void ac5AClaimWithARoutingReasonAwaitsAnAdjusterWithoutDecision() {
        UUID id = register();

        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.decision()).isNull();
        assertThat(messagesOf(id)).isEmpty();
        assertThat(decisionEntries(id)).isEmpty();
    }

    @Test
    void aClaimWhoseEstimateIsNotInEurosAwaitsAnAdjusterWithoutMessageAndNamesTheCurrency() {
        estimates.respondWith(new ExtractedEstimate("Carrosserie Martin", "AB-123-CD",
                List.of(new EstimateLineItem("Repair", new BigDecimal("1200.00"))), new BigDecimal("1200.00"),
                "CHF", true));
        frauds.respondWith(new FraudAssessment(FraudLevel.LOW, List.of(), "No signal."));

        UUID id = register();
        ClaimResponse claim = awaitEnd(id);

        assertThat(claim.status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
        assertThat(claim.decision()).isNull();
        assertThat(messagesOf(id)).isEmpty();
        assertThat(decisionEntries(id)).isEmpty();
    }
}
