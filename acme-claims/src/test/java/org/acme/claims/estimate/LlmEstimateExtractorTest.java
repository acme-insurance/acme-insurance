package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.acme.claims.llm.LlmConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmEstimateExtractorTest {

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\nTOTAL: 5,100.00 EUR";

    private static final String MARIE = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Paintless dent repair, hood","amount":1150.00},
                          {"description":"Windscreen replacement","amount":1300.00},
                          {"description":"Labour (14 h)","amount":1200.00}]}
            """;

    private static final String INCONSISTENT = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5102.50,
             "lineItems":[{"description":"Roof","amount":1450.00},{"description":"Hood","amount":1150.00},
                          {"description":"Windscreen","amount":1300.00},{"description":"Labour","amount":1200.00}]}
            """;

    /**
     * Executor double that counts the tasks it runs.
     */
    private static final class CountingExecutor extends ThreadPoolExecutor {

        private final AtomicInteger tasks = new AtomicInteger();

        CountingExecutor() {
            super(0, Integer.MAX_VALUE, 1, TimeUnit.SECONDS, new SynchronousQueue<>());
        }

        @Override
        public void execute(Runnable command) {
            tasks.incrementAndGet();
            super.execute(command);
        }
    }

    private static final CountingExecutor EXECUTOR = new CountingExecutor();

    @AfterAll
    static void closeExecutor() {
        EXECUTOR.shutdownNow();
    }

    private static final Duration GENEROUS_TIMEOUT = Duration.ofSeconds(5);

    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);

    private static String withTotal(String total) {
        return MARIE.replace("\"total\":5100.00", "\"total\":" + total);
    }

    private static EstimateExtractor extractor(Supplier<String> answer) {
        return extractor(answer, GENEROUS_TIMEOUT);
    }

    private static EstimateExtractor extractor(Supplier<String> answer, Duration timeout) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from(answer.get())).build();
            }
        };
        LlmConfig config = () -> timeout;
        return new LlmEstimateExtractor(model, config, EXECUTOR);
    }

    @Test
    void runsTheModelCallOnTheInjectedExecutorAndDoesNotCloseIt() {
        CountingExecutor injected = new CountingExecutor();
        try {
            ChatModel model = new ChatModel() {
                @Override
                public ChatResponse doChat(ChatRequest request) {
                    return ChatResponse.builder().aiMessage(AiMessage.from(MARIE)).build();
                }
            };
            LlmConfig config = () -> GENEROUS_TIMEOUT;

            new LlmEstimateExtractor(model, config, injected).extract(ESTIMATE);

            assertThat(injected.tasks).hasValue(1);
            assertThat(injected.isShutdown()).isFalse();
        } finally {
            injected.shutdownNow();
        }
    }

    @Test
    void extractsMariesEstimate() {
        ExtractedEstimate result = extractor(() -> MARIE).extract(ESTIMATE);

        assertThat(result.lineItems()).hasSizeGreaterThanOrEqualTo(3);
        assertThat(result.total()).isEqualByComparingTo(new BigDecimal("5100.00"));
        assertThat(result.currency()).isEqualTo("EUR");
        assertThat(result.consistent()).isTrue();
    }

    @Test
    void flagsATotalThatDiffersFromTheLineItemsByMoreThanOneUnit() {
        ExtractedEstimate result = extractor(() -> INCONSISTENT).extract(ESTIMATE);

        assertThat(result.consistent()).isFalse();
    }

    @Test
    void acceptsATotalThatDiffersFromTheLineItemsByExactlyOneUnit() {
        assertThat(extractor(() -> withTotal("5101.00")).extract(ESTIMATE).consistent()).isTrue();
    }

    @Test
    void flagsATotalThatDiffersFromTheLineItemsByJustOverOneUnit() {
        assertThat(extractor(() -> withTotal("5101.01")).extract(ESTIMATE).consistent()).isFalse();
    }

    @Test
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        EstimateExtractor slow = extractor(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return MARIE;
        }, SHORT_TIMEOUT);

        assertThatThrownBy(() -> slow.extract(ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
    }

    @Test
    void failsWhenTheAnswerCannotBeMapped() {
        assertThatThrownBy(() -> extractor(() -> "I could not read this estimate").extract(ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\t"})
    void rejectsNullOrBlankTextWithoutCallingTheModel(String text) {
        AtomicInteger calls = new AtomicInteger();
        EstimateExtractor extractor = extractor(() -> {
            calls.incrementAndGet();
            return MARIE;
        });

        assertThatThrownBy(() -> extractor.extract(text)).isInstanceOf(EstimateExtractionException.class);
        assertThat(calls).hasValue(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"garageName", "vehiclePlate", "currency"})
    void rejectsAJsonNullField(String field) {
        String answer = MARIE.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":null");

        assertThat(answer).isNotEqualTo(MARIE);
        assertThatThrownBy(() -> extractor(() -> answer).extract(ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"garageName", "vehiclePlate", "currency"})
    void rejectsABlankField(String field) {
        String answer = MARIE.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":\"  \"");

        assertThat(answer).isNotEqualTo(MARIE);
        assertThatThrownBy(() -> extractor(() -> answer).extract(ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }

    @Test
    void returnsTheTextFieldsWhenTheyAreNonBlank() {
        ExtractedEstimate result = extractor(() -> MARIE).extract(ESTIMATE);

        assertThat(result.garageName()).isEqualTo("Carrosserie Martin");
        assertThat(result.vehiclePlate()).isEqualTo("AB-123-CD");
        assertThat(result.currency()).isEqualTo("EUR");
    }
}
