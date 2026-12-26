package org.acme.api.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/**
 * Deletes a captured coverage and reads the coverage topic again. It reuses the containers of
 * {@link PolicyTopicEnvironment}.
 */
@QuarkusTest
class PolicyDeleteTopicTest {

    @Inject
    ObjectMapper mapper;

    @BeforeAll
    static void start() {
        PolicyTopicEnvironment.ensureStarted();
    }

    /**
     * AC1 and AC3 of the delete marker.
     */
    @Test
    void aDeletedCoverageCarriesItsKeyItsPositionAndTheDeleteMarker() {
        String key = PolicyTopicEnvironment.HAIL_KEY;
        CoverageRecord inserted = mapper.readValue(PolicyTopicEnvironment.coverageRecords.stream()
                .filter(r -> key.equals(r.key())).findFirst().orElseThrow().value(), CoverageRecord.class);
        PolicyTopicEnvironment.deleteCoverage();

        // Six seed rows, the insert and the delete.
        List<ConsumerRecord<String, String>> all = PolicyTopicEnvironment.readTopic(CoverageRecord.TOPIC, 8);

        assertThat(all).extracting(ConsumerRecord::value).doesNotContainNull();
        List<ConsumerRecord<String, String>> forKey = all.stream().filter(r -> key.equals(r.key())).toList();
        assertThat(forKey).hasSize(2);
        CoverageRecord deleted = mapper.readValue(forKey.get(1).value(), CoverageRecord.class);
        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.policyNumber()).isEqualTo(PolicyTopicEnvironment.SEED_POLICY);
        assertThat(deleted.name()).isEqualTo(PolicyTopicEnvironment.HAIL);
        assertThat(deleted.sourceLsn()).isGreaterThan(inserted.sourceLsn());
    }
}
