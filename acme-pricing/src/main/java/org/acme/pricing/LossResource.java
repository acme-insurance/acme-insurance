package org.acme.pricing;

import java.util.List;
import java.util.UUID;

import org.acme.api.pricing.LossResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.transaction.Transactional;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

/**
 * Reads the losses Pricing recorded.
 */
@Path("/claims/{claimId}/losses")
@RunOnVirtualThread
public class LossResource {

    /**
     * Reads the losses of a claim.
     *
     * @param claimId the claim id
     * @return the losses of the claim, empty when the claim has none
     */
    @GET
    @RolesAllowed({"adjuster", "regulator"})
    @Transactional
    public List<LossResponse> losses(@PathParam("claimId") UUID claimId) {
        return LossEntity.findByClaimId(claimId).stream()
                .map(loss -> new LossResponse(loss.claimId, loss.amount, loss.currency, loss.approvedAt))
                .toList();
    }
}
