package org.acme.crm.policy;

import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * In-process fake of the policy administration system, loaded from a JSON sample file.
 */
@ApplicationScoped
public class FakeActivePolicies implements ActivePolicies {

    private final List<SamplePolicy> policies;
    private final Clock clock;

    public FakeActivePolicies(PolicyFakeConfig config, ObjectMapper mapper, Clock clock) {
        this.clock = clock;
        this.policies = load(mapper, config.policiesResource());
    }

    @Override
    public int countActive(String customerId) {
        LocalDate today = LocalDate.now(clock);
        return (int) policies.stream()
                .filter(policy -> policy.customerId().equals(customerId))
                .filter(policy -> !today.isBefore(policy.startDate()) && !today.isAfter(policy.endDate()))
                .count();
    }

    @Override
    public Optional<PolicyFacts> findFacts(String policyNumber) {
        return policies.stream()
                .filter(policy -> policy.number().equals(policyNumber))
                .findFirst()
                .map(policy -> new PolicyFacts(policy.productType(), policy.options(), policy.startDate(), policy.endDate()));
    }

    @Override
    public OptionalInt monthsBeforeRenewal(String policyNumber) {
        LocalDate today = LocalDate.now(clock);
        return policies.stream()
                .filter(policy -> policy.number().equals(policyNumber))
                .findFirst()
                .map(policy -> OptionalInt.of((int) ChronoUnit.MONTHS.between(today, policy.endDate())))
                .orElseGet(OptionalInt::empty);
    }

    @Override
    public OptionalInt yearsAsCustomer(String customerId) {
        LocalDate today = LocalDate.now(clock);
        return policies.stream()
                .filter(policy -> policy.customerId().equals(customerId))
                .map(policy -> policy.customerSince() != null ? policy.customerSince() : policy.startDate())
                .min(Comparator.naturalOrder())
                .map(start -> OptionalInt.of((int) ChronoUnit.YEARS.between(start, today)))
                .orElseGet(OptionalInt::empty);
    }

    private static List<SamplePolicy> load(ObjectMapper mapper, String resource) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Sample resource not found: " + resource);
            }
            return mapper.readValue(in, new TypeReference<List<SamplePolicy>>() { });
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read sample resource " + resource, e);
        }
    }

    /**
     * A policy of the sample file.
     *
     * @param number the policy number
     * @param customerId the policyholder's customer id
     * @param productType the product type
     * @param options the options of the policy
     * @param startDate first day of the policy
     * @param endDate last day of the policy
     * @param customerSince the date the customer joined, as in the Policy database; may be absent, then the
     *                      start date of the policy stands in for it
     */
    record SamplePolicy(String number, String customerId, ProductType productType, List<PolicyOption> options,
                        LocalDate startDate, LocalDate endDate, LocalDate customerSince) {
    }
}
