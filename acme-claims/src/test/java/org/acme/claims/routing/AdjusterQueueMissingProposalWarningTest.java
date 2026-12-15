package org.acme.claims.routing;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.IncidentType;
import org.acme.claims.ClaimEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The adjuster queue warns about each claim that awaits an adjuster but has no stored proposal.
 */
@QuarkusTest
class AdjusterQueueMissingProposalWarningTest {

    private static final String PROPOSAL = """
            {"estimate":{"garageName":"Garage Dupont","vehiclePlate":"AB-123-CD","lineItems":[],"total":1200.00,
            "currency":"EUR","consistent":true,"rationale":"Totals match"},
            "damage":{"damageType":"HAIL","severity":"MEDIUM","affectedParts":["roof"],
            "consistentWithDescription":true,"rationale":"Matches the description"},
            "coverage":{"covered":true,"payableAmount":1000.00,"deductible":200.00,"rationale":"Hail is covered"}}
            """;

    private final List<LogRecord> warnings = new CopyOnWriteArrayList<>();
    private final Logger rootLogger = Logger.getLogger("");
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void setUp() {
        clean();
        rootLogger.addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        rootLogger.removeHandler(handler);
        clean();
    }

    private static void clean() {
        QuarkusTransaction.requiringNew().run(() ->
                ClaimEntity.<ClaimEntity>listAll().forEach(ClaimEntity::delete));
    }

    private static UUID store(String proposalJson, Instant registeredAt) {
        return QuarkusTransaction.requiringNew().call(() -> {
            ClaimEntity claim = new ClaimEntity();
            claim.policyNumber = "POL-123";
            claim.registeredAt = registeredAt;
            claim.incidentDate = LocalDate.now().minusDays(2);
            claim.incidentType = IncidentType.HAIL;
            claim.description = "Hail dented the roof of my car";
            claim.status = ClaimStatus.AWAITING_ADJUSTER;
            claim.proposalJson = proposalJson;
            claim.routingReasons = List.of("amount above 2,000.00 EUR");
            claim.persist();
            return claim.id;
        });
    }

    private static List<AdjusterClaimResponse> queue(String page) {
        return List.of(given().queryParam("page", page).when().get("/adjuster/claims").then().statusCode(200)
                .extract().as(AdjusterClaimResponse[].class));
    }

    private List<String> warningTexts() {
        return warnings.stream().map(r -> new java.util.logging.SimpleFormatter().formatMessage(r)).toList();
    }

    private static String expected(UUID id) {
        return "Claim " + id + " awaits an adjuster but has no stored proposal: not in the queue";
    }

    @Test
    void ac1QueryReturnsTheIdsOfClaimsWithoutProposal() {
        Instant now = Instant.now();
        UUID second = store(null, now.minusSeconds(10));
        UUID first = store(null, now.minusSeconds(20));
        store(PROPOSAL, now);

        List<UUID> ids = QuarkusTransaction.requiringNew().call(ClaimEntity::awaitingAdjusterWithoutProposal);

        assertThat(ids).containsExactly(first, second);
    }

    @Test
    void ac1OneWarningPerClaimOnEveryListCallWhateverThePage() {
        UUID a = store(null, Instant.now().minusSeconds(20));
        UUID b = store(null, Instant.now().minusSeconds(10));

        queue("0");
        queue("5");

        assertThat(warningTexts()).filteredOn(t -> t.equals(expected(a))).hasSize(2);
        assertThat(warningTexts()).filteredOn(t -> t.equals(expected(b))).hasSize(2);
    }

    @Test
    void ac2ClaimWithoutProposalStaysOutOfTheQueue() {
        store(null, Instant.now().minusSeconds(10));
        UUID withProposal = store(PROPOSAL, Instant.now());

        assertThat(queue("0")).extracting(AdjusterClaimResponse::id).containsExactly(withProposal);
    }

    @Test
    void ac3NoWarningWhenAllClaimsHaveAProposal() {
        store(PROPOSAL, Instant.now());

        queue("0");

        assertThat(warningTexts()).noneMatch(t -> t.contains("has no stored proposal"));
    }
}
