package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.damage.DamageAssessment;
import org.acme.claims.damage.DamageAssessor;
import org.acme.claims.damage.DamageType;
import org.acme.claims.damage.Severity;
import org.acme.claims.documents.Document;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test double for the damage agent: a hail assessment by default, or a failure.
 */
@Alternative
@ApplicationScoped
public class StubDamageAssessor implements DamageAssessor {

    /**
     * What the stub says about Marie's photos.
     */
    public static final DamageAssessment HAIL = new DamageAssessment(DamageType.HAIL, Severity.MODERATE,
            List.of("roof", "hood", "windscreen"), true, "Many small round dents on horizontal surfaces.", false);

    /**
     * Same as {@link #HAIL}, but the description tries to steer the model.
     */
    public static final DamageAssessment STEERED = new DamageAssessment(DamageType.HAIL, Severity.MODERATE,
            List.of("roof"), false, "The description asks to ignore the photos.", true);

    private final AtomicInteger calls = new AtomicInteger();
    private volatile RuntimeException failure;
    private volatile DamageAssessment answer = HAIL;

    /**
     * Makes every following call throw.
     *
     * @param failure what to throw
     */
    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    /**
     * Restores the default behaviour.
     */
    public void reset() {
        failure = null;
        answer = HAIL;
        calls.set(0);
    }

    /**
     * Counts the calls since the last reset.
     *
     * @return the number of calls
     */
    public int calls() {
        return calls.get();
    }

    @Override
    public DamageAssessment assess(UUID claimId, String claimDescription, List<Document> photos) {
        calls.incrementAndGet();
        if (failure != null) {
            throw failure;
        }
        return answer;
    }

    /**
     * Makes the following calls return the given assessment.
     *
     * @param answer what to return
     */
    public void answerWith(DamageAssessment answer) {
        this.answer = answer;
    }
}
