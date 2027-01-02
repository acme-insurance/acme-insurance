package org.acme.claims.payments;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The input of the payment workflow: one approved claim to pay.
 *
 * @param outboxId the value of the {@code outbox-id} header of the {@code claim-approved} message
 * @param claimId the claim to pay
 * @param policyNumber the policy of the claim
 * @param amount the amount to pay
 * @param currency the ISO 4217 currency code of the amount
 * @param runId the workflow instance that pays the claim, set by the workflow when it starts; null before
 * @param onBehalfOf the person the {@code claim-approved} message was produced for, null when it names none
 */
public record ClaimPaymentRequest(String outboxId, UUID claimId, String policyNumber, BigDecimal amount,
        String currency, UUID runId, String onBehalfOf) {

    /**
     * Creates a request that no workflow instance has started yet.
     *
     * @param outboxId the value of the {@code outbox-id} header of the {@code claim-approved} message
     * @param claimId the claim to pay
     * @param policyNumber the policy of the claim
     * @param amount the amount to pay
     * @param currency the ISO 4217 currency code of the amount
     */
    public ClaimPaymentRequest(String outboxId, UUID claimId, String policyNumber, BigDecimal amount,
            String currency) {
        this(outboxId, claimId, policyNumber, amount, currency, null, null);
    }

    /**
     * Creates a request that has a workflow instance and names no person.
     *
     * @param outboxId the value of the {@code outbox-id} header of the {@code claim-approved} message
     * @param claimId the claim to pay
     * @param policyNumber the policy of the claim
     * @param amount the amount to pay
     * @param currency the ISO 4217 currency code of the amount
     * @param runId the workflow instance that pays the claim, null before it starts
     */
    public ClaimPaymentRequest(String outboxId, UUID claimId, String policyNumber, BigDecimal amount,
            String currency, UUID runId) {
        this(outboxId, claimId, policyNumber, amount, currency, runId, null);
    }

    /**
     * Copies the request for one workflow instance.
     *
     * @param id the id of the instance
     * @return the same request with the instance id
     */
    ClaimPaymentRequest withRunId(UUID id) {
        return new ClaimPaymentRequest(outboxId, claimId, policyNumber, amount, currency, id, onBehalfOf);
    }
}
