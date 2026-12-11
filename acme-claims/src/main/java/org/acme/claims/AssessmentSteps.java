package org.acme.claims;

import org.acme.api.claims.EstimateStep;
import org.acme.claims.estimate.ExtractedEstimate;

/**
 * Names, fixed failure reasons and output types of the assessment steps, shared by the assessor and the agents
 * that audit their calls.
 */
public final class AssessmentSteps {

    /**
     * Name of the estimate step.
     */
    public static final String ESTIMATE = "estimate";

    private AssessmentSteps() {
    }

    /**
     * Returns the fixed failure reason of a step. It never contains an exception message.
     *
     * @param step the step name
     * @return the reason
     */
    public static String reason(String step) {
        throw new UnsupportedOperationException();
    }

    /**
     * Maps an extracted estimate to its proposal step.
     *
     * @param estimate the extracted estimate
     * @return the estimate step
     */
    public static EstimateStep toStep(ExtractedEstimate estimate) {
        throw new UnsupportedOperationException();
    }
}
