package org.acme.claims.payments;

import io.quarkus.scheduler.Scheduled;
import io.quarkus.signals.Signal;
import io.smallrye.common.annotation.RunOnVirtualThread;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.UUID;

/**
 * Periodic job that wakes the payment workflow of a claim reopened after an IBAN correction whose signal was lost.
 */
@ApplicationScoped
public class LostIbanCorrectionRecovery {

    private static final Logger LOG = Logger.getLogger(LostIbanCorrectionRecovery.class);

    private final Signal<IbanCorrected> ibanCorrected;

    public LostIbanCorrectionRecovery(Signal<IbanCorrected> ibanCorrected) {
        this.ibanCorrected = ibanCorrected;
    }

    /**
     * Sends the signal of every claim that is {@code APPROVED} while its payment is {@code REJECTED}, at each run
     * and without a delay. The signal carries the claim id only. A second signal for the same claim is harmless: the
     * workflow pays a claim once. A claim whose signal fails is logged by claim id and exception class, and the
     * next run tries it again.
     */
    @Scheduled(every = "{acme.claims.recovery-interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @RunOnVirtualThread
    public void recover() {
        List<UUID> waiting = QuarkusTransaction.requiringNew().call(PaymentEntity::claimsWithWaitingCorrection);
        for (UUID claimId : waiting) {
            try {
                ibanCorrected.publish(new IbanCorrected(claimId, null));
            } catch (RuntimeException e) {
                LOG.warnf("The lost correction of claim %s could not be sent: %s", claimId, e.getClass().getName());
            }
        }
    }
}
