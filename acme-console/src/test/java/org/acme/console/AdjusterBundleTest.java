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
class AdjusterBundleTest {

    private static final Pattern SCRIPT_SRC = Pattern.compile("<script[^>]*src=\"([^\"]+)\"");

    @Test
    void theBundleDefinesTheInboxAndTheDecisionForm() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-adjuster-inbox\"")
                .contains("customElements.define(\"acme-decision-form\"");
    }
}
