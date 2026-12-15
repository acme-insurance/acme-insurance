package org.acme.crm.retention;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@TestProfile(RetentionTaskPageSizeTest.SmallPage.class)
class RetentionTaskPageSizeTest {

    public static class SmallPage implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.crm.retention-tasks.page-size", "3");
        }
    }

    @Test
    void ac3_pageSizePropertyChangesTheSizeOfTheResponse() {
        RetentionTaskPageTestSupport.replaceTasksWith(10);

        List<Map<String, Object>> tasks = given().when().get("/retention-tasks").then().statusCode(200).extract()
                .jsonPath().getList("$");

        assertThat(tasks).extracting(task -> task.get("customerId"))
                .containsExactly("C-page-0", "C-page-1", "C-page-2");
    }
}
