package org.acme.claims.estimate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.acme.claims.llm.LlmConfig;
import org.junit.jupiter.api.Test;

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

    private static EstimateExtractor extractor(Supplier<String> answer) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from(answer.get())).build();
            }
        };
        LlmConfig config = () -> Duration.ofMillis(300);
        return new LlmEstimateExtractor(model, config);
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
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        EstimateExtractor slow = extractor(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return MARIE;
        });

        assertThatThrownBy(() -> slow.extract(ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
    }

    @Test
    void failsWhenTheAnswerCannotBeMapped() {
        assertThatThrownBy(() -> extractor(() -> "I could not read this estimate").extract(ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }

    @Test
    void closesItsExecutorWhenTheBeanIsDestroyed() {
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from(MARIE)).build();
            }
        };
        LlmEstimateExtractor extractor = new LlmEstimateExtractor(model, () -> Duration.ofMillis(300), executor);

        extractor.close();

        assertThat(executor.isShutdown()).isTrue();
    }
}
