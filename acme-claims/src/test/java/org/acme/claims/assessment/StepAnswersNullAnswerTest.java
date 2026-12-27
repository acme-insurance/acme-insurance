package org.acme.claims.assessment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.StepAnswers;
import org.acme.claims.StoredAnswer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An agent step that returns no answer leaves nothing in the store.
 */
@QuarkusTest
class StepAnswersNullAnswerTest {

    private final UUID claimId = UUID.randomUUID();

    @Inject
    StepAnswers answers;

    @AfterEach
    void clean() {
        QuarkusTransaction.requiringNew().run(() -> StoredAnswer.deleteOf(claimId));
    }

    private long stored() {
        return QuarkusTransaction.requiringNew().call(() -> StoredAnswer.countOf(claimId));
    }

    @Test
    void ac1NoAnswerIsStoredWhenTheAgentReturnsNothing() {
        String answer = answers.reuseOrRun(claimId, "customer", "input", String.class, () -> null);

        assertThat(answer).isNull();
        assertThat(stored()).isZero();
    }

    @Test
    void ac2TheAgentIsCalledAgainWhileOtherStepsReuseTheirAnswer() {
        AtomicInteger customerCalls = new AtomicInteger();
        AtomicInteger fraudCalls = new AtomicInteger();

        for (int i = 0; i < 2; i++) {
            answers.reuseOrRun(claimId, "fraud", "input", String.class, () -> {
                fraudCalls.incrementAndGet();
                return "LOW";
            });
            answers.reuseOrRun(claimId, "customer", "input", String.class, () -> {
                customerCalls.incrementAndGet();
                return null;
            });
        }

        assertThat(customerCalls).hasValue(2);
        assertThat(fraudCalls).hasValue(1);
        assertThat(stored()).isEqualTo(1);
    }
}
