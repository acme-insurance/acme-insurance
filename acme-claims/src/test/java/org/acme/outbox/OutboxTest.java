package org.acme.outbox;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class OutboxTest {

    @Inject
    Outbox outbox;

    private static String uniqueType() {
        return "test.event." + UUID.randomUUID();
    }

    private List<OutboxEvent> eventsOf(String type) {
        return outbox.list().stream().filter(event -> event.type().equals(type)).toList();
    }

    @Test
    void addStoresOneRowWithTypePayloadAndCreationTime() {
        String type = uniqueType();
        String payload = "{\"claimId\":\"c-1\",\"note\":\"  spaces and \\\"quotes\\\"  \"}";
        Instant before = Instant.now();

        outbox.add(type, payload);

        Instant after = Instant.now();
        List<OutboxEvent> events = eventsOf(type);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().payload()).isEqualTo(payload);
        assertThat(events.getFirst().createdAt()).isBetween(before.minusSeconds(1), after.plusSeconds(1));
    }

    @Test
    void listReturnsRowsInInsertionOrder() {
        String type = uniqueType();
        outbox.add(type, "{\"n\":1}");
        outbox.add(type, "{\"n\":2}");
        outbox.add(type, "{\"n\":3}");

        assertThat(eventsOf(type)).extracting(OutboxEvent::payload)
                .containsExactly("{\"n\":1}", "{\"n\":2}", "{\"n\":3}");
    }

    @Test
    void listIsEmptyForATypeWithNoRows() {
        assertThat(eventsOf(uniqueType())).isEmpty();
    }

    @Test
    void addInARolledBackTransactionStoresNothing() {
        String type = uniqueType();

        QuarkusTransaction.begin();
        outbox.add(type, "{\"n\":1}");
        QuarkusTransaction.rollback();

        assertThat(eventsOf(type)).isEmpty();
    }

    @Test
    void addInACommittedTransactionStoresTheRow() {
        String type = uniqueType();

        QuarkusTransaction.requiringNew().run(() -> outbox.add(type, "{\"n\":1}"));

        assertThat(eventsOf(type)).hasSize(1);
    }

    @Test
    void addStoresOneRowForATypeOf200Characters() {
        String type = "t".repeat(200 - 36) + UUID.randomUUID();

        outbox.add(type, "{\"n\":1}");

        assertThat(type).hasSize(200);
        assertThat(eventsOf(type)).hasSize(1);
    }

    @Test
    void addRejectsATypeOf201CharactersAndNamesTheLimit() {
        String type = "t".repeat(201 - 36) + UUID.randomUUID();

        assertThat(type).hasSize(201);
        assertThatThrownBy(() -> outbox.add(type, "{\"n\":1}"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("200");
        assertThat(eventsOf(type)).isEmpty();
    }

    @Test
    void addRejectsATypeOf201CharactersInATransactionAndStoresNoRow() {
        String type = "t".repeat(201 - 36) + UUID.randomUUID();

        QuarkusTransaction.begin();
        try {
            assertThatThrownBy(() -> outbox.add(type, "{\"n\":1}"))
                    .isInstanceOf(IllegalArgumentException.class);
        } finally {
            QuarkusTransaction.rollback();
        }

        assertThat(eventsOf(type)).isEmpty();
    }

    @Test
    void listedEventCarriesTheIdOfItsRow() {
        String type = uniqueType();
        outbox.add(type, "{\"n\":1}");
        outbox.add(type, "{\"n\":2}");

        List<OutboxEvent> events = eventsOf(type);

        assertThat(events).extracting(OutboxEvent::id).doesNotHaveDuplicates().allMatch(id -> id > 0);
        assertThat(events.getFirst().id()).isLessThan(events.getLast().id());
        QuarkusTransaction.requiringNew().run(() ->
                assertThat(OutboxEntity.<OutboxEntity>findById(events.getFirst().id()).payload).isEqualTo("{\"n\":1}"));
    }

    @Test
    void boundedListReturnsTheOldestEventsInInsertionOrder() {
        QuarkusTransaction.requiringNew().run(() -> OutboxEntity.deleteAll());
        String type = uniqueType();
        for (int n = 1; n <= 5; n++) {
            outbox.add(type, "{\"n\":" + n + "}");
        }

        assertThat(outbox.list(3)).extracting(OutboxEvent::payload)
                .containsExactly("{\"n\":1}", "{\"n\":2}", "{\"n\":3}");
    }

    @Test
    void boundedListReturnsEverythingWhenThereAreFewerEventsThanTheLimit() {
        QuarkusTransaction.requiringNew().run(() -> OutboxEntity.deleteAll());
        String type = uniqueType();
        outbox.add(type, "{\"n\":1}");
        outbox.add(type, "{\"n\":2}");

        assertThat(outbox.list(10)).extracting(OutboxEvent::payload)
                .containsExactly("{\"n\":1}", "{\"n\":2}");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void boundedListRejectsALimitBelowOne(int limit) {
        assertThatThrownBy(() -> outbox.list(limit)).isInstanceOf(IllegalArgumentException.class);
    }
}
