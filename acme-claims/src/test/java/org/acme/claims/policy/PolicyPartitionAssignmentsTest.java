package org.acme.claims.policy;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC1: a topic counts as assigned only when the consumer holds every one of its partitions.
 */
class PolicyPartitionAssignmentsTest {

    private final PolicyPartitionAssignments assignments = new PolicyPartitionAssignments(Set.of("a", "b"));

    @Test
    void nothingIsAssignedBeforeTheFirstAssignment() {
        assertThat(assignments.isAssigned("a")).isFalse();
        assertThat(assignments.isAssigned("b")).isFalse();
    }

    @Test
    void aTopicIsNotAssignedWhileOneOfItsPartitionsIsMissing() {
        assignments.assigned("a", List.of(0), 2);

        assertThat(assignments.isAssigned("a")).isFalse();
    }

    @Test
    void aTopicIsAssignedOnceItHoldsAllItsPartitions() {
        assignments.assigned("a", List.of(0), 2);
        assignments.assigned("a", List.of(0, 1), 2);

        assertThat(assignments.isAssigned("a")).isTrue();
        assertThat(assignments.isAssigned("b")).isFalse();
    }

    @Test
    void aRevokedPartitionMakesTheTopicNotAssigned() {
        assignments.assigned("a", List.of(0, 1), 2);
        assignments.revoked("a", List.of(1));

        assertThat(assignments.isAssigned("a")).isFalse();
    }

    @Test
    void aTopicWithoutPartitionsHeldIsNotAssigned() {
        assignments.assigned("a", List.of(), 1);

        assertThat(assignments.isAssigned("a")).isFalse();
    }
}
