package org.acme.claims.payments;

/**
 * Why the bank rejected a payment.
 */
public enum RejectionReason {
    /**
     * The IBAN of the payee is wrong.
     */
    INVALID_IBAN
}
