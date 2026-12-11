package org.acme.api.claims;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Checks {@link ValidDecision}. A request without outcome is left to the {@code @NotNull} on the outcome.
 */
public class DecisionAmountValidator implements ConstraintValidator<ValidDecision, DecisionRequest> {

    @Override
    public boolean isValid(DecisionRequest request, ConstraintValidatorContext context) {
        if (request == null || request.outcome() == null) {
            return true;
        }
        boolean approved = request.outcome() == ClaimOutcome.APPROVED;
        return approved == (request.amount() != null);
    }
}
