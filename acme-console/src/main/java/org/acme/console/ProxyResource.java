package org.acme.console;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

/**
 * Forwards the calls of the browser to Claims, Pricing and CRM.
 */
@Path("/api/{app: claims|pricing|crm}/{path: .*}")
public class ProxyResource {

    @GET
    public Response get(@PathParam("app") String app, @PathParam("path") String path) {
        throw new UnsupportedOperationException();
    }
}
