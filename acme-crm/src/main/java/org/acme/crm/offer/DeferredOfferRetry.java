package org.acme.crm.offer;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import org.acme.agentcall.AgentCallShedException;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.UUID;

/**
 * Periodic job that writes the deferred offers again, each from its stored facts.
 */
@ApplicationScoped
public class DeferredOfferRetry {

    private static final Logger LOG = Logger.getLogger(DeferredOfferRetry.class);

    private record Deferred(long id, UUID claimId, OfferFacts facts) {
    }

    private final OfferAgent agent;
    private final OfferConfig config;

    public DeferredOfferRetry(OfferAgent agent, OfferConfig config) {
        this.agent = agent;
        this.config = config;
    }

    /**
     * Writes the deferred offers again, oldest first, at most one page per run. The run stops at the first call that
     * the offer agent sheds: that offer and the newer ones stay deferred until the next run. An offer whose retry
     * fails for another reason stays deferred, the claim id and the exception class are logged, never the message,
     * and the run goes on with the next offer. No transaction is open during the model call.
     */
    @Scheduled(every = "{acme.crm.offers.deferred-retry}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @RunOnVirtualThread
    public void run() {
        for (Deferred deferred : listDeferred()) {
            try {
                HailOffer offer = agent.write(deferred.claimId().toString(), deferred.facts());
                QuarkusTransaction.requiringNew().run(() -> write(deferred.id(), offer));
            } catch (AgentCallShedException e) {
                LOG.info("Offer agent shed, the deferred offers wait for the next run");
                return;
            } catch (RuntimeException e) {
                LOG.warnf("Deferred offer of claim %s could not be written, left deferred: %s",
                        deferred.claimId(), e.getClass().getName());
            }
        }
    }

    private List<Deferred> listDeferred() {
        return QuarkusTransaction.requiringNew().call(() ->
                HailOfferEntity.listByStatus(HailOfferStatus.DEFERRED, config.pageSize()).stream()
                        .map(offer -> new Deferred(offer.id, offer.claimId, offer.facts())).toList());
    }

    /**
     * Writes the offer unless it is not deferred any more. The row is locked, so an offer is written once.
     */
    private static void write(long id, HailOffer offer) {
        HailOfferEntity entity = HailOfferEntity.findById(id, LockModeType.PESSIMISTIC_WRITE);
        if (entity != null && entity.status == HailOfferStatus.DEFERRED) {
            entity.text = offer.text();
            entity.rationale = offer.rationale();
            entity.status = HailOfferStatus.PROPOSED;
        }
    }
}
