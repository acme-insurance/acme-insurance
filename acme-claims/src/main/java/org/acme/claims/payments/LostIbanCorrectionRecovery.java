package org.acme.claims.payments;

import io.quarkus.scheduler.Scheduled;
import io.quarkus.signals.Signal;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Periodic job that wakes the payment workflow of a claim reopened after an IBAN correction whose signal was lost.
 */
@ApplicationScoped
public class LostIbanCorrectionRecovery {

    private final Signal<IbanCorrected> ibanCorrected;

    public LostIbanCorrectionRecovery(Signal<IbanCorrected> ibanCorrected) {
        this.ibanCorrected = ibanCorrected;
    }

    /**
     * Sends the signal of every claim that is {@code APPROVED} while its payment is {@code REJECTED}.
     */
    @Scheduled(every = "{acme.claims.recovery-interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @RunOnVirtualThread
    public void recover() {
        throw new UnsupportedOperationException();
    }
}
