package org.acme.claims.payments;

import java.util.UUID;

/**
 * Signal emitted when the IBAN of a claim was corrected after the bank rejected the payment. It carries typed facts
 * only (ADR 0009). The payment workflow of the claim leaves its wait step when it receives it.
 *
 * @param claimId the claim whose payment was rejected
 * @param iban the corrected IBAN
 */
public record IbanCorrected(UUID claimId, String iban) {

    /**
     * Hides the IBAN, so the signal never writes it to a log.
     *
     * @return the claim id without the IBAN
     */
    @Override
    public String toString() {
        return "IbanCorrected[claimId=" + claimId + ", iban=***]";
    }
}
