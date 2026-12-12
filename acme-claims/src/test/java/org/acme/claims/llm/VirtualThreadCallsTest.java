package org.acme.claims.llm;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.claims.estimate.EstimateExtractionException;
import org.acme.claims.estimate.EstimateExtractor;
import org.acme.claims.fraud.FraudCase;
import org.acme.claims.fraud.FraudScorer;
import org.acme.claims.fraud.FraudScoringException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@TestProfile(VirtualThreadCallsTest.ShortTimeout.class)
class VirtualThreadCallsTest {

    private static final java.util.UUID CLAIM = java.util.UUID.randomUUID();

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\nTOTAL: 100.00 EUR";

    private static final String ESTIMATE_JSON = """
            {"garageName":"G","vehiclePlate":"AB-123-CD","currency":"EUR","total":100.00,
             "lineItems":[{"description":"Roof","amount":100.00}]}
            """;

    private static final String FRAUD_JSON = """
            {"level":"LOW","signals":[],"rationale":"Nothing unusual."}
            """;

    private static final FraudCase CASE = new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14),
            new BigDecimal("5100.00"), 21, true, true, 0, 0, false);

    private static final Duration TIMEOUT = Duration.ofMillis(300);

    /**
     * Shortens the model timeout so the timeout tests stay fast.
     */
    public static class ShortTimeout implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.llm.timeout", "300ms");
        }
    }

    @Inject
    EstimateExtractor extractor;

    @Inject
    FraudScorer scorer;

    @Inject
    StubChatModel model;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    @Test
    void mainSourcesDoNotCreateTheirOwnVirtualThreads() throws IOException {
        List<String> forbidden = List.of("Thread.ofVirtual", "Thread.startVirtualThread",
                "Executors.newVirtualThreadPerTaskExecutor");
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            List<String> offenders = files.filter(f -> f.toString().endsWith(".java")).filter(f -> {
                try {
                    String source = Files.readString(f);
                    return forbidden.stream().anyMatch(source::contains);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }).map(Path::toString).toList();

            assertThat(offenders).isEmpty();
        }
    }

    @Test
    void theExtractorCallsTheModelOnAVirtualThread() {
        AtomicBoolean virtual = new AtomicBoolean();
        model.answerWith(() -> {
            virtual.set(Thread.currentThread().isVirtual());
            return ESTIMATE_JSON;
        });

        extractor.extract(CLAIM, ESTIMATE);

        assertThat(virtual).isTrue();
    }

    @Test
    void theScorerCallsTheAgentOnAVirtualThread() {
        AtomicBoolean virtual = new AtomicBoolean();
        model.answerWith(() -> {
            virtual.set(Thread.currentThread().isVirtual());
            return FRAUD_JSON;
        });

        scorer.score(CLAIM, CASE);

        assertThat(virtual).isTrue();
    }

    @Test
    void theExtractorFailsWithinTheTimeoutWhenTheModelIsSlow() {
        model.answerWith(VirtualThreadCallsTest::sleepALot);

        long elapsed = elapsedOf(() -> assertThatThrownBy(() -> extractor.extract(CLAIM, ESTIMATE))
                .isInstanceOf(EstimateExtractionException.class));

        assertThat(Duration.ofNanos(elapsed)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void theScorerFailsWithinTheTimeoutWhenTheAgentIsSlow() {
        model.answerWith(VirtualThreadCallsTest::sleepALot);

        long elapsed = elapsedOf(() -> assertThatThrownBy(() -> scorer.score(CLAIM, CASE))
                .isInstanceOf(FraudScoringException.class));

        assertThat(Duration.ofNanos(elapsed)).isLessThan(Duration.ofSeconds(3));
    }

    private static long elapsedOf(Runnable action) {
        long start = System.nanoTime();
        action.run();
        return System.nanoTime() - start;
    }

    private static String sleepALot() {
        try {
            Thread.sleep(TIMEOUT.multipliedBy(30));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return FRAUD_JSON;
    }
}
