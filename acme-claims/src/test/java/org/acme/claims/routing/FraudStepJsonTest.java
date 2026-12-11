package org.acme.claims.routing;

import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.FraudStep;
import org.acme.api.claims.ProposalResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FraudStepJsonTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void aProposalStoredBeforeTheEnumStillParses() {
        ProposalResponse proposal = mapper.readValue("""
                {"fraud":{"level":"MEDIUM","signals":["new garage"],"rationale":"Seen twice"}}
                """, ProposalResponse.class);

        assertThat(proposal.fraud().level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(proposal.fraud().signals()).containsExactly("new garage");
    }

    @Test
    void theLevelIsWrittenAsItsPlainName() {
        String json = mapper.writeValueAsString(new FraudStep(FraudLevel.HIGH, List.of(), "why"));

        assertThat(json).contains("\"level\":\"HIGH\"");
    }

    @Test
    void aNullLevelIsRejected() {
        assertThatThrownBy(() -> new FraudStep(null, List.of(), "why"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aStoredLevelThatIsNotKnownFailsToRead() {
        assertThatThrownBy(() -> mapper.readValue("""
                {"fraud":{"level":"EXTREME","signals":[],"rationale":"why"}}
                """, ProposalResponse.class)).isInstanceOf(JacksonException.class);
    }
}
