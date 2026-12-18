package org.acme.claims.payments;

import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The private {@code Run} record of the payment workflow holds only what the workflow reads.
 */
class ClaimPaymentWorkflowRunRecordTest {

    @Test
    void ac1RunHasNoCancelledComponent() throws ClassNotFoundException {
        Class<?> run = Class.forName(ClaimPaymentWorkflow.class.getName() + "$Run");

        assertThat(run.getRecordComponents()).extracting(RecordComponent::getName).doesNotContain("cancelled");
        assertThat(Arrays.stream(run.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("id", "instance", "settled", "waiting", "thread", "listening");
    }
}
