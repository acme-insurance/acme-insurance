package org.acme.claims;

import java.util.UUID;

/**
 * Signal emitted once a claim is registered and stored. The assessment starts when it is received.
 *
 * @param claimId the id of the registered claim
 */
public record ClaimRegistered(UUID claimId) {
}
