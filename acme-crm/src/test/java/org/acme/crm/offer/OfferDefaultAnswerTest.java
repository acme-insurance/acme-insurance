package org.acme.crm.offer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.acme.crm.policy.ProductType;
import org.acme.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

/**
 * The CRM agent on the shared stub chat model, when a test sets no answer.
 */
@QuarkusTest
class OfferDefaultAnswerTest {

    @Inject
    OfferAgent agent;

    @Inject
    StubChatModel model;

    @BeforeEach
    @AfterEach
    void resetModel() {
        model.reset();
    }

    @Test
    void ac2TheAgentReturnsTheDefaultAnswerOfCrm() {
        HailOffer offer = agent.write("claim-default-" + UUID.randomUUID(), new OfferFacts(ProductType.HOME, 7, 2));

        assertThat(offer.text()).isEqualTo("stubbed answer");
        assertThat(offer.rationale()).isEqualTo("stubbed answer");
    }
}
