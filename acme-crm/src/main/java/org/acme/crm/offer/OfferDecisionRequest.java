package org.acme.crm.offer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The decision of a sales rep on a proposed offer.
 *
 * @param outcome the outcome
 * @param salesRep the name of the sales rep who decides
 * @param reason why, kept so the decision can be explained
 */
public record OfferDecisionRequest(
        @NotNull OfferDecisionOutcome outcome,
        @NotBlank @Size(max = 200) String salesRep,
        @NotBlank @Size(max = 2000) String reason) {
}
