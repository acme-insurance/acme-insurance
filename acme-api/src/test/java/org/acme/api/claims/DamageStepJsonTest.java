package org.acme.api.claims;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DamageStepJsonTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void aProposalStoredBeforeTheFlagReadsAsFalse() {
        ProposalResponse proposal = mapper.readValue("""
                {"damage":{"damageType":"HAIL","severity":"MINOR","affectedParts":["roof"],
                "consistentWithDescription":true,"rationale":"Dents"}}
                """, ProposalResponse.class);

        assertThat(proposal.damage().descriptionSteersModel()).isFalse();
    }

    @Test
    void aStoredFlagSetToTrueReadsAsTrue() {
        ProposalResponse proposal = mapper.readValue("""
                {"damage":{"damageType":"HAIL","severity":"MINOR","affectedParts":["roof"],
                "consistentWithDescription":true,"rationale":"Dents","descriptionSteersModel":true}}
                """, ProposalResponse.class);

        assertThat(proposal.damage().descriptionSteersModel()).isTrue();
    }

    @Test
    void aNullFlagReadsAsFalse() {
        DamageStep step = new DamageStep("HAIL", "MINOR", List.of(), true, "Dents", null);

        assertThat(step.descriptionSteersModel()).isFalse();
    }
}
