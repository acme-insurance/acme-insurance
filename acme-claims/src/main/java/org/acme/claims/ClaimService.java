package org.acme.claims;

import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;

import java.util.Optional;
import java.util.UUID;

/**
 * Registers claims and reads them back.
 */
public interface ClaimService {

    ClaimResponse register(ClaimRegistrationRequest request);

    Optional<ClaimResponse> find(UUID id);
}
