package org.acme.api.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Typed;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

/**
 * Deletes a captured coverage and reads the coverage topic again. It reuses the containers of
 * {@link PolicyTopicTest}.
 */
@QuarkusTest
@Typed(PolicyDeleteTopicTest.class)
class PolicyDeleteTopicTest extends PolicyTopicTest {

    private static final String KEY = "{\"policy_number\":\"CAR-2024-0042\",\"name\":\"HAIL\"}";

    private static void deleteCoverage() {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/acme_policy"),
                postgres.getUsername(), postgres.getPassword());
                PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM coverages WHERE policy_number = ? AND name = ?")) {
            statement.setString(1, SEED_POLICY);
            statement.setString(2, "HAIL");
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * AC1 and AC3 of the delete marker.
     */
    @Test
    void aDeletedCoverageCarriesItsKeyItsPositionAndTheDeleteMarker() {
        CoverageRecord inserted = mapper.readValue(coverageRecords.stream().filter(r -> KEY.equals(r.key()))
                .findFirst().orElseThrow().value(), CoverageRecord.class);
        deleteCoverage();

        // Six seed rows, the insert and the delete.
        List<ConsumerRecord<String, String>> all = readTopic(CoverageRecord.TOPIC, 8);

        assertThat(all).extracting(ConsumerRecord::value).doesNotContainNull();
        List<ConsumerRecord<String, String>> forKey = all.stream().filter(r -> KEY.equals(r.key())).toList();
        assertThat(forKey).hasSize(2);
        CoverageRecord deleted = mapper.readValue(forKey.get(1).value(), CoverageRecord.class);
        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.policyNumber()).isEqualTo(SEED_POLICY);
        assertThat(deleted.name()).isEqualTo("HAIL");
        assertThat(deleted.sourceLsn()).isGreaterThan(inserted.sourceLsn());
    }
}
