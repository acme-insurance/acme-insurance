package org.acme.crm.offer;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.BadRequestException;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Arrays;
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
     * @param status the name of the status
     * @return the offers, empty if there is none
     * @throws BadRequestException when the status is missing or unknown
     */
    @GET
    @RolesAllowed("adjuster")
    public List<OfferResponse> list(@QueryParam("status") @NotNull String status) {
        HailOfferStatus parsed;
        try {
            parsed = HailOfferStatus.valueOf(status);
            if (parsed == HailOfferStatus.DEFERRED) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(Response.status(Response.Status.BAD_REQUEST)
                    .type(MediaType.TEXT_PLAIN)
                    .entity("Unknown status, allowed values: " + Arrays.stream(HailOfferStatus.values()).filter(s -> s != HailOfferStatus.DEFERRED).toList())
                    .build());
        }
        return decider.list(parsed);
    }

    /**
     * Stores the decision of a sales rep on a proposed offer.
     *
     * @param id the offer id
     * @param request the decision
     * @return the decided offer
     */
    @POST
    @RolesAllowed("adjuster")
    @Path("{id}/decision")
    public OfferResponse decide(@PathParam("id") long id, @Valid @NotNull OfferDecisionRequest request) {
        return decider.decide(id, request);
    }
}
