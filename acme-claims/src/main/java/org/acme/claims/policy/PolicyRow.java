package org.acme.claims.policy;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.acme.api.policy.PolicyRecord;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * A policy of the Policy database, kept up to date from the policy topic. It never holds {@code medical_notes}.
 */
@Entity
@Table(name = "policy_read")
public class PolicyRow extends PanacheEntity {

    @Column(nullable = false, unique = true)
    public String number;

    @Column(nullable = false)
    public String customerId;

    public String type;

    public String region;

    public LocalDate startDate;

    public LocalDate endDate;

    public int deductible;

    @Column(name = "cover_limit")
    public int coverLimit;

    /**
     * The source LSN of the last change applied to this row.
     */
    @Column(nullable = false)
    public long sourceLsn;

    public long sourceTsMs;

    /**
     * Finds a policy by its number.
     *
     * @param number the policy number
     * @return the row, empty when there is none
     */
    public static Optional<PolicyRow> findByNumber(String number) {
        return find("number", number).firstResultOptional();
    }

    /**
     * Lists the policies of a customer.
     *
     * @param customerId the customer id
     * @return the rows, empty when there are none
     */
    public static List<PolicyRow> listForCustomer(String customerId) {
        return list("customerId", customerId);
    }

    /**
     * Applies a change event: an update or insert when its LSN is newer than the stored one, a delete likewise.
     *
     * @param record the change event
     */
    public static void apply(PolicyRecord record) {
        TableProgress.advance("policy", record.sourceLsn(), record.sourceTsMs());
        Optional<PolicyRow> existing = findByNumber(record.number());
        if (existing.isPresent() && existing.get().sourceLsn >= record.sourceLsn()) {
            return;
        }
        if (record.deleted()) {
            existing.ifPresent(PolicyRow::delete);
            return;
        }
        PolicyRow row = existing.orElseGet(PolicyRow::new);
        row.number = record.number();
        row.customerId = record.customerId();
        row.type = record.type();
        row.region = record.region();
        row.startDate = record.startDate();
        row.endDate = record.endDate();
        row.deductible = record.deductible();
        row.coverLimit = record.limit();
        row.sourceLsn = record.sourceLsn();
        row.sourceTsMs = record.sourceTsMs();
        row.persist();
    }
}
