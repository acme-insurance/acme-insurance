package org.acme.claims.security;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimCleanup;
import org.acme.claims.ClaimEntity;
import org.acme.claims.ClaimListConfig;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The roles of ADR 0019 on the Claims endpoints, with security on.
 */
@QuarkusTest
@TestProfile(ClaimsSecurityProfile.class)
class ClaimsSecurityTest {

    @Inject
    ClaimListConfig listConfig;

    private static final String MARIE_POLICY = "CAR-2024-0042";

    private static final List<String> USERS = List.of("marie", "dupont", "operator", "regulator");

    private record Endpoint(String method, String path, List<String> allowed) {
    }

    private static final UUID ANY = UUID.randomUUID();

    static Stream<Endpoint> endpoints() {
        return Stream.of(
                new Endpoint("POST", "/claims", List.of("marie")),
                new Endpoint("POST", "/claims/" + ANY + "/payment/iban", List.of("marie")),
                new Endpoint("GET", "/claims", List.of("marie", "dupont", "regulator")),
                new Endpoint("GET", "/claims/" + ANY, List.of("marie", "dupont", "regulator")),
                new Endpoint("GET", "/claims/" + ANY + "/payments", List.of("marie", "dupont", "regulator")),
                new Endpoint("GET", "/claims/" + ANY + "/audit", List.of("dupont", "regulator")),
                new Endpoint("GET", "/claims/decided?garage=Garage", List.of("regulator")),
                new Endpoint("GET", "/adjuster/claims", List.of("dupont")),
                new Endpoint("POST", "/claims/" + ANY + "/decision", List.of("dupont")),
                new Endpoint("GET", "/policies/freshness", List.of("operator")));
    }

    @BeforeEach
    @AfterEach
    void clean() {
        ClaimCleanup.deleteAll();
    }

    private static RequestSpecification as(String user) {
        return given().auth().preemptive().basic(user, "demo");
    }

    private static Map<String, Object> registration(String policyNumber) {
        return Map.of("policyNumber", policyNumber,
                "incidentDate", LocalDate.now().minusDays(2).toString(),
                "incidentType", "HAIL",
                "description", "Hail dented the roof of my car",
                "documentIds", List.of("doc-1"));
    }

    private static UUID store(String policyNumber, ClaimStatus status) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = policyNumber;
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.now().minusDays(2);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = status;
            claim.persist();
            return claim.id;
        });
    }

    private static ClaimStatus statusOf(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.<ClaimEntity>findById(id).status);
    }

    private static Map<String, Object> bodyOf(Endpoint endpoint) {
        if (!endpoint.method().equals("POST")) {
            return Map.of();
        }
        return switch (endpoint.path()) {
            case "/claims" -> registration(MARIE_POLICY);
            case String p when p.endsWith("/iban") -> Map.of("iban", "FR7630006000011234567890189");
            default -> Map.of("outcome", "REJECTED", "adjuster", "dupont", "rationale", "No cover");
        };
    }

    private static io.restassured.response.Response call(RequestSpecification spec, Endpoint endpoint) {
        if (endpoint.method().equals("POST")) {
            return spec.contentType(ContentType.JSON).body(bodyOf(endpoint)).post(endpoint.path());
        }
        return spec.get(endpoint.path());
    }

    @Test
    void ac1MarieFilesAClaimOnHerPolicyAndReadsIt() {
        UUID id = as("marie").contentType(ContentType.JSON).body(registration(MARIE_POLICY))
                .post("/claims").then().statusCode(201).extract().as(ClaimResponse.class).id();

        as("marie").get("/claims/{id}", id).then().statusCode(200);
    }

    @Test
    void ac1MarieCannotFileAClaimOnThePolicyOfAnotherCustomerAndNothingIsStored() {
        as("paul").contentType(ContentType.JSON).body(registration(MARIE_POLICY))
                .post("/claims").then().statusCode(403);

        assertThat(QuarkusTransaction.requiringNew().call(() -> ClaimEntity.count())).isZero();
    }

    @Test
    void ac2MarieDoesNotSeeTheClaimOfAnotherCustomer() {
        UUID other = UUID.randomUUID();
        UUID mine = store(MARIE_POLICY, ClaimStatus.REGISTERED);
        UUID theirs = store("POL-OTHER", ClaimStatus.PAYMENT_REJECTED);

        as("marie").get("/claims/{id}", theirs).then().statusCode(404);
        as("marie").get("/claims/{id}/payments", theirs).then().statusCode(404);
        as("marie").contentType(ContentType.JSON).body(Map.of("iban", "FR7630006000011234567890189"))
                .post("/claims/{id}/payment/iban", theirs).then().statusCode(404);
        assertThat(statusOf(theirs)).isEqualTo(ClaimStatus.PAYMENT_REJECTED);

        List<UUID> listed = List.of(as("marie").get("/claims").then().statusCode(200)
                .extract().as(ClaimResponse[].class)).stream().map(ClaimResponse::id).toList();
        assertThat(listed).containsExactly(mine);
        assertThat(other).isNotIn(listed);
    }

    @Test
    void ac2AnAdjusterAndARegulatorSeeEveryClaim() {
        UUID mine = store(MARIE_POLICY, ClaimStatus.REGISTERED);
        UUID theirs = store("POL-OTHER", ClaimStatus.REGISTERED);

        for (String user : List.of("dupont", "regulator")) {
            List<UUID> listed = List.of(as(user).get("/claims").then().statusCode(200)
                    .extract().as(ClaimResponse[].class)).stream().map(ClaimResponse::id).toList();
            assertThat(listed).containsExactlyInAnyOrder(mine, theirs);
            as(user).get("/claims/{id}", theirs).then().statusCode(200);
        }
    }

    @Test
    void ac3MarieCannotReadTheQueueOrDecideAndTheClaimIsUnchanged() {
        UUID id = store(MARIE_POLICY, ClaimStatus.AWAITING_ADJUSTER);

        as("marie").get("/adjuster/claims").then().statusCode(403);
        as("marie").contentType(ContentType.JSON)
                .body(Map.of("outcome", "REJECTED", "adjuster", "marie", "rationale", "No"))
                .post("/claims/{id}/decision", id).then().statusCode(403);

        assertThat(statusOf(id)).isEqualTo(ClaimStatus.AWAITING_ADJUSTER);
    }

    private static List<UUID> idsOf(RequestSpecification spec, String query) {
        return List.of(spec.get("/claims" + query).then().statusCode(200).extract().as(ClaimResponse[].class))
                .stream().map(ClaimResponse::id).toList();
    }

    @Test
    void ac1MarieFiltersHerClaimsByStatus() {
        UUID registered = store(MARIE_POLICY, ClaimStatus.REGISTERED);
        store(MARIE_POLICY, ClaimStatus.PAYMENT_REJECTED);
        store("POL-OTHER", ClaimStatus.REGISTERED);

        assertThat(idsOf(as("marie"), "?status=REGISTERED")).containsExactly(registered);
    }

    @Test
    void ac2ACustomerWithoutPolicyGetsAnEmptyList() {
        store(MARIE_POLICY, ClaimStatus.REGISTERED);

        assertThat(idsOf(as("paul"), "")).isEmpty();
    }

    @Test
    void ac3MarieSecondPageHoldsOnlyHerClaims() {
        int extra = 3;
        List<UUID> mine = Stream.generate(() -> store(MARIE_POLICY, ClaimStatus.REGISTERED))
                .limit(listConfig.listPageSize() + extra).toList();
        UUID theirs = store("POL-OTHER", ClaimStatus.REGISTERED);

        List<UUID> first = idsOf(as("marie"), "?page=0");
        List<UUID> second = idsOf(as("marie"), "?page=1");

        assertThat(first).hasSize(listConfig.listPageSize());
        assertThat(second).hasSize(extra).doesNotContain(theirs).doesNotContainAnyElementsOf(first);
        assertThat(mine).containsAll(second);
        assertThat(first).doesNotContain(theirs);
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void ac4WithoutCredentialsEveryEndpointAnswers401(Endpoint endpoint) {
        call(given(), endpoint).then().statusCode(401);
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    void ac4ARoleOutsideTheRowGets403(Endpoint endpoint) {
        for (String user : USERS) {
            if (!endpoint.allowed().contains(user)) {
                assertThat(call(as(user), endpoint).statusCode())
                        .as("%s %s as %s", endpoint.method(), endpoint.path(), user).isEqualTo(403);
            }
        }
    }
}
