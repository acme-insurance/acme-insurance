package org.acme.audit;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import io.quarkus.panache.common.Sort;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One row of the audit log table.
 */
@Entity
@Table(name = "audit_log", indexes = @Index(name = "audit_log_subject_idx", columnList = "subject"))
public class AuditEntryEntity extends PanacheEntity {

    @Column(nullable = false, length = 200)
    public String subject;

    @Column(nullable = false, length = 200)
    public String actor;

    @Column(nullable = false, length = 200)
    public String action;

    /**
     * The person the entry was made for. Null when there is no person.
     */
    @Column(name = "on_behalf_of", length = 200)
    public String onBehalfOf;

    /**
     * The application that recorded the entry. Null for entries recorded before the column existed.
     */
    @Column(length = 200)
    public String workload;

    @Column(nullable = false, columnDefinition = "text")
    public String details;

    @Column(nullable = false)
    public Instant recordedAt;

    /**
     * SHA-256 of the fields and of the hash before, in hex. Null for entries recorded before the chain existed.
     */
    @Column(length = 64)
    public String hash;

    /**
     * Lists the rows of one subject in the order they were recorded.
     *
     * @param subject the subject id
     * @return the rows, empty when there are none
     */
    public static List<AuditEntryEntity> listBySubject(String subject) {
        return list("subject", Sort.by("id"), subject);
    }

    /**
     * Finds the newest row of one subject, the one with the highest id.
     *
     * @param subject the subject id
     * @return the newest row, empty when the subject has none
     */
    public static Optional<AuditEntryEntity> findNewestBySubject(String subject) {
        return find("subject", Sort.by("id").descending(), subject).page(0, 1).firstResultOptional();
    }

    /**
     * Lists the rows of one action and actor recorded in a time window, oldest first.
     *
     * @param action the action
     * @param actor the actor
     * @param from the start of the window, included
     * @param to the end of the window, excluded
     * @param limit the most rows to return
     * @return the rows, empty when there are none
     */
    public static List<AuditEntryEntity> listWindow(String action, String actor, Instant from, Instant to,
            int limit) {
        return find("action = ?1 and actor = ?2 and recordedAt >= ?3 and recordedAt < ?4",
                Sort.by("recordedAt").and("id"), action, actor, from, to).page(0, limit).list();
    }
}
