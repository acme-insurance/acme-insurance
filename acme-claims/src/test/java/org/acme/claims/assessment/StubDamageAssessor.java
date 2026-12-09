package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.damage.DamageAssessment;
import org.acme.claims.damage.DamageAssessor;
import org.acme.claims.damage.DamageType;
import org.acme.claims.damage.Severity;
import org.acme.claims.documents.Document;

import java.util.List;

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
            List.of("roof", "hood", "windscreen"), true, "Many small round dents on horizontal surfaces.");

    private volatile RuntimeException failure;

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
    }

    @Override
    public DamageAssessment assess(String claimDescription, List<Document> photos) {
        if (failure != null) {
            throw failure;
        }
        return HAIL;
    }
}
