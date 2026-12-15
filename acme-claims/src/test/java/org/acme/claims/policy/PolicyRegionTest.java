package org.acme.claims.policy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every policy record has a region (ADR 0009).
 */
class PolicyRegionTest {

    private static PolicyFakeConfig config(String policiesResource) {
        return new PolicyFakeConfig() {
            @Override
            public String customersResource() {
                return "sample/customers.json";
            }

            @Override
            public String policiesResource() {
                return policiesResource;
            }
        };
    }

    @Test
    void ac3APolicyRecordWithoutRegionFailsStartupAndNamesThePolicyNumber() {
        assertThatThrownBy(() -> new FakePolicyService(config("sample/policies-without-region.json"),
                new ObjectMapper()))
                .hasStackTraceContaining("CAR-NO-REGION-1");
    }

    @Test
    void theSamplePoliciesAllHaveTheLyonRegion() {
        FakePolicyService service = new FakePolicyService(config("sample/policies.json"), new ObjectMapper());

        assertThat(service.policiesOf("C-1001")).hasSize(3).extracting(Policy::region).containsOnly("FR-69");
    }
}
