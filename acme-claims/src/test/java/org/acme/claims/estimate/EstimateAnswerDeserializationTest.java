package org.acme.claims.estimate;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the deserialization of the model answer into {@link EstimateAnswer}, through the real AI Service and a stub
 * chat model that returns the JSON.
 */
@QuarkusTest
class EstimateAnswerDeserializationTest {

    private static final java.util.UUID CLAIM = java.util.UUID.randomUUID();

    private static final String ESTIMATE = "CARROSSERIE MARTIN - Lyon\nTOTAL: 100.00 EUR";

    private static final String TEMPLATE = """
            {"garageName":%s,"vehiclePlate":%s,"currency":%s,"total":100.00,
             "lineItems":[{"description":"Labour","amount":100.00}]}
            """;

    @Inject
    EstimateExtractor extractor;

    @Inject
    StubChatModel model;

    @AfterEach
    void resetModel() {
        model.reset();
    }

    private void modelAnswers(String garageName, String vehiclePlate, String currency) {
        String json = TEMPLATE.formatted(garageName, vehiclePlate, currency);
        model.answerWith(request -> json);
    }

    @Test
    void acceptsAnAnswerWithStringFields() {
        modelAnswers("\"Carrosserie Martin\"", "\"AB-123-CD\"", "\"EUR\"");

        assertThat(extractor.extract(CLAIM, ESTIMATE).vehiclePlate()).isEqualTo("AB-123-CD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"123", "12.5", "true"})
    void rejectsAVehiclePlateThatIsNotAString(String plate) {
        modelAnswers("\"Carrosserie Martin\"", plate, "\"EUR\"");

        assertThatThrownBy(() -> extractor.extract(CLAIM, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"name\":\"Martin\"}", "[\"Martin\"]", "42"})
    void rejectsAGarageNameThatIsNotAString(String garage) {
        modelAnswers(garage, "\"AB-123-CD\"", "\"EUR\"");

        assertThatThrownBy(() -> extractor.extract(CLAIM, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"code\":\"EUR\"}", "[\"EUR\"]", "978"})
    void rejectsACurrencyThatIsNotAString(String currency) {
        modelAnswers("\"Carrosserie Martin\"", "\"AB-123-CD\"", currency);

        assertThatThrownBy(() -> extractor.extract(CLAIM, ESTIMATE)).isInstanceOf(EstimateExtractionException.class);
    }
}
