package org.acme.claims;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.UriBuilder;
import org.acme.api.claims.AuditEntryResponse;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.ClaimStatus;
import org.acme.api.claims.DecisionRequest;
import org.acme.api.claims.PaymentResponse;
import org.jboss.resteasy.reactive.RestResponse;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@Path("/claims")
@RunOnVirtualThread
public class ClaimResource {

    private final ClaimService claims;

    public ClaimResource(ClaimService claims) {
        this.claims = claims;
    }

    @POST
    public RestResponse<ClaimResponse> register(@Valid @NotNull ClaimRegistrationRequest request) {
        ClaimResponse created = claims.register(request);
        URI location = UriBuilder.fromResource(ClaimResource.class).path("{id}").build(created.id());
        return RestResponse.ResponseBuilder.<ClaimResponse>created(location).entity(created).build();
    }

    /**
     * Lists claims, newest registration first.
     *
     * @param page the page number, starting at 0; a number that is not a non-negative integer gives a 400.
     *             The parameter is a string because a failed conversion of an {@code int} would give a 404
     * @param status the status to keep, or absent for every status; an unknown name gives a 400
     * @return the claims of the page, empty when there are none
     */
    @GET
    public List<ClaimResponse> list(@QueryParam("page") @DefaultValue("0") @Pattern(regexp = "\\d{1,9}") String page,
            @QueryParam("status") String status) {
        ClaimStatus wanted = null;
        if (status != null && !status.isEmpty()) {
            try {
                wanted = ClaimStatus.valueOf(status);
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Unknown status", e);
            }
        }
        return claims.list(wanted, Integer.parseInt(page));
    }

    @GET
    @Path("{id}")
    public ClaimResponse get(@PathParam("id") UUID id) {
        return claims.find(id).orElseThrow(NotFoundException::new);
    }

    /**
     * Stores the adjuster's decision. An approval carries an amount, a rejection does not.
     *
     * @param id the claim id
     * @param request the decision
     * @return the decided claim
     */
    @POST
    @Path("{id}/decision")
    public ClaimResponse decide(@PathParam("id") UUID id, @Valid @NotNull DecisionRequest request) {
        return claims.decide(id, request);
    }

    /**
     * Reads the audit trail of a claim.
     *
     * @param id the claim id
     * @return the entries in the order they were recorded, empty when the claim is not assessed yet
     */
    @GET
    @Path("{id}/audit")
    public List<AuditEntryResponse> audit(@PathParam("id") UUID id) {
        return claims.auditTrail(id);
    }

    /**
     * Reads the payments of a claim.
     *
     * @param id the claim id
     * @return the payments, empty when the claim is not paid
     */
    @GET
    @Path("{id}/payments")
    public List<PaymentResponse> payments(@PathParam("id") UUID id) {
        return claims.paymentsOf(id);
    }
}
