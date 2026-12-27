package org.acme.claims;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.api.claims.ClaimStatus;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Periodic job that recovers two kinds of claims. It starts the assessment of a claim left in {@code REGISTERED}, for
 * example when the application stopped before the assessment began. It handles the claims whose assessment never
 * finished, for example when Claims stopped: while attempts are left the claim goes back to {@code REGISTERED} and is
 * assessed again, using the stored answers of the steps that finished (ADR 0015); otherwise it is failed.
 */
@ApplicationScoped
public class StuckAssessmentRecovery {

    private static final Logger LOG = Logger.getLogger(StuckAssessmentRecovery.class);

    static final String STEP = "assessment";
    static final String REASON = "The assessment did not finish";

    private final StuckAssessmentConfig config;
    private final Clock clock;
    private final ClaimAssessor assessor;
    private final AssessmentRetryConfig retry;

    public StuckAssessmentRecovery(StuckAssessmentConfig config, Clock clock, ClaimAssessor assessor,
            AssessmentRetryConfig retry) {
        this.retry = retry;
        this.config = config;
        this.clock = clock;
        this.assessor = assessor;
    }

    /**
     * Starts the assessment of the oldest claims in {@code REGISTERED} since longer than the configured timeout,
     * counted from their registration, at most {@code acme.claims.recovery-batch-size} of them; the next run takes
     * the rest. The assessor moves the claim with a conditional update, so when several runs meet on a claim only
     * one assesses it. The run never waits for a slot: when all are taken it stops assessing and goes on, so the stuck
     * claims are failed on time. A claim whose start throws stays {@code REGISTERED} for the next run; the claim id and the
     * exception class are logged, never the message.
     *
     * <p>First handles every claim in {@code ASSESSING} since longer than the configured timeout, or with no
     * {@code assessingSince} (set before that column existed). With attempts left (see
     * {@code acme.claims.max-assessment-attempts}) it goes back to {@code REGISTERED}, due at once, so this run
     * assesses it; without, it is failed. Each claim is handled in its own transaction, so one failure does not stop
     * the others. A claim that finished meanwhile is left alone.
     */
    @Scheduled(every = "{acme.claims.recovery-interval}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    @RunOnVirtualThread
    public void recover() {
        recoverStuckAssessing();
        assessOverdueRegistered();
    }

    private void assessOverdueRegistered() {
        Instant now = clock.instant();
        Instant cutoff = now.minus(config.assessmentTimeout());
        List<UUID> overdue = QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.dueForAssessment(cutoff, now, config.recoveryBatchSize()));
        for (UUID id : overdue) {
            try {
                if (!assessor.tryAssess(id)) {
                    LOG.infof("No free slot, %d overdue claims left registered for the next run", overdue.size());
                    return;
                }
            } catch (RuntimeException e) {
                LOG.warnf("Claim %s could not be assessed, left registered: %s", id, e.getClass().getName());
            }
        }
    }

    private void recoverStuckAssessing() {
        List<UUID> stuck = QuarkusTransaction.requiringNew().call(() ->
                ClaimEntity.assessingSince(clock.instant().minus(config.assessmentTimeout())).stream()
                        .map(claim -> claim.id).toList());
        for (UUID id : stuck) {
            try {
                QuarkusTransaction.requiringNew().run(() -> requeueOrFail(id));
            } catch (RuntimeException e) {
                LOG.warnf("Claim %s could not be recovered: %s", id, e.getClass().getName());
            }
        }
    }

    private void requeueOrFail(UUID id) {
        ClaimEntity claim = ClaimEntity.findById(id);
        if (claim == null || claim.status != ClaimStatus.ASSESSING
                || (claim.assessingSince != null
                        && !claim.assessingSince.isBefore(clock.instant().minus(config.assessmentTimeout())))) {
            return;
        }
        if (claim.assessmentAttempts < retry.maxAssessmentAttempts()) {
            claim.status = ClaimStatus.REGISTERED;
            claim.assessingSince = null;
            claim.nextAttemptAt = clock.instant();
            LOG.infof("Claim %s was still assessing after %s, assessed again (attempt %d used)", id,
                    config.assessmentTimeout(), claim.assessmentAttempts);
            return;
        }
        claim.status = ClaimStatus.ASSESSMENT_FAILED;
        claim.failureStep = STEP;
        claim.failureReason = REASON;
        StoredAnswer.deleteOf(id);
        LOG.warnf("Claim %s was still assessing after %s, failed", id, config.assessmentTimeout());
    }
}
