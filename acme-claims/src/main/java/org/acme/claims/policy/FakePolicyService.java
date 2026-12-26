package org.acme.claims.policy;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * In-process fake of the policy administration system, loaded from JSON sample files.
 */
@ApplicationScoped
@Typed(FakePolicyService.class)
public class FakePolicyService implements PolicyService {

    private final Map<String, Customer> customers;
    private final Map<String, Policy> policies;

    public FakePolicyService(PolicyFakeConfig config, ObjectMapper mapper) {
        this.customers = load(mapper, config.customersResource(), new TypeReference<List<Customer>>() { })
                .stream().collect(Collectors.toUnmodifiableMap(Customer::id, Function.identity()));
        this.policies = load(mapper, config.policiesResource(), new TypeReference<List<Policy>>() { })
                .stream().collect(Collectors.toUnmodifiableMap(Policy::number, Function.identity()));
    }

    @Override
    public Optional<Policy> findPolicy(String policyNumber) {
        return Optional.ofNullable(policyNumber).map(policies::get);
    }

    @Override
    public List<Policy> policiesOf(String customerId) {
        return policies.values().stream()
                .filter(policy -> policy.customerId().equals(customerId))
                .sorted(Comparator.comparing(Policy::number))
                .toList();
    }

    @Override
    public Optional<Customer> findCustomer(String customerId) {
        return Optional.ofNullable(customerId).map(customers::get);
    }

    private static <T> List<T> load(ObjectMapper mapper, String resource, TypeReference<List<T>> type) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Sample resource not found: " + resource);
            }
            return mapper.readValue(in, type);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read sample resource " + resource, e);
        }
    }
}
