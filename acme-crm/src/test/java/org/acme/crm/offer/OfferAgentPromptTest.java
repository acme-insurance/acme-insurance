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
 * The prompt the offer agent sends to the model.
 */
@QuarkusTest
class OfferAgentPromptTest {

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
    void ac4ThePromptHasTheFactsAndNotTheClaimId() {
        String claimId = "claim-prompt-" + UUID.randomUUID();

        agent.write(claimId, new OfferFacts(ProductType.HOME, 7, 2));

        String prompt = String.join("\n", model.messages());
        assertThat(prompt).contains("productType: HOME").contains("yearsAsCustomer: 7")
                .contains("monthsBeforeRenewal: 2").doesNotContain(claimId);
    }

    @Test
    void thePromptForbidsPromisesOfMoney() {
        agent.write("claim-prompt-" + UUID.randomUUID(), new OfferFacts(ProductType.CAR, 12, 3));

        assertThat(String.join("\n", model.messages())).contains("Never promise or mention a discount");
    }
}
