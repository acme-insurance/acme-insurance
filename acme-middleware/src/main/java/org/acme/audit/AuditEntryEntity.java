package org.acme.audit;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import io.quarkus.panache.common.Sort;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;

/**
 * One row of the audit log table.
 */
@Entity
@Table(name = "audit_log")
public class AuditEntryEntity extends PanacheEntity {

    @Column(nullable = false, length = 200)
    public String subject;

    @Column(nullable = false, length = 200)
    public String actor;

    @Column(nullable = false, length = 200)
    public String action;

    @Column(nullable = false, columnDefinition = "text")
    public String details;

    @Column(nullable = false)
    public Instant recordedAt;

    /**
     * Lists the rows of one subject in the order they were recorded.
     *
     * @param subject the subject id
     * @return the rows, empty when there are none
     */
    public static List<AuditEntryEntity> listBySubject(String subject) {
        return list("subject", Sort.by("id"), subject);
    }
}
