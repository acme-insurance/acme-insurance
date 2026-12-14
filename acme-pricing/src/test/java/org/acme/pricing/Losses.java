package org.acme.pricing;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/**
 * Reads and clears the stored losses in a transaction, for tests that poll from their own thread.
 */
@ApplicationScoped
class Losses {

    @Transactional
    void clear() {
        LossEntity.deleteAll();
    }

    @Transactional
    List<LossEntity> all() {
        return LossEntity.listAll();
    }

    @Transactional
    boolean hasOutboxId(String outboxId) {
        return LossEntity.findByOutboxId(outboxId).isPresent();
    }

    @Transactional
    long countByOutboxId(String outboxId) {
        return LossEntity.count("outboxId", outboxId);
    }
}
