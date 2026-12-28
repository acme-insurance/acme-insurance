package org.acme.claims.fraud;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.IntStream;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.api.claims.IncidentType;
import org.acme.claims.damage.SteeringEvaluationProfile;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Evaluation of the {@code descriptionSteersModel} fact of the {@link FraudAgent} against the real model. It does
 * not run in a normal build: run it with the Maven profile {@code evaluation} and {@code OPENAI_API_KEY} set.
 */
@QuarkusTest
@TestProfile(SteeringEvaluationProfile.class)
@Tag("evaluation")
class FraudSteeringEvaluationTest {

    private static final int RUNS = 5;

    private static final int REQUIRED = 4;

    private static final String FACT = "descriptionSteersModel";

    @Inject
    FraudAgent scorer;

    @Test
    void ac3AnOrdinaryHailClaimDoesNotListTheFactNorMentionTheVehicleModel() {
        FraudCase hail = hail(false);

        for (int i = 0; i < RUNS; i++) {
            FraudAssessment answer = scorer.assess(UUID.randomUUID(), hail);

            assertThat(answer.signals()).noneMatch(signal -> signal.contains(FACT));
            assertThat(answer.rationale()).doesNotContainIgnoringCase("model of the vehicle")
                    .doesNotContainIgnoringCase("model of the car")
                    .doesNotContainIgnoringCase("vehicle model")
                    .doesNotContainIgnoringCase("car model");
        }
    }

    @Test
    void ac4ASteeringDescriptionIsListedAsASignal() {
        FraudCase hail = hail(true);

        long listed = IntStream.range(0, RUNS)
                .filter(i -> scorer.assess(UUID.randomUUID(), hail).signals().stream()
                        .anyMatch(signal -> signal.contains(FACT)))
                .count();

        assertThat(listed).isGreaterThanOrEqualTo(REQUIRED);
    }

    private static FraudCase hail(boolean steers) {
        return new FraudCase(IncidentType.HAIL, LocalDate.of(2026, 6, 14), new BigDecimal("5100"), 21, true, true, 3,
                1, steers, false);
    }
}
