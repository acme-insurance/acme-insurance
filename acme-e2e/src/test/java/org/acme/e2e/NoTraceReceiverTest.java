package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/**
 * Marie's claim on the Compose stack after the trace receiver is stopped: the applications work without it (ADR 0016).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NoTraceReceiverTest {

    private final MarieClaimDriver marie = new MarieClaimDriver();
    private FakeOpenAiServer model;

    @BeforeAll
    void startStackWithoutTheReceiver() {
        model = new FakeOpenAiServer();
        ComposeStack.up("http://host.docker.internal:" + model.port() + "/v1/");
        ComposeStack.stop("lgtm");
    }

    @AfterAll
    void stopStack() {
        ComposeStack.down(getClass());
        model.close();
    }

    @Test
    void ac2PricingAndCrmConsumeTheClaimEventsAndReachTheFinalStateOfTheEndToEndTest() throws Exception {
        marie.register();
        marie.approve();

        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions()
                .untilAsserted(() -> assertThat(marie.outcomeSizes()).containsExactly(1, 1, 1));
    }
}
