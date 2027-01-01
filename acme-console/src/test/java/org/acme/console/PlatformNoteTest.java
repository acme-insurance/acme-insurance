package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

@QuarkusTest
@WithTestResource(StubUpstreams.class)
class PlatformNoteTest {

    private static final Path APP = Path.of("src/main/resources/web/app");
    private static final Pattern SCRIPT_SRC = Pattern.compile("<script[^>]*src=\"([^\"]+)\"");
    private static final List<String> RAW_HTML_APIS = List.of("unsafeHTML", "innerHTML", "insertAdjacentHTML");

    @Test
    void returnsTheAuditEntriesOfFourActorsUnchanged() {
        String body = given().when().get("/api/claims/claims/" + StubUpstreams.MARIE_CLAIM_ID + "/audit")
                .then().statusCode(200).extract().asString();

        assertThat(body).isEqualTo(StubUpstreams.MARIE_AUDIT_JSON);
        assertThat(body).contains("ClaimRouter", "CoverageChecker", "FraudScorer", "DamageAssessor");
    }

    @Test
    void noConsoleSourceRendersRawHtml() throws IOException {
        List<Path> scripts;
        try (Stream<Path> files = Files.walk(APP)) {
            scripts = files.filter(f -> f.toString().endsWith(".js")).toList();
        }
        assertThat(scripts).as("component files under web/app").isNotEmpty();

        for (Path script : scripts) {
            String source = Files.readString(script);
            for (String api : RAW_HTML_APIS) {
                assertThat(source).as("%s in %s", api, script).doesNotContain(api);
            }
        }
    }

    @Test
    void theBundleDefinesAcmePlatformNote() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();

        String bundle = given().when().get(script.group(1)).then().statusCode(200).extract().asString();

        assertThat(bundle).contains("customElements.define(\"acme-platform-note\"");
    }

    @Test
    void thePlatformPanelSaysTheOutboxAndTheTimeoutsAreAlwaysOn() {
        String bundle = bundle();

        assertThat(bundle).doesNotContain("Not served yet");
        assertThat(bundle).contains("Always on", "Outbox: events to other applications", "Timeouts: every call");
    }

    @Test
    void theHeaderLinksToTheAdjusterQueue() {
        assertThat(bundle()).containsPattern("href=\"#/adjuster\"[^>]*>[\\s\\S]{0,80}Adjuster queue");
    }

    private String bundle() {
        String html = given().when().get("/").then().statusCode(200).extract().asString();
        Matcher script = SCRIPT_SRC.matcher(html);
        assertThat(script.find()).as("a script tag in the page").isTrue();
        return given().when().get(script.group(1)).then().statusCode(200).extract().asString();
    }
}
