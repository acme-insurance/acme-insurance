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
    void ac1_moreThanOnePageOfOpenTasksReturnsTheNewest100NewestFirst() {
        RetentionTaskPageTestSupport.replaceTasksWith(105);

        List<Map<String, Object>> tasks = list();

        assertThat(tasks).hasSize(100);
        assertThat(tasks.getFirst().get("customerId")).isEqualTo("C-page-104");
        assertThat(tasks.getLast().get("customerId")).isEqualTo("C-page-5");
    }

    @Test
    void ac2_tasksCreatedAtTheSameInstantKeepTheSameOrder() {
        RetentionTaskPageTestSupport.replaceTasksWithSameInstant(5);

        List<Object> first = list().stream().map(task -> task.get("customerId")).toList();
        List<Object> second = list().stream().map(task -> task.get("customerId")).toList();

        assertThat(first).containsExactly("C-page-4", "C-page-3", "C-page-2", "C-page-1", "C-page-0");
        assertThat(second).isEqualTo(first);
    }

    @Test
    void ac1_fewerThanOnePageOfOpenTasksReturnsAll() {
        RetentionTaskPageTestSupport.replaceTasksWith(7);

        assertThat(list()).hasSize(7);
    }

    private static List<Map<String, Object>> list() {
        return given().when().get("/retention-tasks").then().statusCode(200).extract().jsonPath().getList("$");
    }
}
