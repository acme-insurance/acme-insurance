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
 */
public record ClaimPaymentRequest(String outboxId, UUID claimId, String policyNumber, BigDecimal amount,
        String currency) {
}
