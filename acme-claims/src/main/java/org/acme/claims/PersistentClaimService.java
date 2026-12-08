package org.acme.claims;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PersistentClaimService implements ClaimService {

    private final ClaimRepository repository;

    public PersistentClaimService(ClaimRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public ClaimResponse register(ClaimRegistrationRequest request) {
        ClaimEntity claim = new ClaimEntity();
        claim.policyNumber = request.policyNumber();
        claim.incidentDate = request.incidentDate();
        claim.incidentType = request.incidentType();
        claim.description = request.description();
        claim.documentIds = new ArrayList<>(request.documentIds());
        claim.status = ClaimStatus.REGISTERED;
        repository.persist(claim);
        return toResponse(claim);
    }

    @Override
    @Transactional
    public Optional<ClaimResponse> find(UUID id) {
        return Optional.ofNullable(repository.findById(id)).map(PersistentClaimService::toResponse);
    }

    private static ClaimResponse toResponse(ClaimEntity claim) {
        return new ClaimResponse(claim.id, claim.policyNumber, claim.incidentDate, claim.incidentType,
                claim.description, List.copyOf(claim.documentIds), claim.status);
    }
}
