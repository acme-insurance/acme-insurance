package org.acme.claims.damage;

import java.util.List;
import java.util.UUID;

import org.acme.claims.documents.Document;

/**
 * Agent that looks at the photos of a claim and says what damage they show.
 */
public interface DamageAssessor {

    /**
     * Assesses the damage shown by the photos.
     *
     * @param claimId the claim the photos belong to, the subject of the audit entry
     * @param claimDescription the description of the claim, as written by the customer
     * @param photos the photos, at most 5, each {@code image/jpeg} or {@code image/png}
     * @return the assessment
     * @throws IllegalArgumentException if there are more than 5 photos or one is not a JPEG or PNG image
     * @throws DamageAssessmentException if the model times out or its answer cannot be mapped
     */
    DamageAssessment assess(UUID claimId, String claimDescription, List<Document> photos);
}
