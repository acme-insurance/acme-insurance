package org.acme.crm.offer;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Periodic job that writes the deferred offers again.
 */
@ApplicationScoped
public class DeferredOfferRetry {

    /**
     * Writes the deferred offers again, oldest first, until the offer agent sheds a call.
     */
    @Scheduled(every = "{acme.crm.offers.deferred-retry}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @RunOnVirtualThread
    public void run() {
        throw new UnsupportedOperationException();
    }
}
