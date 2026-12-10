package org.acme.api.claims;

import java.util.List;

/**
 * How suspicious the claim looks.
 *
 * @param level the fraud level: {@link FraudLevel}
 * @param signals the facts that raised suspicion, empty if none
 * @param rationale why the level was chosen
 */
public record FraudStep(FraudLevel level, List<String> signals, String rationale) {

    /**
     * Makes the signals immutable and never null.
     */
    public FraudStep {
        signals = signals == null ? List.of() : List.copyOf(signals);
    }
}
