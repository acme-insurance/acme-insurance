package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * With security on, the console asks for credentials, forwards them and tells who is signed in.
 */
@QuarkusTest
@TestProfile(ConsoleSecurityOnProfile.class)
@WithTestResource(AuthStubUpstreams.class)
class SignInTest {

    @BeforeEach
    void clear() {
        AuthStubUpstreams.RECEIVED.clear();
    }

    @Test
    void ac1AskForCredentialsAndCallNoApplication() {
        for (String path : new String[] { "/", "/api/claims/claims" }) {
            var answer = given().get(path).then().statusCode(401).extract();
            assertThat(answer.header("WWW-Authenticate")).startsWithIgnoringCase("Basic");
        }

        assertThat(AuthStubUpstreams.RECEIVED).isEmpty();
    }

    @Test
    void ac2ForwardTheAuthorizationHeader() {
        String header = "Basic " + java.util.Base64.getEncoder().encodeToString("dupont:demo".getBytes());

        given().auth().preemptive().basic("dupont", "demo").get("/api/claims/claims").then().statusCode(200);

        assertThat(AuthStubUpstreams.RECEIVED).containsExactly("/claims " + header);
    }

    @Test
    void ac3ReturnA403OfTheApplicationUnchanged() {
        String body = given().auth().preemptive().basic("marie", "demo").get("/api/claims/forbidden")
                .then().statusCode(403).extract().asString();

        assertThat(body).isEqualTo(AuthStubUpstreams.FORBIDDEN_BODY);
    }

    @Test
    void ac4MeReturnsTheNameAndTheRoles() {
        var body = given().auth().preemptive().basic("dupont", "demo").get("/me")
                .then().statusCode(200).extract().jsonPath();

        assertThat(body.getString("name")).isEqualTo("dupont");
        assertThat(body.getList("roles", String.class)).containsExactly("adjuster");
    }
}
