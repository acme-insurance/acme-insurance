package org.acme.crm.offer;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

import java.util.List;

/**
 * Lets a sales rep read and decide the offers.
 */
@Path("/offers")
@RunOnVirtualThread
public class OfferResource {

    private final OfferDecider decider;

    public OfferResource(OfferDecider decider) {
        this.decider = decider;
    }

    /**
     * Lists the oldest offers with a status, at most one page.
     *
     * @param status the status
     * @return the offers, empty if there is none
     */
    @GET
    public List<OfferResponse> list(@QueryParam("status") @NotNull HailOfferStatus status) {
        return decider.list(status);
    }

    /**
     * Stores the decision of a sales rep on a proposed offer.
     *
     * @param id the offer id
     * @param request the decision
     * @return the decided offer
     */
    @POST
    @Path("{id}/decision")
    public OfferResponse decide(@PathParam("id") long id, @Valid @NotNull OfferDecisionRequest request) {
        return decider.decide(id, request);
    }
}
