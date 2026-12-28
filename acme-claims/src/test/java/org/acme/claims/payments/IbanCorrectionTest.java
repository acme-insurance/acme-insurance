package org.acme.claims.payments;

import io.quarkus.signals.Signal;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.PaymentStatus;
import org.acme.audit.AuditEntry;
import org.acme.audit.AuditLog;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * A person gives the corrected IBAN of a claim whose payment the bank rejected, and the payment is made again.
 */
@QuarkusTest
@TestProfile(InvalidIbanProfile.class)
class IbanCorrectionTest {

    private static final String IBAN = IbanTest.FRENCH_IBAN;

    @Inject
    PaymentService payments;

    @Inject
    AuditLog auditLog;

    @Inject
    ClaimPaymentWorkflow workflow;

    @Inject
    Signal<IbanCorrected> ibanCorrected;

    private UUID rejectedClaim() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();
        ClaimApprovedMessages.publish(claimId, ClaimApprovedMessages.marie(claimId), UUID.randomUUID().toString());
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAYMENT_REJECTED));
        // The status is committed one step before the instance starts to wait: a signal sent in between is lost.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(workflow.waitingInstance(claimId)).isPresent());
        return claimId;
    }

    private static int send(UUID claimId, String iban) {
        return given().contentType(ContentType.JSON).body(Map.of("iban", iban)).when()
                .post("/claims/{id}/payment/iban", claimId).statusCode();
    }

    private void awaitPaid(UUID claimId) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(ClaimPaymentWorkflowTest.statusOf(claimId))
                .isEqualTo(ClaimStatus.PAID));
    }

    @Test
    void ac1AValidIbanPaysTheRejectedClaimOnce() {
        UUID claimId = rejectedClaim();

        assertThat(send(claimId, IBAN)).isEqualTo(202);

        awaitPaid(claimId);
        List<Payment> paid = payments.paymentsOf(claimId);
        assertThat(paid).hasSize(1);
        assertThat(paid.getFirst().status()).isEqualTo(PaymentStatus.PAID);
        assertThat(paid.getFirst().amount()).isEqualByComparingTo(new BigDecimal("4800.00"));
        assertThat(paid.getFirst().currency()).isEqualTo("EUR");
    }

    @Test
    void ac1ASpacedIbanInLowerCaseIsAccepted() {
        UUID claimId = rejectedClaim();

        assertThat(send(claimId, "fr76 3000 6000 0112 3456 7890 189")).isEqualTo(202);

        awaitPaid(claimId);
    }

    @Test
    void ac2WrongCheckDigitsGive400AndLeaveTheClaimUnchanged() {
        UUID claimId = rejectedClaim();
        List<Payment> before = payments.paymentsOf(claimId);

        assertThat(send(claimId, "FR7730006000011234567890189")).isEqualTo(400);

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        assertThat(payments.paymentsOf(claimId)).isEqualTo(before);
        assertThat(workflow.waitingInstance(claimId)).isPresent();
    }

    @Test
    void ac2ACorrectionThatFailedTheCheckCanBeSentAgainRight() {
        UUID claimId = rejectedClaim();
        assertThat(send(claimId, "FR7730006000011234567890189")).isEqualTo(400);

        assertThat(send(claimId, IBAN)).isEqualTo(202);

        awaitPaid(claimId);
    }

    @Test
    void ac2ABlankIbanGives400() {
        UUID claimId = rejectedClaim();

        assertThat(send(claimId, " ")).isEqualTo(400);

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
    }

    @Test
    void ac1AnIbanOf65CharactersGives400AndLeavesTheClaimUnchanged() {
        UUID claimId = rejectedClaim();
        List<Payment> before = payments.paymentsOf(claimId);

        assertThat(send(claimId, "F".repeat(65))).isEqualTo(400);

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        assertThat(payments.paymentsOf(claimId)).isEqualTo(before);
    }

    @Test
    void ac3AClaimThatIsNotRejectedGives409AndNoPayment() {
        UUID claimId = ClaimPaymentWorkflowTest.approvedClaim();

        assertThat(send(claimId, IBAN)).isEqualTo(409);

        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.APPROVED);
        assertThat(payments.paymentsOf(claimId)).isEmpty();
    }

    @Test
    void ac3APaidClaimGives409AndKeepsItsSinglePayment() {
        UUID claimId = rejectedClaim();
        assertThat(send(claimId, IBAN)).isEqualTo(202);
        awaitPaid(claimId);

        assertThat(send(claimId, IBAN)).isEqualTo(409);

        assertThat(payments.paymentsOf(claimId)).hasSize(1);
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAID);
    }

    @Test
    void anUnknownClaimGives404() {
        assertThat(send(UUID.randomUUID(), IBAN)).isEqualTo(404);
    }

    @Test
    void ac4TwoRequestsAtTheSameTimePayOnceAndTheSecondGets409() throws Exception {
        UUID claimId = rejectedClaim();
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                results.add(pool.submit(() -> {
                    go.await();
                    return send(claimId, IBAN);
                }));
            }
            go.countDown();
            List<Integer> codes = new ArrayList<>();
            for (Future<Integer> result : results) {
                codes.add(result.get());
            }

            assertThat(codes).containsExactlyInAnyOrder(202, 409);
        } finally {
            pool.shutdownNow();
        }

        awaitPaid(claimId);
        assertThat(payments.paymentsOf(claimId)).hasSize(1);
        assertThat(payments.paymentsOf(claimId).getFirst().status()).isEqualTo(PaymentStatus.PAID);
    }

    @Test
    void ac5NeitherTheLogsNorTheAuditLogHoldTheFullIban() {
        List<String> logged = new CopyOnWriteArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLoggerName() != null && record.getLoggerName().startsWith("org.apache.http")) {
                    // The wire log of the test's own HTTP client, not of the application.
                    return;
                }
                logged.add(new SimpleFormatter().formatMessage(record));
                if (record.getThrown() != null) {
                    logged.add(String.valueOf(record.getThrown()));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger root = Logger.getLogger("");
        Level previous = root.getLevel();
        root.setLevel(Level.FINE);
        root.addHandler(handler);
        UUID claimId;
        try {
            claimId = rejectedClaim();
            assertThat(send(claimId, IBAN)).isEqualTo(202);
            awaitPaid(claimId);
            assertThat(send(claimId, IBAN)).isEqualTo(409);
            assertThat(send(claimId, "FR7730006000011234567890189")).isEqualTo(400);
        } finally {
            root.removeHandler(handler);
            root.setLevel(previous);
        }

        assertThat(logged).noneMatch(line -> line.contains(IBAN));
        List<AuditEntry> entries = auditLog.entriesOf(claimId.toString());
        assertThat(entries).noneMatch(entry -> entry.details().contains(IBAN) || entry.actor().contains(IBAN));
        assertThat(entries).anyMatch(entry -> entry.details().contains("0189"));
    }

    @Test
    void aSignalForAClaimThatWasNotReopenedPaysNothing() {
        UUID claimId = rejectedClaim();

        // The signal alone, as an older sender would publish it: the claim is not reopened, so nothing is paid again.
        ibanCorrected.publish(new IbanCorrected(claimId, IBAN));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(workflow.waitingInstance(claimId)).isEmpty());
        assertThat(ClaimPaymentWorkflowTest.statusOf(claimId)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
        assertThat(payments.paymentsOf(claimId).getFirst().status()).isEqualTo(PaymentStatus.REJECTED);
    }
}
