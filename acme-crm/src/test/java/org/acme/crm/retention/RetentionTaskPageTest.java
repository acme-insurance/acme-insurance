package org.acme.crm.retention;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class RetentionTaskPageTest {

    @Test
    void ac1_moreThanOnePageOfOpenTasksReturnsTheOldest100() {
        RetentionTaskPageTestSupport.replaceTasksWith(105);

        List<Map<String, Object>> tasks = list();

        assertThat(tasks).hasSize(100);
        assertThat(tasks.getFirst().get("customerId")).isEqualTo("C-page-0");
        assertThat(tasks.getLast().get("customerId")).isEqualTo("C-page-99");
    }

    @Test
    void ac2_fewerThanOnePageOfOpenTasksReturnsAll() {
        RetentionTaskPageTestSupport.replaceTasksWith(7);

        assertThat(list()).hasSize(7);
    }

    private static List<Map<String, Object>> list() {
        return given().when().get("/retention-tasks").then().statusCode(200).extract().jsonPath().getList("$");
    }
}
