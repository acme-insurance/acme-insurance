package org.acme.pricing.risk;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.acme.api.pricing.RiskLevel;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/**
 * Reads the stored risks in a transaction, for tests that poll from their own thread.
 */
@ApplicationScoped
public class Risks {

    @Transactional
    public List<RiskEntity> ofClaim(UUID claimId) {
        return RiskEntity.list("claimId", claimId);
    }

    @Transactional
    public long countOfPolicy(String policyNumber) {
        return RiskEntity.count("policyNumber", policyNumber);
    }

    @Transactional
    public void insert(UUID claimId, String policyNumber, RiskLevel level, String rationale, Instant at) {
        RiskEntity risk = new RiskEntity();
        risk.claimId = claimId;
        risk.policyNumber = policyNumber;
        risk.level = level;
        risk.rationale = rationale;
        risk.assessedAt = at;
        risk.persist();
    }
}
