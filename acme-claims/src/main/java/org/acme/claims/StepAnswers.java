package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Stores the answer of each agent step and gives it back when the input of the agent is the same.
 */
@ApplicationScoped
public class StepAnswers {

    /**
     * Returns the stored answer of the step when its input hash matches and it can be read; otherwise runs the
     * action and stores its answer.
     *
     * @param claimId the claim
     * @param step the step name
     * @param input the input of the agent, hashed to tell whether an answer is still valid
     * @param type the type of the answer
     * @param action calls the agent
     * @param <T> the type of the answer
     * @return the answer
     */
    public <T> T reuseOrRun(UUID claimId, String step, Object input, Class<T> type, Supplier<T> action) {
        throw new UnsupportedOperationException();
    }
}
