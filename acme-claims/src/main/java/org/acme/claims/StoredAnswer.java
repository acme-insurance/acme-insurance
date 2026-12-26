package org.acme.claims;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

/**
 * The typed answer of one agent step of an assessment, kept so that an assessment that starts again does not call
 * the agent again (ADR 0015). Deleted when the assessment ends.
 */
@Entity
@Table(name = "stored_answer", uniqueConstraints = @UniqueConstraint(columnNames = { "claimId", "step" }))
public class StoredAnswer extends PanacheEntity {

    @Column(nullable = false)
    public UUID claimId;

    @Column(nullable = false, length = 50)
    public String step;

    /**
     * Hash of the input of the agent when the answer was stored.
     */
    @Column(nullable = false, length = 64)
    public String inputHash;

    @Column(nullable = false, length = 20000)
    public String answerJson;

    /**
     * Finds the stored answer of a step.
     *
     * @param claimId the claim
     * @param step the step name
     * @return the answer, or null when there is none
     */
    public static StoredAnswer of(UUID claimId, String step) {
        return find("claimId = ?1 and step = ?2", claimId, step).firstResult();
    }

    /**
     * Counts the stored answers of a claim.
     *
     * @param claimId the claim
     * @return the number of answers
     */
    public static long countOf(UUID claimId) {
        return count("claimId", claimId);
    }

    /**
     * Deletes the stored answers of a claim.
     *
     * @param claimId the claim
     */
    public static void deleteOf(UUID claimId) {
        delete("claimId", claimId);
    }
}
