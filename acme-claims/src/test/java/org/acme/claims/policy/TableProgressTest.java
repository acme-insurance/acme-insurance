package org.acme.claims.policy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link TableProgress#advance} when two first changes of a table are applied at the same time.
 */
@QuarkusTest
class TableProgressTest {

    private static final int ROUNDS = 20;

    private static void applyTogether(String table, long firstLsn, long secondLsn) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> results = new ArrayList<>();
            for (long lsn : new long[] { firstLsn, secondLsn }) {
                results.add(executor.submit(() -> {
                    start.await();
                    QuarkusTransaction.requiringNew().run(() -> TableProgress.advance(table, lsn, lsn * 10));
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get();
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static void check(long firstLsn, long secondLsn) throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            String table = "race-" + UUID.randomUUID();
            applyTogether(table, firstLsn, secondLsn);
            TableProgress progress = QuarkusTransaction.requiringNew().call(() -> TableProgress.findByTable(table))
                    .orElseThrow();
            long newer = Math.max(firstLsn, secondLsn);
            assertThat(progress.sourceLsn).isEqualTo(newer);
            assertThat(progress.sourceTsMs).isEqualTo(newer * 10);
        }
    }

    @Test
    void ac1TwoFirstChangesAtTheSameTimeBothApplyAndTheNewerIsKept() throws Exception {
        check(1, 2);
    }

    @Test
    void ac2TheOppositeOrderGivesTheSameResult() throws Exception {
        check(2, 1);
    }
}
