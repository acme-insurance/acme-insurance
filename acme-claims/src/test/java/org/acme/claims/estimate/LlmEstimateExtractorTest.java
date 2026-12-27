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
import org.acme.claims.damage.HealthTermRedactor;
import org.acme.llm.LlmConfig;
import org.acme.promptversion.HashedPromptVersions;
import tools.jackson.databind.ObjectMapper;
import org.acme.llm.TestLlmConfig;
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

    private static final Duration GENEROUS_TIMEOUT = Duration.ofSeconds(5);

    private static EstimateExtractor extractor(Supplier<EstimateAnswer> answer) {
        return extractor(answer, GENEROUS_TIMEOUT);
    }

    private static EstimateExtractor extractor(Supplier<EstimateAnswer> answer, Duration timeout) {
        EstimateAgent agent = text -> answer.get();
        LlmConfig config = TestLlmConfig.of(timeout);
        return new LlmEstimateExtractor(agent, config, new RecordingAuditLog(), new HashedPromptVersions(),
                new ObjectMapper(), new HealthTermRedactor(() -> List.of()));
    }

    @Test
    void ac1TheFlagOfTheAnswerIsKeptInTheExtractedEstimate() {
        EstimateAnswer steering = new EstimateAnswer("Carrosserie Martin", "AB-123-CD", "EUR",
                MARIE.total(), MARIE.lineItems(), true);

        assertThat(extractor(() -> steering).extract(CLAIM, ESTIMATE).textSteersModel()).isTrue();
        assertThat(extractor(() -> MARIE).extract(CLAIM, ESTIMATE).textSteersModel()).isFalse();
    }

    @Test
    void mainSourcesNeverReferenceTheChatModel() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            List<Path> offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> {
                        try {
                            String code = Files.readString(f);
                            return java.util.regex.Pattern.compile("\\b(ChatModel|ChatLanguageModel)\\b").matcher(code).find();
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

        assertThat(result.garageName()).isEqualTo("CARROSSERIE MARTIN - Lyon");
        assertThat(result.vehiclePlate()).isEqualTo("AB-123-CD");
        assertThat(result.currency()).isEqualTo("EUR");
        assertThat(result.total()).isEqualByComparingTo(new BigDecimal("5100.00"));
        assertThat(result.lineItems()).isEqualTo(MARIE.lineItems());
        assertThat(result.consistent()).isTrue();
    }

    private static EstimateAnswer answerWithGarage(String garage) {
        EstimateAnswer m = MARIE;
        return new EstimateAnswer(garage, m.vehiclePlate(), m.currency(), m.total(), m.lineItems());
    }

    @ParameterizedTest
    @ValueSource(strings = { "CARROSSERIE MARTIN", "Carrosserie Martin", "CARROSSERIE MARTIN - Lyon" })
    void ac1TheGarageNameIsTheWholeLineOfTheEstimate(String answered) {
        ExtractedEstimate result = extractor(() -> answerWithGarage(answered)).extract(CLAIM, ESTIMATE);

        assertThat(result.garageName()).isEqualTo("CARROSSERIE MARTIN - Lyon");
    }

    @Test
    void ac2TheFirstLineThatHoldsTheNameWinsAndOuterSpacesGo() {
        String estimate = "  Carrosserie Martin - Lyon  \nCARROSSERIE MARTIN - Paris\nTOTAL: 5,100.00 EUR";

        ExtractedEstimate result = extractor(() -> answerWithGarage(" carrosserie martin ")).extract(CLAIM, estimate);

        assertThat(result.garageName()).isEqualTo("Carrosserie Martin - Lyon");
    }

    @Test
    void ac3ANameOnNoLineStaysAsTheModelAnswered() {
        ExtractedEstimate result = extractor(() -> answerWithGarage("Garage Dupont")).extract(CLAIM, ESTIMATE);

        assertThat(result.garageName()).isEqualTo("Garage Dupont");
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
