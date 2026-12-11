package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimStatus;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Periodic job that fails the claims whose assessment never finished, for example when the write of
 * {@code ASSESSMENT_FAILED} itself failed. It does not retry the assessment.
 */
@ApplicationScoped
public class StuckAssessmentRecovery {

    private static final Logger LOG = Logger.getLogger(StuckAssessmentRecovery.class);

    static final String STEP = "assessment";
    static final String REASON = "The assessment did not finish";

    private final StuckAssessmentConfig config;
    private final Clock clock;

    public StuckAssessmentRecovery(StuckAssessmentConfig config, Clock clock) {
        this.config = config;
        this.clock = clock;
    }

    /**
     * Fails every claim in {@code ASSESSING} since longer than the configured timeout. Each claim is failed in its
     * own transaction, so one failure does not stop the others. A claim that finished meanwhile is left alone.
     */
    @Scheduled(every = "{acme.claims.recovery-interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @RunOnVirtualThread
    public void recover() {
        List<UUID> stuck = QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.assessingSince(clock.instant().minus(config.assessmentTimeout())).stream()
                        .map(claim -> claim.id).toList());
        for (UUID id : stuck) {
            try {
                QuarkusTransaction.requiringNew().run(() -> fail(id));
            } catch (RuntimeException e) {
                LOG.warnf("Claim %s could not be failed: %s", id, e.getClass().getName());
            }
        }
    }

    private void fail(UUID id) {
        ClaimEntity claim = ClaimEntity.findById(id);
        if (claim == null || claim.status != ClaimStatus.ASSESSING
                || !claim.assessingSince.isBefore(clock.instant().minus(config.assessmentTimeout()))) {
            return;
        }
        claim.status = ClaimStatus.ASSESSMENT_FAILED;
        claim.failureStep = STEP;
        claim.failureReason = REASON;
        LOG.warnf("Claim %s was still assessing after %s, failed", id, config.assessmentTimeout());
    }
}
