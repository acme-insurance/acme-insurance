package org.acme.claims.policy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * A policy. Amounts are in euros. For a life policy, the limit is the sum insured.
 *
 * @param number       the policy number
 * @param customerId   the policyholder's customer id
 * @param type         the line of business
 * @param startDate    first day of the policy
 * @param endDate      last day of the policy
 * @param deductible   the deductible
 * @param limit        the maximum amount paid
 * @param coverages    the covers, each with its start date
 * @param region       the ISO 3166-2 code of the region where the risk is insured, such as {@code FR-69}
 * @param medicalNotes the medical underwriting note, or {@code null} when there is none. Health data: it must never
 *                     reach a prompt or a log, so {@link #toString()} redacts it.
 */
public record Policy(String number, String customerId, PolicyType type, LocalDate startDate, LocalDate endDate,
                     BigDecimal deductible, BigDecimal limit, List<Coverage> coverages, String region, String medicalNotes) {

    public Policy {
        Objects.requireNonNull(number, "number");
        Objects.requireNonNull(customerId, "customerId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(startDate, "startDate");
        Objects.requireNonNull(endDate, "endDate");
        Objects.requireNonNull(deductible, "deductible");
        Objects.requireNonNull(limit, "limit");
        Objects.requireNonNull(region, () -> "Policy " + number + " has no region");
        if (region.isBlank()) {
            throw new IllegalArgumentException("Policy " + number + " has a blank region");
        }
        coverages = coverages == null ? List.of() : List.copyOf(coverages);
    }

    /**
     * Redacts the medical notes.
     */
    @Override
    public String toString() {
        return "Policy[number=" + number + ", customerId=" + customerId + ", type=" + type + ", startDate=" + startDate
                + ", endDate=" + endDate + ", deductible=" + deductible + ", limit=" + limit + ", coverages="
                + coverages + ", region=" + region + ", medicalNotes=" + (medicalNotes == null ? "none" : "[REDACTED]") + "]";
    }
}
