package org.acme.claims.payments;

/**
 * The bank's answer to a payment.
 */
public enum PaymentStatus {
    /**
     * The bank accepted the payment.
     */
    PAID,
    /**
     * The bank refused the payment.
     */
    REJECTED
}
