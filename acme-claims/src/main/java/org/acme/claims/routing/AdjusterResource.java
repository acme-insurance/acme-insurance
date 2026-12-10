package org.acme.claims.routing;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import org.acme.api.claims.AdjusterClaimResponse;
import org.acme.claims.ClaimService;

import java.util.List;

/**
 * The adjuster's queue: the claims that wait for an adjuster.
 */
@Path("/adjuster/claims")
@RunOnVirtualThread
public class AdjusterResource {

    private final ClaimService claims;

    public AdjusterResource(ClaimService claims) {
        this.claims = claims;
    }

    /**
     * Lists the claims awaiting an adjuster.
     *
     * @param page the page number, starting at 0
     * @return the claims, empty when there are none
     */
    @GET
    public List<AdjusterClaimResponse> awaiting(@QueryParam("page") @DefaultValue("0") @Min(0) int page) {
        return claims.awaitingAdjuster(page);
    }
}
