package org.acme.claims.policy;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.acme.api.policy.CoverageRecord;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * A cover of a policy, kept up to date from the coverage topic. There is no foreign key to the policy table: a coverage
 * can arrive before its policy.
 */
@Entity
@Table(name = "coverage_read", uniqueConstraints = @UniqueConstraint(columnNames = { "policy_number", "name" }))
public class CoverageRow extends PanacheEntity {

    @Column(name = "policy_number", nullable = false)
    public String policyNumber;

    @Column(nullable = false)
    public String name;

    public LocalDate since;

    /**
     * The source LSN of the last change applied to this row.
     */
    @Column(nullable = false)
    public long sourceLsn;

    public long sourceTsMs;

    /**
     * Finds a cover by policy number and name.
     *
     * @param policyNumber the policy number
     * @param name         the cover name
     * @return the row, empty when there is none
     */
    public static Optional<CoverageRow> findByKey(String policyNumber, String name) {
        return find("policyNumber = ?1 and name = ?2", policyNumber, name).firstResultOptional();
    }

    /**
     * Lists the covers of a policy.
     *
     * @param policyNumber the policy number
     * @return the rows, empty when there are none
     */
    public static List<CoverageRow> listForPolicy(String policyNumber) {
        return list("policyNumber", policyNumber);
    }

    /**
     * Applies a change event: an update or insert when its LSN is newer than the stored one, a delete likewise.
     *
     * @param record the change event
     */
    public static void apply(CoverageRecord record) {
        TableProgress.advance("coverage", record.sourceLsn(), record.sourceTsMs());
        Optional<CoverageRow> existing = findByKey(record.policyNumber(), record.name());
        if (existing.isPresent() && existing.get().sourceLsn >= record.sourceLsn()) {
            return;
        }
        if (record.deleted()) {
            existing.ifPresent(CoverageRow::delete);
            return;
        }
        CoverageRow row = existing.orElseGet(CoverageRow::new);
        row.policyNumber = record.policyNumber();
        row.name = record.name();
        row.since = record.since();
        row.sourceLsn = record.sourceLsn();
        row.sourceTsMs = record.sourceTsMs();
        row.persist();
    }
}
