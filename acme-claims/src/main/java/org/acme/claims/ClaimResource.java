package org.acme.claims;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.UriBuilder;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.jboss.resteasy.reactive.RestResponse;

import java.net.URI;
import java.util.UUID;

@Path("/claims")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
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
}
