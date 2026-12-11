package org.acme.claims.estimate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.acme.audit.RecordingAuditLog;
import org.acme.claims.llm.LlmConfig;
import org.acme.promptversion.HashedPromptVersions;
import tools.jackson.databind.ObjectMapper;
import org.acme.claims.llm.TestLlmConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmEstimateExtractorTest {

    private static final java.util.UUID CLAIM = java.util.UUID.randomUUID();

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\nTOTAL: 5,100.00 EUR";

    private static EstimateAnswer answer(String total) {
        return new EstimateAnswer("Carrosserie Martin", "AB-123-CD", "EUR", new BigDecimal(total),
                List.of(new EstimateLineItem("Paintless dent repair, roof", new BigDecimal("1450.00")),
                        new EstimateLineItem("Paintless dent repair, hood", new BigDecimal("1150.00")),
                        new EstimateLineItem("Windscreen replacement", new BigDecimal("1300.00")),
                        new EstimateLineItem("Labour (14 h)", new BigDecimal("1200.00"))));
    }

    private static final EstimateAnswer MARIE = answer("5100.00");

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

    private static EstimateExtractor extractor(Supplier<EstimateAnswer> answer) {
        return extractor(answer, GENEROUS_TIMEOUT);
    }

    private static EstimateExtractor extractor(Supplier<EstimateAnswer> answer, Duration timeout) {
        EstimateAgent agent = text -> answer.get();
        LlmConfig config = TestLlmConfig.of(timeout);
        return new LlmEstimateExtractor(agent, config, EXECUTOR, new RecordingAuditLog(), new HashedPromptVersions(),
                new ObjectMapper());
    }

    @Test
    void runsTheAgentCallOnTheInjectedExecutorAndDoesNotCloseIt() {
        CountingExecutor injected = new CountingExecutor();
        try {
            EstimateAgent agent = text -> MARIE;
            LlmConfig config = TestLlmConfig.of(GENEROUS_TIMEOUT);

            new LlmEstimateExtractor(agent, config, injected, new RecordingAuditLog(), new HashedPromptVersions(),
                    new ObjectMapper()).extract(CLAIM, ESTIMATE);

            assertThat(injected.tasks).hasValue(1);
            assertThat(injected.isShutdown()).isFalse();
        } finally {
            injected.shutdownNow();
        }
    }

    @Test
    void mainSourcesNeverReferenceTheChatModel() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            List<Path> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> {
                        try {
                            String code = Files.readString(f);
                            return code.contains("ChatModel") || code.contains("ChatLanguageModel");
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }).toList();

            assertThat(offenders).isEmpty();
        }
    }

    @Test
    void extractsMariesEstimate() {
        ExtractedEstimate result = extractor(() -> MARIE).extract(CLAIM, ESTIMATE);

        assertThat(result.garageName()).isEqualTo("Carrosserie Martin");
        assertThat(result.vehiclePlate()).isEqualTo("AB-123-CD");
        assertThat(result.currency()).isEqualTo("EUR");
        assertThat(result.total()).isEqualByComparingTo(new BigDecimal("5100.00"));
        assertThat(result.lineItems()).isEqualTo(MARIE.lineItems());
        assertThat(result.consistent()).isTrue();
    }

    @Test
    void flagsATotalThatDiffersFromTheLineItemsByMoreThanOneUnit() {
        assertThat(extractor(() -> answer("5102.50")).extract(CLAIM, ESTIMATE).consistent()).isFalse();
    }

    @Test
    void acceptsATotalThatDiffersFromTheLineItemsByExactlyOneUnit() {
        assertThat(extractor(() -> answer("5101.00")).extract(CLAIM, ESTIMATE).consistent()).isTrue();
    }

    @Test
    void flagsATotalThatDiffersFromTheLineItemsByJustOverOneUnit() {
        assertThat(extractor(() -> answer("5101.01")).extract(CLAIM, ESTIMATE).consistent()).isFalse();
    }

    @Test
    void failsWhenTheAgentDoesNotAnswerWithinTheTimeout() {
        EstimateExtractor slow = extractor(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return MARIE;
        }, SHORT_TIMEOUT);

        long start = System.nanoTime();
        assertThatThrownBy(() -> slow.extract(CLAIM, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void failsWhenTheAgentCallFails() {
        assertThatThrownBy(() -> extractor(() -> {
            throw new IllegalStateException("boom");
        }).extract(CLAIM, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
    }

    @Test
    void failsWhenTheAgentAnswersNothing() {
        assertThatThrownBy(() -> extractor(() -> null).extract(CLAIM, ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\t"})
    void rejectsNullOrBlankTextWithoutCallingTheAgent(String text) {
        AtomicInteger calls = new AtomicInteger();
        EstimateExtractor extractor = extractor(() -> {
            calls.incrementAndGet();
            return MARIE;
        });

        assertThatThrownBy(() -> extractor.extract(CLAIM, text)).isInstanceOf(EstimateExtractionException.class);
        assertThat(calls).hasValue(0);
    }

    private static Stream<EstimateAnswer> answersMissingAField() {
        EstimateAnswer m = MARIE;
        return Stream.of(
                new EstimateAnswer(null, m.vehiclePlate(), m.currency(), m.total(), m.lineItems()),
                new EstimateAnswer("  ", m.vehiclePlate(), m.currency(), m.total(), m.lineItems()),
                new EstimateAnswer(m.garageName(), null, m.currency(), m.total(), m.lineItems()),
                new EstimateAnswer(m.garageName(), "  ", m.currency(), m.total(), m.lineItems()),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), null, m.total(), m.lineItems()),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), " ", m.total(), m.lineItems()),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), m.currency(), null, m.lineItems()),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), m.currency(), m.total(), null),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), m.currency(), m.total(),
                        java.util.Arrays.asList(new EstimateLineItem("x", null))),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), m.currency(), m.total(),
                        java.util.Arrays.asList(new EstimateLineItem(" ", BigDecimal.ONE))),
                new EstimateAnswer(m.garageName(), m.vehiclePlate(), m.currency(), m.total(),
                        java.util.Arrays.asList((EstimateLineItem) null)));
    }

    @ParameterizedTest
    @MethodSource("answersMissingAField")
    void rejectsAnAnswerThatMissesARequiredField(EstimateAnswer incomplete) {
        assertThatThrownBy(() -> extractor(() -> incomplete).extract(CLAIM, ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class);
    }
}
