package org.acme.crm.offer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * An offer written after a hail claim, with the reason for it.
 *
 * @param text the offer, as the customer reads it, at most 4000 characters, the size of the column
 * @param rationale why the offer is made this way, at most 4000 characters, the size of the column
 */
public record HailOffer(@NotBlank @Size(max = 4000) String text, @NotBlank @Size(max = 4000) String rationale) {
}
