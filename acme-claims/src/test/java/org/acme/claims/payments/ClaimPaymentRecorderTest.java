package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.api.claims.PaymentStatus;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The recorder follows the payment with the latest {@code recordedAt}.
 */
@QuarkusTest
class ClaimPaymentRecorderTest {

    private static final Instant EARLIER = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-01T11:00:00Z");

    @Inject
    AuditLog auditLog;

    @Inject
    ObjectMapper mapper;

    private static UUID approvedClaim() {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "CAR-2024-0042";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.of(2026, 11, 20);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail damaged the roof";
            claim.documentIds = new ArrayList<>(List.of("DOC-EST-1001"));
            claim.status = ClaimStatus.APPROVED;
            claim.persist();
            return claim.id;
        });
    }

    private static Payment payment(UUID claimId, Instant recordedAt, PaymentStatus status) {
        return new Payment(claimId, new BigDecimal("100.00"), "EUR", recordedAt, status, null, 1);
    }

    private ClaimStatus recordAndReload(UUID id, List<Payment> stored) {
        PaymentService service = new PaymentService() {
            @Override
            public boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount,
                    String currency) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Payment> paymentsOf(UUID claimId) {
                return stored;
            }
        };
        QuarkusTransaction.requiringNew().run(() -> new ClaimPaymentRecorder(service, auditLog, mapper).record(id));
        return QuarkusTransaction.requiringNew().call(() -> ((ClaimEntity) ClaimEntity.findById(id)).status);
    }

    @Test
    void ac2TheClaimFollowsThePaymentWithTheLatestRecordedAtWhenItIsPaid() {
        UUID id = approvedClaim();

        ClaimStatus status = recordAndReload(id, List.of(payment(id, LATER, PaymentStatus.PAID),
                payment(id, EARLIER, PaymentStatus.REJECTED)));

        assertThat(status).isEqualTo(ClaimStatus.PAID);
    }

    @Test
    void ac2TheClaimFollowsThePaymentWithTheLatestRecordedAtWhenItIsRejected() {
        UUID id = approvedClaim();

        ClaimStatus status = recordAndReload(id, List.of(payment(id, EARLIER, PaymentStatus.PAID),
                payment(id, LATER, PaymentStatus.REJECTED)));

        assertThat(status).isEqualTo(ClaimStatus.PAYMENT_REJECTED);
    }
}
