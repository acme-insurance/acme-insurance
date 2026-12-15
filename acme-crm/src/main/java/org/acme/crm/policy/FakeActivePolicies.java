package org.acme.crm.policy;

import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * In-process fake of the policy administration system, loaded from a JSON sample file.
 */
@ApplicationScoped
public class FakeActivePolicies implements ActivePolicies {

    private final List<SamplePolicy> policies;

    public FakeActivePolicies(PolicyFakeConfig config, ObjectMapper mapper) {
        this.policies = load(mapper, config.policiesResource());
    }

    @Override
    public int countActive(String customerId) {
        LocalDate today = LocalDate.now();
        return (int) policies.stream()
                .filter(policy -> policy.customerId().equals(customerId))
                .filter(policy -> !today.isBefore(policy.startDate()) && !today.isAfter(policy.endDate()))
                .count();
    }

    @Override
    public Optional<PolicyFacts> findFacts(String policyNumber) {
        throw new UnsupportedOperationException();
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
     * @param startDate first day of the policy
     * @param endDate last day of the policy
     */
    record SamplePolicy(String number, String customerId, LocalDate startDate, LocalDate endDate) {
    }
}
