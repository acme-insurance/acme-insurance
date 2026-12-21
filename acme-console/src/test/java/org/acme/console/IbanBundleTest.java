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
class IbanBundleTest {

    private static final Pattern SCRIPT_SRC = Pattern.compile("<script[^>]*src=\"([^\"]+)\"");

    @Test
    void theBundleDefinesTheIbanForm() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-iban-form\"");
    }

    @Test
    void ac1_theFormGivesAPlainSentenceForInvalidIban() {
        String bundle = bundle();

        assertThat(bundle).contains("The IBAN on file was not accepted by the bank.");
    }

    @Test
    void ac2_theFormGivesAGenericSentenceForAnUnknownReason() {
        String bundle = bundle();

        assertThat(bundle).contains("The bank rejected the payment.");
    }

    private String bundle() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();
        return given().when().get(script.group(1)).then().statusCode(200).extract().asString();
    }
}
