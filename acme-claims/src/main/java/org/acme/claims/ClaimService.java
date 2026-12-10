package org.acme.claims;

import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Registers claims and reads them back.
 */
public interface ClaimService {

    ClaimResponse register(ClaimRegistrationRequest request);

    Optional<ClaimResponse> find(UUID id);

    /**
     * Lists the claims that wait for an adjuster.
     *
     * @return the claims, empty when there are none
     */
    List<AdjusterClaimResponse> awaitingAdjuster();
}
