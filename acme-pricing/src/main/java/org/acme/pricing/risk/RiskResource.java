package org.acme.pricing.risk;

import org.acme.api.pricing.RiskResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

/**
 * Shows the risk of a policy.
 */
@Path("/policies/{policyNumber}/risk")
@RunOnVirtualThread
public class RiskResource {

    /**
     * Reads the latest risk of a policy.
     *
     * @param policyNumber the policy number
     * @return the latest risk reassessment
     */
    @GET
    public RiskResponse risk(@PathParam("policyNumber") String policyNumber) {
        throw new UnsupportedOperationException();
    }
}
