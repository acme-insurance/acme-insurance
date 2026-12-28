package org.acme.claims.fraud;

import org.acme.api.claims.FraudLevel;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Outcome of the fraud scoring.
 *
 * @param level how suspicious the claim looks
 * @param signals the facts that raised suspicion, empty if none
 * @param rationale why the level was chosen, persisted with the decision
 */
public record FraudAssessment(@NotNull FraudLevel level, List<String> signals, @NotBlank String rationale) {

    /**
     * Copies the signals so the record is immutable and never holds {@code null}.
     */
    public FraudAssessment {
        signals = signals == null ? List.of() : List.copyOf(signals);
    }
}
