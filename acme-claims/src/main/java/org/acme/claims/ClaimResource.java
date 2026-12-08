package org.acme.claims;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.acme.api.claims.ClaimRegistrationRequest;
import org.acme.api.claims.ClaimResponse;
import org.jboss.resteasy.reactive.RestResponse;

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
    public RestResponse<ClaimResponse> register(@Valid ClaimRegistrationRequest request) {
        throw new UnsupportedOperationException();
    }

    @GET
    @Path("{id}")
    public ClaimResponse get(@PathParam("id") UUID id) {
        throw new UnsupportedOperationException();
    }
}
