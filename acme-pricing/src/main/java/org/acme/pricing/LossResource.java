package org.acme.pricing;

import java.util.List;
import java.util.UUID;

import org.acme.api.pricing.LossResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;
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
    public List<LossResponse> losses(@PathParam("claimId") UUID claimId) {
        throw new UnsupportedOperationException();
    }
}
