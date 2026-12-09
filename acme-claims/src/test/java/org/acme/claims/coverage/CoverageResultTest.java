package org.acme.claims.coverage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CoverageResultTest {

    @Test
    void rejectsNegativePayableAmount() {
        assertThatThrownBy(() -> new CoverageResult(true, new BigDecimal("-0.01"), BigDecimal.ZERO, "negative"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("payableAmount");
    }

    @Test
    void acceptsZeroPayableAmount() {
        CoverageResult result = new CoverageResult(false, BigDecimal.ZERO, BigDecimal.ZERO, "not covered");

        assertThat(result.payableAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void acceptsPositivePayableAmount() {
        CoverageResult result = new CoverageResult(true, new BigDecimal("100.00"), new BigDecimal("50"), "covered");

        assertThat(result.payableAmount()).isEqualByComparingTo("100.00");
    }
}
