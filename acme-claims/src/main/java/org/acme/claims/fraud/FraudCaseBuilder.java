package org.acme.claims.fraud;

import org.acme.api.claims.IncidentType;
import org.acme.claims.damage.DamageAssessment;
import org.acme.claims.estimate.ExtractedEstimate;
import org.acme.claims.policy.Coverage;
import org.acme.claims.policy.Policy;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;

/**
 * Builds the {@link FraudCase} from what the earlier steps of the assessment produced.
 */
public final class FraudCaseBuilder {

    private FraudCaseBuilder() {
    }

    /**
     * Builds the derived facts of a claim.
     *
     * @param incidentType the kind of incident
     * @param incidentDate the day of the incident
     * @param policy the policy of the claim
     * @param damage the damage assessment
     * @param estimate the extracted estimate
     * @param previousClaimsCount number of earlier claims of the customer, without this one
     * @param suspiciousClaimsAtGarageCount number of earlier claims at the same garage scored MEDIUM or HIGH
     * @return the fraud case
     */
    public static FraudCase build(IncidentType incidentType, LocalDate incidentDate, Policy policy,
            DamageAssessment damage, ExtractedEstimate estimate, int previousClaimsCount,
            int suspiciousClaimsAtGarageCount) {
        LocalDate lastCoverChange = policy.coverages().stream().map(Coverage::since).max(Comparator.naturalOrder())
                .orElse(policy.startDate());
        int days = (int) Math.max(0, ChronoUnit.DAYS.between(lastCoverChange, incidentDate));
        return new FraudCase(incidentType, incidentDate, estimate.total(), days, damage.consistentWithDescription(),
                estimate.consistent(), previousClaimsCount, suspiciousClaimsAtGarageCount,
                damage.descriptionSteersModel(), estimate.textSteersModel());
    }
}
