package org.acme.console;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

/**
 * With security off, the console is as open as before and names nobody.
 */
@QuarkusTest
@WithTestResource(AuthStubUpstreams.class)
class SecurityOffTest {

    @Test
    void ac4MeReturnsNoName() {
        var body = given().get("/me").then().statusCode(200).extract().jsonPath();

        assertThat(body.getString("name")).isEmpty();
        assertThat(body.getList("roles", String.class)).isEmpty();
    }

    @Test
    void ac5ForwardACallWithoutCredentialsAsItIs() {
        AuthStubUpstreams.RECEIVED.clear();

        given().get("/api/claims/claims").then().statusCode(200);

        assertThat(AuthStubUpstreams.RECEIVED).containsExactly("/claims none");
    }
}
