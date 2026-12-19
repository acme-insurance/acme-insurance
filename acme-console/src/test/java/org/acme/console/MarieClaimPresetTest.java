package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.IncidentType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The claim form of screen 01 starts from a preset of Marie that the console keeps in its own resources. The bundler
 * inlines the preset into the bundle, so the tests read the file from the classpath.
 */
@QuarkusTest
@WithTestResource(ClaimsRegistrationStub.class)
class MarieClaimPresetTest {

    private static final String PRESET = "web/app/presets/marie.json";
    private static final Pattern SCRIPT_SRC = Pattern.compile("<script[^>]*src=\"([^\"]+)\"");

    @Inject
    ObjectMapper mapper;

    @Inject
    Validator validator;

    @BeforeAll
    static void anEarlierTestLeftAClaimBehind() {
        ClaimsRegistrationStub.RECEIVED.add("{}");
    }

    @AfterEach
    void everyTestLeavesAClaimBehind() {
        ClaimsRegistrationStub.RECEIVED.add("{}");
    }

    @BeforeEach
    void forgetClaimsPostedByOtherTests() {
        ClaimsRegistrationStub.reset();
    }

    @Test
    void presetIsAValidHailClaimRequestWithTheFourDocuments() throws IOException {
        ClaimRegistrationRequest request = mapper.readValue(presetText(), ClaimRegistrationRequest.class);

        assertThat(validator.validate(request)).isEmpty();
        assertThat(request.incidentType()).isEqualTo(IncidentType.HAIL);
        assertThat(request.documentIds())
                .containsExactly("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003");
    }

    @Test
    void consoleForwardsThePresetToClaimsUnchangedAndReturnsTheClaimId() throws IOException {
        String preset = presetText();

        String answer = given().contentType("application/json").body(preset)
                .when().post("/api/claims/claims")
                .then().statusCode(201).extract().asString();

        assertThat(mapper.readTree(answer).get("id").asText()).isEqualTo(ClaimsRegistrationStub.CLAIM_ID);
        assertThat(ClaimsRegistrationStub.RECEIVED).hasSize(1);
        assertThat(mapper.readTree(ClaimsRegistrationStub.RECEIVED.getFirst())).isEqualTo(mapper.readTree(preset));
    }

    @Test
    void consoleForwardsThePresetWhenAnotherTestAlreadyPostedAClaim() throws IOException {
        String preset = presetText();
        given().contentType("application/json").body(preset).when().post("/api/claims/claims").then().statusCode(201);

        assertThat(ClaimsRegistrationStub.RECEIVED).hasSize(1);
    }

    @Test
    void presetHoldsNoFieldOutsideTheClaimRegistrationRequest() throws IOException {
        JsonNode node = mapper.readTree(presetText());
        Set<String> allowed = Arrays.stream(ClaimRegistrationRequest.class.getRecordComponents())
                .map(component -> component.getName()).collect(Collectors.toSet());

        List<String> fields = node.propertyNames().stream().toList();

        assertThat(fields).isNotEmpty().isSubsetOf(allowed);
    }

    @Test
    void theBundleDefinesAcmeClaimForm() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-claim-form\"");
    }

    private String presetText() throws IOException {
        try (InputStream stream = Thread.currentThread().getContextClassLoader().getResourceAsStream(PRESET)) {
            assertThat(stream).as(PRESET + " on the classpath").isNotNull();
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
