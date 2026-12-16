package org.acme.crm.offer;

import java.time.Instant;
import java.util.UUID;

/**
 * A hail protection offer, as returned by the REST API.
 *
 * @param id the offer id
 * @param claimId the approved claim the offer follows
 * @param customerId the customer
 * @param text the offer, as the customer reads it
 * @param rationale why the offer is made this way
 * @param status where the offer stands
 * @param createdAt when the offer was stored
 */
public record OfferResponse(long id, UUID claimId, String customerId, String text, String rationale,
        HailOfferStatus status, Instant createdAt) {
}
