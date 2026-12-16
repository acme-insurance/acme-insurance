package org.acme.claims.e2e;

import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimApproved;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.FraudLevel;
import org.acme.api.claims.ValueTier;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.acme.claims.llm.StubChatModel;
import org.acme.claims.KafkaTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.acme.claims.ApprovedClaimStatus.assertApprovedOrPaid;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Marie's hail claim, steps 1 to 8 of the end-to-end flow, through REST only. The four agents run for real on top of a
 * stub chat model, so the prompts they build can be inspected and no model is reached.
 */
@QuarkusTest
class MarieHailClaimEndToEndTest {

    // These four answers must match the files in acme-e2e/src/test/resources/canned.
    private static final String ESTIMATE_ANSWER = """
            {"garageName":"Carrosserie Martin","vehiclePlate":"AB-123-CD","currency":"EUR","total":5100.00,
             "lineItems":[{"description":"Paintless dent repair, roof","amount":1450.00},
                          {"description":"Paintless dent repair, hood","amount":1150.00},
                          {"description":"Windscreen replacement","amount":1300.00},
                          {"description":"Labour (14 h)","amount":1200.00}]}
            """;

    private static final String DAMAGE_ANSWER = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,"rationale":"Many small round dents on horizontal surfaces."}
            """;

    private static final String FRAUD_ANSWER = """
            {"level":"MEDIUM","signals":["comprehensive cover added 21 days before the incident"],
             "rationale":"Recent cover change."}
            """;

    private static final String CUSTOMER_ANSWER = """
            {"valueTier":"HIGH","retentionRisk":"MEDIUM","summary":"Three contracts, long tenure."}
            """;

    @Inject
    StubChatModel model;

    @Inject
    ObjectMapper mapper;

    @BeforeEach
    void programTheModel() {
        ClaimCleanup.deleteAll();
        model.reset();
        model.answerWith((ChatRequest request) -> answerFor(request.messages().toString()));
    }

    private static String answerFor(String prompt) {
        if (prompt.contains("Extract the data of the garage estimate")) {
            return ESTIMATE_ANSWER;
        }
        if (prompt.contains("attached photos")) {
            return DAMAGE_ANSWER;
        }
        if (prompt.contains("score how suspicious")) {
            return FRAUD_ANSWER;
        }
        if (prompt.contains("what a customer is worth")) {
            return CUSTOMER_ANSWER;
        }
        throw new IllegalStateException("Unexpected prompt");
    }

    private static UUID registerMarie() {
        Map<String, Object> body = Map.of(
                "policyNumber", "CAR-2024-0042",
                "incidentDate", "2026-11-20",
                "incidentType", "HAIL",
                "description", "Hail damaged the roof, the hood and the windscreen",
                "documentIds", List.of("DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"));
        return given().contentType(ContentType.JSON).body(body).when().post("/claims")
                .then().statusCode(201).extract().as(ClaimResponse.class).id();
    }

    private static ClaimResponse read(UUID id) {
        return given().when().get("/claims/{id}", id).then().statusCode(200).extract().as(ClaimResponse.class);
    }

    private static ClaimResponse awaitAdjuster(UUID id) {
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                assertThat(read(id).status()).isEqualTo(ClaimStatus.AWAITING_ADJUSTER));
        return read(id);
    }

    private static List<AdjusterClaimResponse> wholeQueue() {
        List<AdjusterClaimResponse> queue = new ArrayList<>();
        for (int page = 0; page < 100; page++) {
            List<AdjusterClaimResponse> items = given().queryParam("page", page).when().get("/adjuster/claims")
                    .then().statusCode(200).extract().jsonPath().getList(".", AdjusterClaimResponse.class);
            if (items.isEmpty()) {
                break;
            }
            queue.addAll(items);
        }
        return queue;
    }

    private static Map<String, Object> approval() {
        return Map.of("outcome", "APPROVED", "amount", "4800.00", "adjuster", "j.dupont",
                "rationale", "The repair estimate is fair.");
    }

    @Test
    void ac1MarieClaimReachesAwaitingAdjusterWithPayableAmountFraudLevelAndValueTier() {
        UUID id = registerMarie();

        ClaimResponse claim = awaitAdjuster(id);

        assertThat(claim.proposal().coverage().payableAmount()).isEqualByComparingTo("4800.00");
        assertThat(claim.proposal().fraud().level()).isEqualTo(FraudLevel.MEDIUM);
        assertThat(claim.proposal().customer().valueTier()).isEqualTo(ValueTier.HIGH);
    }

    @Test
    void ac2TheClaimIsListedForTheAdjusterWithItsRoutingReasons() {
        UUID id = registerMarie();
        awaitAdjuster(id);

        List<AdjusterClaimResponse> queue = wholeQueue();

        assertThat(queue).filteredOn(item -> item.id().equals(id)).singleElement().satisfies(item -> {
            assertThat(item.payableAmount()).isEqualByComparingTo("4800.00");
            assertThat(item.routingReasons()).contains("fraud level MEDIUM");
        });
    }

    @Test
    void ac3ApprovingStoresApprovedAndSendsOneClaimApprovedMessageForTheAmount() {
        UUID id = registerMarie();
        awaitAdjuster(id);

        given().contentType(ContentType.JSON).body(approval()).when().post("/claims/{id}/decision", id)
                .then().statusCode(200);

        assertApprovedOrPaid(read(id).status());
        await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(KafkaTopic.recordsWithKey("claim-approved", id.toString())).isNotEmpty());
        List<ConsumerRecord<String, String>> messages = KafkaTopic.recordsWithKey("claim-approved", id.toString());
        assertThat(messages).hasSize(1);
        ClaimApproved event = mapper.readValue(messages.getFirst().value(), ClaimApproved.class);
        assertThat(event.amount()).isEqualByComparingTo("4800.00");
    }

    @Test
    void ac4NoPromptContainsTheMedicalNotesOfTheLifePolicy() {
        UUID id = registerMarie();
        awaitAdjuster(id);
        given().contentType(ContentType.JSON).body(approval()).when().post("/claims/{id}/decision", id)
                .then().statusCode(200);

        assertThat(model.requests()).hasSizeGreaterThanOrEqualTo(4);
        assertThat(model.messages()).noneMatch(message -> message.contains("hypertension"));
        assertThat(model.messages()).noneMatch(message -> message.contains("medicalNotes"));
    }
}
