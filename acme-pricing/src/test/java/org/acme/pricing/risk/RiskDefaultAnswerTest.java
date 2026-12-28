package org.acme.pricing.risk;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.acme.api.claims.IncidentType;
import org.acme.api.pricing.RiskLevel;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/**
 * The Pricing agent on the shared stub chat model, when a test sets no answer.
 */
@QuarkusTest
class RiskDefaultAnswerTest {

    @Inject
    RiskAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    @AfterEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac1TheAgentReturnsTheDefaultAnswerOfPricing() {
        RiskAssessment assessment = agent.assess("risk-default-" + UUID.randomUUID(),
                new RiskFacts(IncidentType.HAIL, "FR-IDF", 12, new BigDecimal("48000.00"), 1));

        assertThat(assessment.level()).isEqualTo(RiskLevel.LOW);
        assertThat(assessment.rationale()).isEqualTo("stubbed answer");
    }
}
