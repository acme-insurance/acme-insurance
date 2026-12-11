package org.acme.claims;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.DecisionRequest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class DecisionRequestTest {

    @Inject
    Validator validator;

    private static DecisionRequest request(ClaimOutcome outcome, BigDecimal amount) {
        return new DecisionRequest(outcome, amount, "Jane Adjuster", "Reviewed the file");
    }

    @Test
    void ac1AnApprovalWithoutAmountIsInvalid() {
        assertThat(validator.validate(request(ClaimOutcome.APPROVED, null))).hasSize(1);
    }

    @Test
    void ac2ARejectionWithAmountIsInvalid() {
        assertThat(validator.validate(request(ClaimOutcome.REJECTED, new BigDecimal("10.00")))).hasSize(1);
    }

    @Test
    void ac3AValidApprovalOrRejectionIsValid() {
        assertThat(validator.validate(request(ClaimOutcome.APPROVED, new BigDecimal("10.00")))).isEmpty();
        assertThat(validator.validate(request(ClaimOutcome.REJECTED, null))).isEmpty();
    }

    @Test
    void ac3ANullOutcomeGivesOnlyTheOutcomeViolation() {
        assertThat(validator.validate(request(null, null))).hasSize(1);
    }
}
