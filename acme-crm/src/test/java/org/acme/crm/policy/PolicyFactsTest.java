package org.acme.crm.policy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class PolicyFactsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> ALLOWED_KEYS =
            Set.of("number", "customerId", "productType", "options", "startDate", "endDate", "customerSince");

    @Inject
    ActivePolicies policies;

    @Test
    void ac1_carPolicyWithoutOptions() {
        Optional<PolicyFacts> facts = policies.findFacts("CAR-2024-0042");

        assertThat(facts).isPresent();
        assertThat(facts.get().productType()).isEqualTo(ProductType.CAR);
        assertThat(facts.get().options()).isEmpty();
        assertThat(facts.get().startDate()).hasToString("2024-05-01");
        assertThat(facts.get().endDate()).hasToString("2027-04-30");
    }

    @Test
    void ac2_carPolicyWithHailProtection() {
        Optional<PolicyFacts> facts = policies.findFacts("CAR-2025-0310");

        assertThat(facts).isPresent();
        assertThat(facts.get().productType()).isEqualTo(ProductType.CAR);
        assertThat(facts.get().options()).containsExactly(PolicyOption.HAIL_PROTECTION);
    }

    @Test
    void ac3_unknownPolicyIsEmpty() {
        assertThat(policies.findFacts("CAR-0000-0000")).isEmpty();
    }

    @Test
    void nullOptionsBecomeEmptyList() {
        PolicyFacts facts = new PolicyFacts(ProductType.CAR, null, LocalDate.parse("2024-05-01"), LocalDate.parse("2027-04-30"));

        assertThat(facts.options()).isEmpty();
    }

    @Test
    void sampleFileHasOnlyAllowedKeys() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("sample/policies.json")) {
            JsonNode sample = MAPPER.readTree(in);

            assertThat(sample.size()).isPositive();
            assertOnlyAllowedKeys(sample);
        }
    }

    @Test
    void extraKeyFailsTheKeyCheck() throws IOException {
        JsonNode sample = MAPPER.readTree("""
                [{"number": "CAR-1", "customerId": "C-1", "productType": "CAR", "options": [],
                  "startDate": "2024-05-01", "endDate": "2027-04-30", "medicalNote": "x"}]
                """);

        assertThatThrownBy(() -> assertOnlyAllowedKeys(sample))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("medicalNote");
    }

    private static void assertOnlyAllowedKeys(JsonNode policies) {
        assertThat(keysOf(policies)).isSubsetOf(ALLOWED_KEYS);
    }

    private static Set<String> keysOf(JsonNode policies) {
        Set<String> keys = new TreeSet<>();
        policies.forEach(policy -> policy.fieldNames().forEachRemaining(keys::add));
        return keys;
    }
}
