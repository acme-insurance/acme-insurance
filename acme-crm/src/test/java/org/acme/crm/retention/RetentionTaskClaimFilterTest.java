package org.acme.crm.retention;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class RetentionTaskClaimFilterTest {

    @Test
    void ac1_filterReturnsOnlyTheOpenTasksOfTheClaim() {
        RetentionTaskPageTestSupport.replaceTasksWith(5);
        UUID claimId = UUID.randomUUID();
        addTask(claimId, Instant.parse("2021-01-01T00:00:00Z"), RetentionTaskStatus.OPEN);

        List<Map<String, Object>> tasks = list("?claimId=" + claimId);

        assertThat(tasks).hasSize(1);
        assertThat(tasks.getFirst().get("claimId")).isEqualTo(claimId.toString());
    }

    @Test
    void ac1_filterDoesNotReturnAClosedTaskOfTheClaim() {
        RetentionTaskPageTestSupport.replaceTasksWith(3);
        UUID claimId = UUID.randomUUID();
        addTask(claimId, Instant.parse("2021-01-01T00:00:00Z"), RetentionTaskStatus.CLOSED);

        assertThat(list("?claimId=" + claimId)).isEmpty();
    }

    @Test
    void ac1_filterDoesNotReturnTheTaskOfAClaimWithoutOne() {
        RetentionTaskPageTestSupport.replaceTasksWith(3);

        assertThat(list("?claimId=" + UUID.randomUUID())).isEmpty();
    }

    @Test
    void ac2_taskBeyondTheFirstPageIsReturnedWhenFiltered() {
        RetentionTaskPageTestSupport.replaceTasksWith(105);
        UUID claimId = UUID.randomUUID();
        addTask(claimId, Instant.parse("2030-01-01T00:00:00Z"), RetentionTaskStatus.OPEN);

        assertThat(list("")).extracting(task -> task.get("claimId")).doesNotContain(claimId.toString());
        List<Map<String, Object>> tasks = list("?claimId=" + claimId);

        assertThat(tasks).hasSize(1);
        assertThat(tasks.getFirst().get("claimId")).isEqualTo(claimId.toString());
    }

    @Test
    void ac1_withoutFilterTheNewestOpenTasksComeBackFirst() {
        RetentionTaskPageTestSupport.replaceTasksWith(7);

        List<Map<String, Object>> tasks = list("");

        assertThat(tasks).hasSize(7);
        assertThat(tasks.getFirst().get("customerId")).isEqualTo("C-page-6");
    }

    private static void addTask(UUID claimId, Instant createdAt, RetentionTaskStatus status) {
        QuarkusTransaction.requiringNew().run(() -> {
            RetentionTaskEntity task = new RetentionTaskEntity();
            task.customerId = "C-filter";
            task.claimId = claimId;
            task.reason = "filter test";
            task.createdAt = createdAt;
            task.status = status;
            task.persist();
        });
    }

    private static List<Map<String, Object>> list(String query) {
        return given().when().get("/retention-tasks" + query).then().statusCode(200).extract().jsonPath().getList("$");
    }
}
