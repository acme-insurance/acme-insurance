package org.acme.console;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * Tells the page who is signed in.
 */
@ApplicationScoped
@Path("/me")
public class MeResource {

    @GET
    public MeResponse get() {
        throw new UnsupportedOperationException();
    }
}
