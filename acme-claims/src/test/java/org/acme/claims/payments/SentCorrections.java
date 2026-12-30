package org.acme.claims.payments;

import io.quarkus.signals.Receives;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Test double that records the claim of every {@link IbanCorrected} signal.
 */
@ApplicationScoped
public class SentCorrections {

    private final List<UUID> claimIds = new CopyOnWriteArrayList<>();

    void onIbanCorrected(@Receives IbanCorrected event) {
        claimIds.add(event.claimId());
    }

    /**
     * Counts the signals sent for a claim.
     *
     * @param claimId the claim id
     * @return how many signals were received
     */
    public long countFor(UUID claimId) {
        return claimIds.stream().filter(claimId::equals).count();
    }
}
