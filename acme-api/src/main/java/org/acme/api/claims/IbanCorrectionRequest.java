package org.acme.api.claims;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The corrected IBAN of a claim whose payment the bank rejected. Spaces are allowed. The service checks the country,
 * the length and the check digits.
 *
 * @param iban the IBAN, at most 64 characters with its spaces
 */
public record IbanCorrectionRequest(@NotBlank @Size(max = 64) String iban) {

    /**
     * Masks the IBAN, so the record never writes it to a log.
     *
     * @return the record without its IBAN
     */
    @Override
    public String toString() {
        return "IbanCorrectionRequest[iban=***]";
    }
}
