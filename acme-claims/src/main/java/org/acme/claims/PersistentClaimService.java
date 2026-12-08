package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PersistentClaimService implements ClaimService {

    private final ClaimRepository repository;

    public PersistentClaimService(ClaimRepository repository) {
        this.repository = repository;
    }

    @Override
    public ClaimResponse register(ClaimRegistrationRequest request) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<ClaimResponse> find(UUID id) {
        throw new UnsupportedOperationException();
    }
}
