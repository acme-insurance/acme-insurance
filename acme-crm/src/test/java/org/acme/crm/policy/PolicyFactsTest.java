package org.acme.crm.policy;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class PolicyFactsTest {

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
    void ac4_sampleFileHasNoMedicalNote() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("sample/policies.json")) {
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8).toLowerCase();
            assertThat(json).doesNotContain("medical").doesNotContain("health").doesNotContain("note");
        }
    }
}
