package org.acme.claims.coverage;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.IncidentType;
import org.acme.claims.policy.Policy;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Decides whether a claim is covered by the policy terms and how much Acme would pay. Plain application logic, no
 * LLM call.
 */
@ApplicationScoped
public class CoverageChecker {

    /**
     * Checks a claim against a policy.
     *
     * @param policy        the policy
     * @param incidentDate  the date of the incident
     * @param type          the kind of incident
     * @param claimedAmount the claimed amount in euros
     * @return the coverage decision with its rationale
     */
    public CoverageResult check(Policy policy, LocalDate incidentDate, IncidentType type, BigDecimal claimedAmount) {
        throw new UnsupportedOperationException();
    }
}
