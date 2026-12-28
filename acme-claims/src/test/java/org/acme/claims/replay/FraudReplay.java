package org.acme.claims.replay;

import java.util.UUID;
import java.util.function.Function;

import io.quarkiverse.langchain4j.testing.evaluation.Parameters;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudAgent;

/**
 * The replay function: runs the fraud agent, on a recorded input.
 */
public class FraudReplay {

    private final FraudAgent agent;

    /**
     * Creates the replay.
     *
     * @param agent the agent, with today's prompt and model
     */
    public FraudReplay(FraudAgent agent) {
        this.agent = agent;
    }

    /**
     * Returns the function to give to the scorer of the evaluation.
     *
     * @return the function from a sample's parameters to the new assessment
     */
    public Function<Parameters, FraudAssessment> function() {
        return parameters -> agent.assess(parameters.get(1, UUID.class), parameters.get(0, FraudCase.class));
    }
}
