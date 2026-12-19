package org.acme.claims.payments;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Payments application, as the Claims application sees it. A claim is paid at most once (ADR 0005).
 */
public interface PaymentService {

    /**
     * Pays a claim, unless the message was already processed or the claim is already paid. When the bank rejected the
     * previous payment of the claim, it pays again and the bank accepts.
     *
     * @param outboxId the value of the {@code outbox-id} header of the message that asks for the payment
     * @param claimId  the claim to pay
     * @param policyNumber the policy of the claim
     * @param amount   the amount to pay
     * @param currency the ISO 4217 currency code of the amount
     * @return true if a payment was recorded (paid or rejected by the bank), false if the request was a duplicate
     */
    boolean pay(String outboxId, UUID claimId, String policyNumber, BigDecimal amount, String currency);

    /**
     * Lists the payments recorded for a claim.
     *
     * @param claimId the claim id
     * @return the payments, empty when there are none
     */
    List<Payment> paymentsOf(UUID claimId);
}
