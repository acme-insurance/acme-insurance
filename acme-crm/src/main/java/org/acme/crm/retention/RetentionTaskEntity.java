package org.acme.crm.retention;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A call to make to a customer whose claim was rejected, because the customer holds several policies.
 */
@Entity
@Table(name = "retention_task")
public class RetentionTaskEntity extends PanacheEntity {

    @Column(nullable = false, updatable = false)
    public String customerId;

    @Column(nullable = false, updatable = false, unique = true)
    public UUID claimId;

    @Column(nullable = false, updatable = false)
    public String reason;

    @Column(nullable = false, updatable = false)
    public Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    public RetentionTaskStatus status;

    /**
     * Lists the newest open tasks, newest first. Tasks created at the same instant come in reverse id order.
     *
     * @param limit the maximum number of tasks
     * @return the open tasks, empty if there is none
     */
    public static List<RetentionTaskEntity> listOpen(int limit) {
        return find("status = ?1 order by createdAt desc, id desc", RetentionTaskStatus.OPEN).page(0, limit).list();
    }

    /**
     * Lists the open tasks of a claim, oldest first.
     *
     * @param claimId the claim id
     * @return the open tasks of the claim, empty if there is none
     */
    public static List<RetentionTaskEntity> listOpenByClaimId(UUID claimId) {
        return list("status = ?1 and claimId = ?2 order by createdAt, id", RetentionTaskStatus.OPEN, claimId);
    }

    /**
     * Tells whether a task exists for a claim.
     *
     * @param claimId the claim id
     * @return true if a task exists
     */
    public static boolean existsByClaimId(UUID claimId) {
        return count("claimId", claimId) > 0;
    }
}
