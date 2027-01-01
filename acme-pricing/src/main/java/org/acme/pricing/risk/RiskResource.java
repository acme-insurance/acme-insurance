package org.acme.pricing.risk;

import org.acme.api.pricing.RiskResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.transaction.Transactional;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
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
     * @return the latest risk reassessment, or 404 when the policy has none
     */
    @GET
    @RolesAllowed({"adjuster", "regulator"})
    @Transactional
    public RiskResponse risk(@PathParam("policyNumber") @NotBlank @Size(max = 64) String policyNumber) {
        RiskEntity risk = RiskEntity.findLatest(policyNumber)
                .orElseThrow(() -> new NotFoundException("No risk for this policy"));
        return new RiskResponse(risk.policyNumber, risk.level, risk.rationale, risk.assessedAt);
    }
}
