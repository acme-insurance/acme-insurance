package org.acme.outbox;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import io.quarkus.panache.common.Sort;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.List;

/**
 * One row of the outbox table.
 */
@Entity
@Table(name = "outbox")
public class OutboxEntity extends PanacheEntity {

    @Column(nullable = false, length = 200)
    public String type;

    @Column(nullable = false, columnDefinition = "text")
    public String payload;

    @Column(nullable = false)
    public Instant createdAt;

    /**
     * Lists all rows in insertion order.
     *
     * @return the rows, empty when there are none
     */
    public static List<OutboxEntity> listInsertionOrder() {
        return listAll(Sort.by("id"));
    }

    /**
     * Lists the oldest rows in insertion order.
     *
     * @param limit the maximum number of rows
     * @return at most {@code limit} rows, empty when there are none
     */
    public static List<OutboxEntity> listInsertionOrder(int limit) {
        return findAll(Sort.by("id")).page(0, limit).list();
    }
}
