package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(ClaimListStubUpstreams.class)
class ClaimListTest {

    private static final Pattern SCRIPT_SRC = Pattern.compile("<script[^>]*src=\"([^\"]+)\"");

    @Test
    void ac1_returnsTheClaimListUnchangedAndForwardsThePage() {
        String body = given().when().get("/api/claims/claims?page=0").then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(ClaimListStubUpstreams.LIST);
        assertThat(ClaimListStubUpstreams.RECEIVED).contains("/claims?page=0");
    }

    @Test
    void ac2_theBundleDefinesAcmeClaimList() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-claim-list\"");
    }

    @Test
    void ac3_servesBothPollIntervalsInMilliseconds() {
        var response = given().when().get("/page-config").then().statusCode(200).extract();

        assertThat(response.<Integer>path("pollIntervalMs")).isEqualTo(2000);
        assertThat(response.<Integer>path("adjusterPollIntervalMs")).isEqualTo(10000);
    }
}
