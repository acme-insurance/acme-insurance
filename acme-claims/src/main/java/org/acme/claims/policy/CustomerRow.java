package org.acme.claims.policy;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.acme.api.policy.CustomerRecord;

import java.time.LocalDate;
import java.util.Optional;

/**
 * A customer of the Policy database, kept up to date from the customer topic.
 */
@Entity
@Table(name = "customer_read")
public class CustomerRow extends PanacheEntity {

    @Column(nullable = false, unique = true)
    public String customerId;

    public String firstName;

    public String lastName;

    public LocalDate customerSince;

    /**
     * The source LSN of the last change applied to this row.
     */
    @Column(nullable = false)
    public long sourceLsn;

    public long sourceTsMs;

    /**
     * Finds a customer by id.
     *
     * @param customerId the customer id
     * @return the row, empty when there is none
     */
    public static Optional<CustomerRow> findByCustomerId(String customerId) {
        return find("customerId", customerId).firstResultOptional();
    }

    /**
     * Applies a change event: an update or insert when its LSN is newer than the stored one, a delete likewise.
     *
     * @param record the change event
     */
    public static void apply(CustomerRecord record) {
        TableProgress.advance("customer", record.sourceLsn(), record.sourceTsMs());
        Optional<CustomerRow> existing = findByCustomerId(record.id());
        if (existing.isPresent() && existing.get().sourceLsn >= record.sourceLsn()) {
            return;
        }
        if (record.deleted()) {
            existing.ifPresent(CustomerRow::delete);
            return;
        }
        CustomerRow row = existing.orElseGet(CustomerRow::new);
        row.customerId = record.id();
        row.firstName = record.firstName();
        row.lastName = record.lastName();
        row.customerSince = record.customerSince();
        row.sourceLsn = record.sourceLsn();
        row.sourceTsMs = record.sourceTsMs();
        row.persist();
    }
}
