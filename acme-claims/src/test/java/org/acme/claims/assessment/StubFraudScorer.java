package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.fraud.FraudAssessment;
import org.acme.claims.fraud.FraudCase;
import org.acme.api.claims.FraudLevel;
import org.acme.claims.fraud.FraudScorer;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Test double for the fraud agent: a medium score by default, or a failure. It records the cases it receives.
 */
@Alternative
@ApplicationScoped
public class StubFraudScorer implements FraudScorer {

    /**
     * What the stub says about Marie's claim.
     */
    public static final FraudAssessment MEDIUM = new FraudAssessment(FraudLevel.MEDIUM,
            List.of("comprehensive cover added 21 days before the incident"), "Recent cover change.");

    private final List<FraudCase> cases = new CopyOnWriteArrayList<>();
    private volatile RuntimeException failure;
    private volatile FraudAssessment answer = MEDIUM;

    /**
     * Makes every following call throw.
     *
     * @param failure what to throw
     */
    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /**
     * Makes every following call answer the given assessment.
     *
     * @param answer what to answer
     */
    public void respondWith(FraudAssessment answer) {
        this.answer = answer;
    }

    /**
     * The cases received so far, oldest first.
     *
     * @return a copy of the cases
     */
    public List<FraudCase> cases() {
        return List.copyOf(cases);
    }

    /**
     * Restores the default behaviour and forgets the cases.
     */
    public void reset() {
        failure = null;
        answer = MEDIUM;
        cases.clear();
    }

    @Override
    public FraudAssessment score(java.util.UUID claimId, FraudCase fraudCase) {
        cases.add(fraudCase);
        if (failure != null) {
            throw failure;
        }
        return answer;
    }
}
