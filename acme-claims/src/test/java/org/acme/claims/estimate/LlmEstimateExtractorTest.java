package org.acme.claims.estimate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.acme.redaction.TermRedactionService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

    private static EstimateExtractor extractor(Supplier<EstimateAnswer> answer) {
        EstimateAgent agent = (claimId, text) -> answer.get();
        return new LlmEstimateExtractor(agent, new TermRedactionService(() -> List.of()));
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

    private static final String HOSPITAL_ESTIMATE = "Garage de l'Hôpital - Lyon\nTOTAL: 5,100.00 EUR";

    private static EstimateExtractor hospitalExtractor(java.util.function.BiFunction<java.util.UUID, String, EstimateAnswer> agent) {
        return new LlmEstimateExtractor(agent::apply, new TermRedactionService(() -> List.of("Hôpital")));
    }

    private static EstimateAnswer hospitalAnswer(String garage, String lineItem) {
        return new EstimateAnswer(garage, "AB-123-CD", "EUR", new BigDecimal("100.00"),
                List.of(new EstimateLineItem(lineItem, new BigDecimal("100.00"))));
    }

    @Test
    void ac1TheGarageNameKeepsTheWordThatWasRedacted() {
        ExtractedEstimate result = hospitalExtractor(
                (id, text) -> hospitalAnswer("Garage de l'[redacted-1] - Lyon", "Labour"))
                .extract(CLAIM, HOSPITAL_ESTIMATE);

        assertThat(result.garageName()).isEqualTo("Garage de l'Hôpital - Lyon");
    }

    @Test
    void ac2TheAgentNeverReceivesTheRedactedWord() {
        java.util.List<String> seen = new java.util.ArrayList<>();

        hospitalExtractor((id, text) -> {
            seen.add(text);
            return hospitalAnswer("Garage de l'[redacted-1] - Lyon", "Labour");
        }).extract(CLAIM, HOSPITAL_ESTIMATE);

        assertThat(seen).hasSize(1);
        assertThat(seen.getFirst()).doesNotContain("Hôpital").contains("[redacted-1]");
    }

    @Test
    void ac3ALineItemKeepsItsPlaceholder() {
        ExtractedEstimate result = hospitalExtractor(
                (id, text) -> hospitalAnswer("Garage de l'[redacted-1] - Lyon", "Visit at [redacted-1]"))
                .extract(CLAIM, HOSPITAL_ESTIMATE);

        assertThat(result.lineItems()).extracting(EstimateLineItem::description)
                .containsExactly("Visit at [redacted-1]");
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
}
