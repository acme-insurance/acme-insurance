package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(StubUpstreams.class)
class ClaimProgressTest {

    private static final Pattern SCRIPT_SRC = Pattern.compile("<script[^>]*src=\"([^\"]+)\"");

    @Test
    void returnsTheFiveStepsAndTheirRationalesUnchanged() {
        String body = given().when().get("/api/claims/claims/" + StubUpstreams.MARIE_CLAIM_ID)
                .then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(StubUpstreams.MARIE_CLAIM_JSON);
        assertThat(body).contains("\"status\":\"AWAITING_ADJUSTER\"", "The line items add up to the total.",
                "The photos show front damage, as described.", "Comprehensive cover applies; the deductible is 600.",
                "One weak signal, so an adjuster looks at it.", "Long-standing customer with three contracts.");
    }

    @Test
    void servesThePollIntervalInMilliseconds() {
        int pollIntervalMs = given().when().get("/page-config").then().statusCode(200).extract().path("pollIntervalMs");

        assertThat(pollIntervalMs).isEqualTo(2000);
    }

    @Test
    void answers404WhenClaimsDoesNotKnowTheClaim() {
        given().when().get("/api/claims/claims/" + StubUpstreams.UNKNOWN_CLAIM_ID).then().statusCode(404);
    }

    @Test
    void theBundleDefinesTheTimelineAndTheProposalCard() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("acme-claim-timeline", "acme-proposal-card");
    }

    @Test
    void ac1_theBundleDefinesAcmeClaimView() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-claim-view\"");
    }

    @Test
    void ac1_theProposalComesBackUnchanged() {
        var mapper = new tools.jackson.databind.ObjectMapper();
        String body = given().when().get("/api/claims/claims/" + StubUpstreams.MARIE_CLAIM_ID)
                .then().statusCode(200).extract().asString();

        assertThat(mapper.readTree(body).get("proposal"))
                .isEqualTo(mapper.readTree(StubUpstreams.MARIE_CLAIM_JSON).get("proposal"));
    }

    @Test
    void ac2_theBundleDefinesTheSharedProposalCards() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-proposal-cards\"");
    }
}
