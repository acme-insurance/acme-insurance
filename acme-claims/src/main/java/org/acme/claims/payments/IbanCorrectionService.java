package org.acme.claims.payments;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.signals.Signal;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimStatus;
import org.acme.audit.AuditLog;
import org.acme.claims.ClaimEntity;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/**
 * Takes the corrected IBAN of a claim whose payment the bank rejected. It checks the IBAN, reopens the claim
 * ({@code PAYMENT_REJECTED} to {@code APPROVED}) in one conditional update, so that of two requests at the same time
 * only one wins, then wakes the payment workflow of the claim, which pays again. The audit log holds the last four
 * characters of the IBAN, never the whole.
 */
@ApplicationScoped
public class IbanCorrectionService {

    /**
     * The audit action of a correction.
     */
    static final String IBAN_CORRECTION = "iban-correction";

    private static final String ACTOR = "payments-api";

    /**
     * What became of a correction.
     */
    public enum Outcome {
        /**
         * The claim was reopened and the payment workflow was told.
         */
        ACCEPTED,
        /**
         * The IBAN failed the check.
         */
        INVALID_IBAN,
        /**
         * No claim has this id.
         */
        UNKNOWN_CLAIM,
        /**
         * The claim is not {@code PAYMENT_REJECTED}, or another request took the correction first.
         */
        NOT_REJECTED
    }

    private record Correction(String ibanLast4, ClaimStatus from, ClaimStatus to) {
    }

    private final AuditLog auditLog;
    private final ObjectMapper mapper;
    private final Signal<IbanCorrected> ibanCorrected;

    public IbanCorrectionService(AuditLog auditLog, ObjectMapper mapper, Signal<IbanCorrected> ibanCorrected) {
        this.auditLog = auditLog;
        this.mapper = mapper;
        this.ibanCorrected = ibanCorrected;
    }

    /**
     * Checks the IBAN and, when the claim waits for it, reopens the claim and sends the correction to its workflow.
     *
     * @param claimId the claim whose payment was rejected
     * @param text the corrected IBAN as typed
     * @return what became of the correction
     */
    public Outcome correct(UUID claimId, String text) {
        Iban iban;
        try {
            iban = Iban.parse(text);
        } catch (IllegalArgumentException e) {
            return Outcome.INVALID_IBAN;
        }
        Outcome outcome = QuarkusTransaction.requiringNew().call(() -> reopen(claimId, iban));
        if (outcome == Outcome.ACCEPTED) {
            ibanCorrected.publish(new IbanCorrected(claimId, iban.value()));
        }
        return outcome;
    }

    private Outcome reopen(UUID claimId, Iban iban) {
        // One conditional update: a second request waits for the first to commit, then matches no row.
        long updated = ClaimEntity.update("status = ?1, version = version + 1 where id = ?2 and status = ?3",
                ClaimStatus.APPROVED, claimId, ClaimStatus.PAYMENT_REJECTED);
        if (updated == 0) {
            return ClaimEntity.findById(claimId) == null ? Outcome.UNKNOWN_CLAIM : Outcome.NOT_REJECTED;
        }
        auditLog.record(claimId.toString(), ACTOR, IBAN_CORRECTION, mapper.writeValueAsString(
                new Correction(iban.lastFour(), ClaimStatus.PAYMENT_REJECTED, ClaimStatus.APPROVED)));
        return Outcome.ACCEPTED;
    }
}
