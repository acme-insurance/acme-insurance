package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.util.Map;
import org.junit.jupiter.api.Test;

@QuarkusTest
class TraceUrlTest {

    private static final String URL = "http://localhost:3000/explore?traceId={traceId}";

    private static SmallRyeConfig config(Map<String, String> extra) {
        var base = new java.util.HashMap<>(Map.of(
                "acme.console.claims-url", "http://localhost:8080",
                "acme.console.pricing-url", "http://localhost:8085",
                "acme.console.crm-url", "http://localhost:8090",
                "acme.console.timeout", "PT5S",
                "acme.console.poll-interval", "PT2S",
                "acme.console.adjuster-poll-interval", "PT10S"));
        base.putAll(extra);
        return new SmallRyeConfigBuilder().withMapping(ConsoleConfig.class).withSources(
                new io.smallrye.config.PropertiesConfigSource(base, "test", 500)).build();
    }

    @Test
    void ac1_pageConfigHoldsTheUrlWithItsPlaceholder() {
        var config = config(Map.of("acme.console.trace-url", URL)).getConfigMapping(ConsoleConfig.class);

        assertThat(new PageConfigResource(config).get().traceUrl()).isEqualTo(URL);
    }

    @Test
    void ac2_pageConfigHoldsNoTraceUrlWhenTheSettingIsAbsent() {
        Map<String, Object> body = given().when().get("/page-config").then().statusCode(200).extract()
                .jsonPath().getMap("$");

        assertThat(body).doesNotContainKey("traceUrl");
    }

    @Test
    void ac3_aUrlWithoutThePlaceholderFailsAndNamesTheSetting() {
        assertThatThrownBy(() -> config(Map.of("acme.console.trace-url", "http://localhost:3000/explore")))
                .hasMessageContaining("acme.console.trace-url");
    }
}
