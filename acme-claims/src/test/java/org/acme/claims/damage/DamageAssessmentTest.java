package org.acme.claims.damage;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DamageAssessmentTest {

    @Test
    void rejectsANullDamageType() {
        assertThatThrownBy(() -> new DamageAssessment(null, Severity.MODERATE, List.of(), true, "why", false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsANullSeverity() {
        assertThatThrownBy(() -> new DamageAssessment(DamageType.HAIL, null, List.of(), true, "why", false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsANullRationale() {
        assertThatThrownBy(() -> new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of(), true, null, false))
                .isInstanceOf(NullPointerException.class);
    }
}
