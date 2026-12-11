package org.acme.outbox;

import java.util.List;

/**
 * Transactional outbox: events are stored in the same transaction as the business change, so none is lost or
 * invented. Publishing the stored events is a separate step.
 */
public interface Outbox {

    /**
     * Stores one event. Joins the transaction of the caller, or runs in its own when there is none.
     *
     * @param type the event type
     * @param payload the event payload, JSON text that is stored and returned unchanged
     */
    void add(String type, String payload);

    /**
     * Lists the stored events.
     *
     * @return the events in insertion order, empty when there are none
     */
    List<OutboxEvent> list();
}
