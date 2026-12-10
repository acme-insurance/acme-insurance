package org.acme.claims.routing;

import org.acme.api.claims.CustomerStep;
import org.acme.api.claims.ProposalResponse;
import org.acme.api.claims.RetentionRisk;
import org.acme.api.claims.ValueTier;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomerStepJsonTest {

    private static final String STORED = """
            {"productsHeld":["AUTO"],"tenureYears":3,"valueTier":"%s","retentionRisk":"%s","summary":"s"}
            """;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void aProposalJsonStoredBeforeTheChangeStillParses() {
        CustomerStep step = mapper.readValue(STORED.formatted("HIGH", "MEDIUM"), CustomerStep.class);

        assertThat(step.valueTier()).isEqualTo(ValueTier.HIGH);
        assertThat(step.retentionRisk()).isEqualTo(RetentionRisk.MEDIUM);
    }

    @Test
    void theLevelsSerializeAsPlainNames() {
        String json = mapper.writeValueAsString(new CustomerStep(List.of(), 1, ValueTier.LOW, RetentionRisk.HIGH, "s"));

        assertThat(json).contains("\"valueTier\":\"LOW\"").contains("\"retentionRisk\":\"HIGH\"");
    }

    @Test
    void aNullValueTierIsRejected() {
        assertThatThrownBy(() -> new CustomerStep(List.of(), 1, null, RetentionRisk.LOW, "s"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("valueTier");
    }

    @Test
    void aNullRetentionRiskIsRejected() {
        assertThatThrownBy(() -> new CustomerStep(List.of(), 1, ValueTier.LOW, null, "s"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("retentionRisk");
    }

    @Test
    void anUnknownValueTierFailsToRead() {
        assertThatThrownBy(() -> mapper.readValue(STORED.formatted("VIP", "LOW"), CustomerStep.class))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void anUnknownRetentionRiskFailsToRead() {
        assertThatThrownBy(() -> mapper.readValue(STORED.formatted("LOW", "EXTREME"), CustomerStep.class))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void aProposalWithoutLevelsFailsToRead() {
        assertThatThrownBy(() -> mapper.readValue("{\"customer\":{\"summary\":\"s\"}}", ProposalResponse.class))
                .isInstanceOf(RuntimeException.class);
    }
}
