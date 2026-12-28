package org.acme.claims.payments;


import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import jakarta.transaction.Transactional;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditLog;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Test double of the recorder (a {@code @Singleton}, as the recorder has no no-args constructor to proxy) that throws on the first call for each claim and records normally after that.
 */
@Alternative
@Singleton
public class FailOnceClaimPaymentRecorder extends ClaimPaymentRecorder {

    private final Set<UUID> failed = ConcurrentHashMap.newKeySet();

    public FailOnceClaimPaymentRecorder(PaymentService payments, AuditLog auditLog, ObjectMapper mapper) {
        super(payments, auditLog, mapper);
    }

    @Override
    @Transactional
    public Optional<ClaimStatus> record(UUID claimId) {
        if (failed.add(claimId)) {
            throw new IllegalStateException("The audit log is down");
        }
        return super.record(claimId);
    }
}
