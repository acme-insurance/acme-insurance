package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.persistence.Entity;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.DecidedClaimsSummaryResponse;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.PaymentResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.jboss.resteasy.reactive.RestResponse;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ClaimResourceTest {

    private static Map<String, Object> validRequest() {
        return new java.util.HashMap<>(Map.of(
                "policyNumber", "POL-123",
                "incidentDate", LocalDate.now().minusDays(2).toString(),
                "incidentType", "HAIL",
                "description", "Hail dented the roof of my car",
                "documentIds", List.of("doc-1", "doc-2")));
    }

    private Response post(Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post("/claims");
    }

    private long storedClaims() {
        return QuarkusTransaction.requiringNew().call(() -> ClaimEntity.count());
    }

    @Test
    void registeringAValidClaimReturns201WithLocationAndRegisteredStatus() {
        Response response = post(validRequest());

        assertThat(response.statusCode()).isEqualTo(201);
        ClaimResponse claim = response.as(ClaimResponse.class);
        assertThat(claim.id()).isNotNull();
        assertThat(response.header("Location")).endsWith("/claims/" + claim.id());
        assertThat(claim.status()).isEqualTo(ClaimStatus.REGISTERED);
    }

    @Test
    void aRegisteredClaimCanBeReadBackFromTheDatabase() {
        ClaimResponse created = post(validRequest()).as(ClaimResponse.class);

        ClaimResponse read = given().when().get("/claims/{id}", created.id())
                .then().statusCode(200).extract().as(ClaimResponse.class);

        assertThat(read).usingRecursiveComparison().ignoringFields("status", "failure").isEqualTo(created);
        assertThat(read.policyNumber()).isEqualTo("POL-123");
        assertThat(read.incidentType()).isEqualTo(IncidentType.HAIL);
        assertThat(read.description()).isEqualTo("Hail dented the roof of my car");
        assertThat(read.documentIds()).containsExactly("doc-1", "doc-2");
        assertThat(read.status()).isNotNull();
    }

    /**
     * Proposals stored before the fraud and customer steps existed have only estimate, damage and coverage.
     */
    @Test
    void aProposalStoredWithoutFraudAndCustomerReadsBackWithNullForBoth() {
        String oldProposal = """
                {"estimate":{"garageName":"Garage Dupont","vehiclePlate":"AB-123-CD","lineItems":[],"total":1200.00,
                "currency":"EUR","consistent":true,"rationale":"Totals match"},
                "damage":{"damageType":"HAIL","severity":"MEDIUM","affectedParts":["roof"],
                "consistentWithDescription":true,"rationale":"Matches the description"},
                "coverage":{"covered":true,"payableAmount":1000.00,"deductible":200.00,"rationale":"Hail is covered"}}
                """;
        UUID id = QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = Instant.now();
            claim.incidentDate = LocalDate.now().minusDays(2);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = oldProposal;
            claim.persist();
            return claim.id;
        });

        Response response = given().when().get("/claims/{id}", id);

        assertThat(response.statusCode()).isEqualTo(200);
        ClaimResponse read = response.as(ClaimResponse.class);
        assertThat(read.proposal().estimate().garageName()).isEqualTo("Garage Dupont");
        assertThat(read.proposal().estimate().textSteersModel()).isFalse();
        assertThat(read.proposal().damage().damageType()).isEqualTo("HAIL");
        assertThat(read.proposal().coverage().covered()).isTrue();
        assertThat(read.proposal().fraud()).isNull();
        assertThat(read.proposal().customer()).isNull();
    }

    @Test
    void readingAnUnknownClaimReturns404() {
        given().when().get("/claims/{id}", UUID.randomUUID()).then().statusCode(404);
    }

    @Test
    void aMissingPolicyNumberIsRejectedAndNothingIsStored() {
        Map<String, Object> body = validRequest();
        body.remove("policyNumber");
        assertRejected(body);
    }

    @Test
    void aFutureIncidentDateIsRejectedAndNothingIsStored() {
        Map<String, Object> body = validRequest();
        body.put("incidentDate", LocalDate.now().plusDays(1).toString());
        assertRejected(body);
    }

    @Test
    void aDescriptionOver2000CharactersIsRejectedAndNothingIsStored() {
        Map<String, Object> body = validRequest();
        body.put("description", "x".repeat(2001));
        assertRejected(body);
    }

    @Test
    void zeroDocumentIdsAreRejectedAndNothingIsStored() {
        Map<String, Object> body = validRequest();
        body.put("documentIds", List.of());
        assertRejected(body);
    }

    @Test
    void moreThanTenDocumentIdsAreRejectedAndNothingIsStored() {
        Map<String, Object> body = validRequest();
        body.put("documentIds", java.util.stream.IntStream.rangeClosed(1, 11).mapToObj(i -> "doc-" + i).toList());
        assertRejected(body);
    }

    @Test
    void aDescriptionOf2000CharactersAndTenDocumentIdsIsAccepted() {
        Map<String, Object> body = validRequest();
        body.put("description", "x".repeat(2000));
        body.put("documentIds", java.util.stream.IntStream.rangeClosed(1, 10).mapToObj(i -> "doc-" + i).toList());
        post(body).then().statusCode(201);
    }

    private void assertRejected(Map<String, Object> body) {
        long before = storedClaims();
        post(body).then().statusCode(400);
        assertThat(storedClaims()).isEqualTo(before);
    }

    @Test
    void requestAndResponseTypesAreRecordsAndTheEndpointNeverReturnsTheEntity() throws Exception {
        assertThat(ClaimRegistrationRequest.class.isRecord()).isTrue();
        assertThat(ClaimResponse.class.isRecord()).isTrue();
        assertThat(ClaimRegistrationRequest.class.getModule().getName())
                .isEqualTo(ClaimResponse.class.getModule().getName());
        assertThat(ClaimResponse.class.getPackageName()).startsWith("org.acme.api");

        for (Method method : ClaimResource.class.getDeclaredMethods()) {
            Class<?> returned = method.getReturnType();
            if (RestResponse.class.isAssignableFrom(returned)) {
                returned = (Class<?>) ((ParameterizedType) method.getGenericReturnType()).getActualTypeArguments()[0];
            }
            if (List.class.isAssignableFrom(returned)) {
                returned = (Class<?>) ((ParameterizedType) method.getGenericReturnType()).getActualTypeArguments()[0];
                assertThat(returned).as(method.getName()).isIn(AuditEntryResponse.class, PaymentResponse.class, ClaimResponse.class);
            }
            assertThat(returned.isAnnotationPresent(Entity.class)).as(method.getName()).isFalse();
            if (!returned.equals(AuditEntryResponse.class) && !returned.equals(PaymentResponse.class)
                    && !returned.equals(DecidedClaimsSummaryResponse.class)) {
                assertThat(returned).isEqualTo(ClaimResponse.class);
            }
        }
    }
}
