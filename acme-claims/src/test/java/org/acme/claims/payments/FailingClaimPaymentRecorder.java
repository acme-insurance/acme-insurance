package org.acme.claims.payments;


import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import jakarta.transaction.Transactional;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditLog;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double of the recorder (a {@code @Singleton}, as the recorder has no no-args constructor to proxy) that throws only for the claims a test chose with {@link #failTimes} and records normally otherwise.
 */
@Alternative
@Singleton
public class FailingClaimPaymentRecorder extends ClaimPaymentRecorder {

    private final Map<UUID, AtomicInteger> failuresLeft = new ConcurrentHashMap<>();

    public FailingClaimPaymentRecorder(PaymentService payments, AuditLog auditLog, ObjectMapper mapper) {
        super(payments, auditLog, mapper);
    }

    /**
     * Makes the next {@code times} calls for the claim throw.
     */
    public void failTimes(UUID claimId, int times) {
        failuresLeft.put(claimId, new AtomicInteger(times));
    }

    @Override
    @Transactional
    public Optional<ClaimStatus> record(UUID claimId) {
        AtomicInteger left = failuresLeft.get(claimId);
        if (left != null && left.getAndDecrement() > 0) {
            throw new IllegalStateException("The audit log is down");
        }
        return super.record(claimId);
    }
}
