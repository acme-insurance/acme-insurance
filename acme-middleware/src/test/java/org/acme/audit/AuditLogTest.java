package org.acme.audit;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class AuditLogTest {

    @Inject
    AuditLog auditLog;

    private static String uniqueSubject() {
        return "subject-" + UUID.randomUUID();
    }

    @Test
    void entriesOfASubjectComeBackInRecordingOrderWithAllTheirFields() {
        String a = uniqueSubject();
        String b = uniqueSubject();
        Instant before = Instant.now();

        auditLog.record(a, "FraudAgent", "fraud", "{\"score\":1}");
        auditLog.record(b, "FraudAgent", "fraud", "{\"score\":9}");
        auditLog.record(a, "FraudAgent", "decision", "{\"score\":2}");
        auditLog.record(a, "Jane Doe", "approval", "{\"approved\":true}");

        Instant after = Instant.now();
        assertThat(auditLog.entriesOf(a)).extracting(AuditEntry::subject, AuditEntry::actor, AuditEntry::action,
                AuditEntry::details)
                .containsExactly(
                        Tuple.tuple(a, "FraudAgent", "fraud", "{\"score\":1}"),
                        Tuple.tuple(a, "FraudAgent", "decision", "{\"score\":2}"),
                        Tuple.tuple(a, "Jane Doe", "approval", "{\"approved\":true}"));
        assertThat(auditLog.entriesOf(a)).extracting(AuditEntry::recordedAt)
                .allSatisfy(time -> assertThat(time).isBetween(before.minusSeconds(1), after.plusSeconds(1)));
        assertThat(auditLog.entriesOf(b)).hasSize(1);
    }

    @Test
    void anUnknownSubjectHasNoEntries() {
        assertThat(auditLog.entriesOf(uniqueSubject())).isEmpty();
    }

    @Test
    void anEntryRecordedInARolledBackTransactionIsNotThere() {
        String subject = uniqueSubject();

        QuarkusTransaction.begin();
        auditLog.record(subject, "FraudAgent", "fraud", "{}");
        QuarkusTransaction.rollback();

        assertThat(auditLog.entriesOf(subject)).isEmpty();
    }

    @Test
    void anEntryRecordedInACommittedTransactionIsStored() {
        String subject = uniqueSubject();

        QuarkusTransaction.requiringNew().run(() -> auditLog.record(subject, "FraudAgent", "fraud", "{}"));

        assertThat(auditLog.entriesOf(subject)).hasSize(1);
    }

    @Test
    void blankSubjectActorOrActionAndNullDetailsAreRefusedAndNothingIsStored() {
        String subject = uniqueSubject();

        assertThatThrownBy(() -> auditLog.record(" ", "actor", "action", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(null, "actor", "action", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, "", "action", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, null, "action", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, "actor", "  ", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, "actor", null, "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, "actor", "action", null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(auditLog.entriesOf(subject)).isEmpty();
    }

    @Test
    void aSubjectActorOrActionOf201CharactersIsRefusedAndNothingIsStored() {
        String subject = uniqueSubject();
        String tooLong = "x".repeat(201);
        String longSubject = tooLong;

        assertThatThrownBy(() -> auditLog.record(longSubject, "actor", "action", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, tooLong, "action", "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> auditLog.record(subject, "actor", tooLong, "{}"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(auditLog.entriesOf(subject)).isEmpty();
        assertThat(auditLog.entriesOf(longSubject)).isEmpty();
    }

    @RepeatedTest(2)
    void aSubjectActorAndActionOfExactly200CharactersAreStored() {
        String subject = "s".repeat(200 - 36) + UUID.randomUUID();
        String actor = "a".repeat(200);
        String action = "c".repeat(200);
        assertThat(subject).hasSize(200);

        auditLog.record(subject, actor, action, "{}");

        assertThat(auditLog.entriesOf(subject)).extracting(AuditEntry::actor, AuditEntry::action)
                .containsExactly(Tuple.tuple(actor, action));
    }

    @Test
    void theLogOffersOnlyRecordAndRead() {
        assertThat(Arrays.stream(AuditLog.class.getDeclaredMethods()).map(Method::getName))
                .containsExactlyInAnyOrder("record", "entriesOf", "agentCalls", "checkChain");
    }
}
