package org.acme.claims.policy;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.Optional;

/**
 * The last position and commit time applied to one read table, kept in a row of its own so that a delete is still
 * reported after it removed its row.
 */
@Entity
@Table(name = "table_progress")
public class TableProgress extends PanacheEntity {

    @Column(name = "table_name", nullable = false, unique = true)
    public String tableName;

    @Column(nullable = false)
    public long sourceLsn;

    public long sourceTsMs;

    /**
     * Finds the progress of a table.
     *
     * @param tableName the table name
     * @return the progress, empty when no change was recorded
     */
    public static Optional<TableProgress> findByTable(String tableName) {
        return find("tableName", tableName).firstResultOptional();
    }

    /**
     * Moves the position and commit time of a table forward. A position that is not newer changes nothing. The
     * transaction first takes a lock on the table name that is held until it ends, so two first changes of a table
     * cannot both insert its row.
     *
     * @param tableName the table name
     * @param lsn       the source position of the change
     * @param tsMs      the commit time of the change, in epoch milliseconds
     */
    public static void advance(String tableName, long lsn, long tsMs) {
        getEntityManager().createNativeQuery("select pg_advisory_xact_lock(hashtext(?1))")
                .setParameter(1, "table_progress:" + tableName).getSingleResult();
        Optional<TableProgress> existing = findByTable(tableName);
        if (existing.isPresent() && existing.get().sourceLsn >= lsn) {
            return;
        }
        TableProgress progress = existing.orElseGet(TableProgress::new);
        progress.tableName = tableName;
        progress.sourceLsn = lsn;
        progress.sourceTsMs = tsMs;
        progress.persist();
    }
}
