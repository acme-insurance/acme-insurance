package org.acme.crm.retention;

import java.time.Instant;
import java.util.UUID;

/**
 * An open retention task, as returned by the REST API.
 *
 * @param customerId the customer to call
 * @param claimId the rejected claim
 * @param reason why the customer should be called
 * @param createdAt when the task was created
 */
public record RetentionTaskResponse(String customerId, UUID claimId, String reason, Instant createdAt) {
}
