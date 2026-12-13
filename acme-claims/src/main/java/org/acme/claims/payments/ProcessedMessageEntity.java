package org.acme.claims.payments;

import io.quarkus.hibernate.orm.panache.PanacheEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * An {@code outbox-id} that Payments already processed. It is stored in the transaction of the payment.
 */
@Entity
@Table(name = "payment_processed_message")
public class ProcessedMessageEntity extends PanacheEntity {

    @Column(nullable = false, updatable = false, unique = true)
    public String outboxId;

    /**
     * Tells whether a message with this outbox id was already processed.
     *
     * @param outboxId the value of the {@code outbox-id} header
     * @return true if the id is known
     */
    public static boolean existsByOutboxId(String outboxId) {
        return count("outboxId", outboxId) > 0;
    }
}
