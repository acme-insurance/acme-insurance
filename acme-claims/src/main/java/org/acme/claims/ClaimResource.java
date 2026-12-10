package org.acme.claims;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.UriBuilder;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimOutcome;
import org.acme.api.claims.ClaimResponse;
import org.acme.api.claims.DecisionRequest;
import org.jboss.resteasy.reactive.RestResponse;

import java.net.URI;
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
        boolean approved = request.outcome() == ClaimOutcome.APPROVED;
        if (approved && request.amount() == null) {
            throw new BadRequestException("An approval needs an amount");
        }
        if (!approved && request.amount() != null) {
            throw new BadRequestException("A rejection has no amount");
        }
        return claims.decide(id, request);
    }
}
