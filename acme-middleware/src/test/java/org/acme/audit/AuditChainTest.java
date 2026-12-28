package org.acme.audit;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuditChainTest {

    @Inject
    AuditLog auditLog;

    @Inject
    EntityManagerFactory entityManagerFactory;

    private static String uniqueSubject() {
        return "claim-" + UUID.randomUUID();
    }

    private void recordThree(String subject) {
        auditLog.record(subject, "FraudAgent", "fraud", "{\"score\":1}");
        auditLog.record(subject, "FraudAgent", "decision", "{\"score\":2}");
        auditLog.record(subject, "Jane Doe", "approval", "{\"approved\":true}");
    }

    private static AuditEntryEntity rowAt(String subject, int index) {
        return AuditEntryEntity.listBySubject(subject).get(index);
    }

    @Test
    void ac1ThreeEntriesOfOneClaimHaveNoFault() {
        String subject = uniqueSubject();
        recordThree(subject);

        AuditChainCheck check = auditLog.checkChain(subject);

        assertThat(check.fault()).isEmpty();
        assertThat(check.unchecked()).isEmpty();
    }

    @Test
    void ac2ChangedDetailsOfTheSecondEntryAreTheFault() {
        String subject = uniqueSubject();
        recordThree(subject);
        QuarkusTransaction.requiringNew().run(() -> rowAt(subject, 1).details = "{\"score\":99}");

        AuditChainCheck check = auditLog.checkChain(subject);

        assertThat(check.fault()).isPresent();
        assertThat(check.fault().get().action()).isEqualTo("decision");
        assertThat(check.fault().get().details()).isEqualTo("{\"score\":99}");
    }

    @Test
    void ac3ARemovedSecondEntryMakesTheThirdTheFault() {
        String subject = uniqueSubject();
        recordThree(subject);
        QuarkusTransaction.requiringNew().run(() -> rowAt(subject, 1).delete());

        AuditChainCheck check = auditLog.checkChain(subject);

        assertThat(check.fault()).isPresent();
        assertThat(check.fault().get().action()).isEqualTo("approval");
    }

    @Test
    void ac4TenEntriesWrittenAtTheSameTimeHaveNoFault() throws Exception {
        String subject = uniqueSubject();
        int count = 10;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String details = "{\"n\":" + i + "}";
                futures.add(executor.submit(() -> {
                    start.await();
                    QuarkusTransaction.requiringNew().run(() -> auditLog.record(subject, "Agent", "step", details));
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            start.countDown();
            executor.shutdownNow();
        }

        AuditChainCheck check = auditLog.checkChain(subject);

        assertThat(check.fault()).isEmpty();
        assertThat(check.unchecked()).isEmpty();
        assertThat(auditLog.entriesOf(subject)).hasSize(count);
    }

    @Test
    void ac5AnEntryWithoutHashIsUncheckedAndTheNextHashedEntryStartsTheChain() {
        String subject = uniqueSubject();
        QuarkusTransaction.requiringNew().run(() -> {
            AuditEntryEntity legacy = new AuditEntryEntity();
            legacy.subject = subject;
            legacy.actor = "FraudAgent";
            legacy.action = "fraud";
            legacy.details = "{}";
            legacy.recordedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
            legacy.persist();
        });
        auditLog.record(subject, "FraudAgent", "decision", "{}");
        auditLog.record(subject, "Jane Doe", "approval", "{}");

        AuditChainCheck check = auditLog.checkChain(subject);

        assertThat(check.fault()).isEmpty();
        assertThat(check.unchecked()).extracting(AuditEntry::action).containsExactly("fraud");
    }

    @Test
    void fourthEntryIsLinkedToTheThirdAndTheChainHasNoFault() {
        String subject = uniqueSubject();
        recordThree(subject);
        auditLog.record(subject, "FraudAgent", "closing", "{}");

        assertThat(auditLog.checkChain(subject).fault()).isEmpty();
        assertThat(auditLog.entriesOf(subject)).hasSize(4);
    }

    @Test
    void firstEntryOfASubjectHasNoFault() {
        String subject = uniqueSubject();
        auditLog.record(subject, "FraudAgent", "fraud", "{}");

        assertThat(auditLog.checkChain(subject).fault()).isEmpty();
    }

    @Test
    void entryIsLinkedToTheNewestEntryOfItsOwnSubject() {
        String subject = uniqueSubject();
        recordThree(subject);
        auditLog.record(uniqueSubject(), "FraudAgent", "other", "{}");
        auditLog.record(subject, "FraudAgent", "closing", "{}");

        assertThat(auditLog.checkChain(subject).fault()).isEmpty();
    }

    @Test
    void recordLoadsAtMostOneExistingEntry() {
        String subject = uniqueSubject();
        for (int i = 0; i < 5; i++) {
            auditLog.record(subject, "FraudAgent", "step", "{\"n\":" + i + "}");
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        auditLog.record(subject, "FraudAgent", "closing", "{}");

        assertThat(statistics.getEntityLoadCount()).isLessThanOrEqualTo(1);
        assertThat(auditLog.checkChain(subject).fault()).isEmpty();
    }
}
