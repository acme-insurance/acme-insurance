package org.acme.claims.coverage;

import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.IncidentType;
import org.acme.claims.policy.Policy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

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
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(incidentDate, "incidentDate");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(claimedAmount, "claimedAmount");

        if (incidentDate.isBefore(policy.startDate()) || incidentDate.isAfter(policy.endDate())) {
            return notCovered("Not covered: the policy was not active on " + incidentDate + " (period "
                    + policy.startDate() + " to " + policy.endDate() + ").");
        }
        String required = requiredCoverage(type);
        boolean hasCoverage = policy.coverages().stream()
                .anyMatch(c -> c.name().equals(required) && !c.since().isAfter(incidentDate));
        if (!hasCoverage) {
            return notCovered("Not covered: the policy has no " + required + " coverage started on or before "
                    + incidentDate + ", required for " + type + " incidents.");
        }
        BigDecimal payable = claimedAmount.subtract(policy.deductible()).min(policy.limit()).max(BigDecimal.ZERO);
        return new CoverageResult(true, payable, policy.deductible(),
                "Covered by " + required + ": claimed " + claimedAmount + " minus deductible " + policy.deductible()
                        + ", capped at the limit " + policy.limit() + ", gives a payable amount of " + payable + ".");
    }

    private static CoverageResult notCovered(String rationale) {
        return new CoverageResult(false, BigDecimal.ZERO, BigDecimal.ZERO, rationale);
    }

    private static String requiredCoverage(IncidentType type) {
        return switch (type) {
            case HAIL -> "COMPREHENSIVE";
        };
    }
}
