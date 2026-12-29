package org.acme.claims.damage;

import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DamageAssessmentTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private List<String> invalidFields(DamageAssessment assessment) {
        return validator.validate(assessment).stream().map(v -> v.getPropertyPath().toString()).toList();
    }

    @Test
    void aCompleteAssessmentIsValid() {
        assertThat(invalidFields(new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of(), true, "why",
                false))).isEmpty();
    }

    @Test
    void aNullDamageTypeIsInvalid() {
        assertThat(invalidFields(new DamageAssessment(null, Severity.MODERATE, List.of(), true, "why", false)))
                .containsExactly("damageType");
    }

    @Test
    void aNullSeverityIsInvalid() {
        assertThat(invalidFields(new DamageAssessment(DamageType.HAIL, null, List.of(), true, "why", false)))
                .containsExactly("severity");
    }

    @Test
    void aBlankRationaleIsInvalid() {
        assertThat(invalidFields(new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of(), true, " ",
                false))).containsExactly("rationale");
    }

    @Test
    void aMissingFlagIsInvalid() {
        assertThat(invalidFields(new DamageAssessment(DamageType.HAIL, Severity.MODERATE, List.of(), null, "why",
                null))).containsExactlyInAnyOrder("consistentWithDescription", "descriptionSteersModel");
    }
}
