package org.acme.claims.payments;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A correction that finds no waiting instance leaves a debug line with the claim id and without the IBAN.
 */
@QuarkusTest
class ClaimPaymentWorkflowNoWaitingInstanceLogTest {

    private static final String IBAN = "DE89370400440532013000";

    @Inject
    ClaimPaymentWorkflow workflow;

    private final List<LogRecord> records = new CopyOnWriteArrayList<>();
    private final Logger workflowLogger = Logger.getLogger(ClaimPaymentWorkflow.class.getName());
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private Level previousLevel;

    @BeforeEach
    void setUp() {
        previousLevel = workflowLogger.getLevel();
        workflowLogger.setLevel(Level.FINE);
        workflowLogger.addHandler(handler);
    }

    @AfterEach
    void tearDown() {
        workflowLogger.removeHandler(handler);
        workflowLogger.setLevel(previousLevel);
    }

    private List<String> debugLines() {
        return records.stream().filter(r -> r.getLevel().equals(Level.FINE))
                .map(r -> new SimpleFormatter().formatMessage(r)).toList();
    }

    @Test
    void ac1ACorrectionWithoutWaitingInstanceLogsTheClaimId() {
        UUID claimId = UUID.randomUUID();

        workflow.deliver(new IbanCorrected(claimId, IBAN));

        assertThat(debugLines()).anyMatch(line -> line.contains(claimId.toString()));
    }

    @Test
    void ac2TheLineHoldsNoIban() {
        UUID claimId = UUID.randomUUID();

        workflow.deliver(new IbanCorrected(claimId, IBAN));

        assertThat(debugLines()).isNotEmpty().allSatisfy(line -> assertThat(line).doesNotContain(IBAN));
    }
}
