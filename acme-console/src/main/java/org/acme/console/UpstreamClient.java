package org.acme.console;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.Encoded;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Map;
import org.jboss.resteasy.reactive.RestQuery;

/**
 * REST client that forwards a call as it is. One instance is built per target application, with its own base URL.
 */
public interface UpstreamClient {

    @GET
    @Path("{path: .*}")
    Response get(@PathParam("path") @Encoded String path, @RestQuery Map<String, List<String>> query);

    @POST
    @Path("{path: .*}")
    Response post(@PathParam("path") @Encoded String path, @RestQuery Map<String, List<String>> query,
            @HeaderParam(HttpHeaders.CONTENT_TYPE) String contentType, byte[] body);

    @PUT
    @Path("{path: .*}")
    Response put(@PathParam("path") @Encoded String path, @RestQuery Map<String, List<String>> query,
            @HeaderParam(HttpHeaders.CONTENT_TYPE) String contentType, byte[] body);

    @DELETE
    @Path("{path: .*}")
    Response delete(@PathParam("path") @Encoded String path, @RestQuery Map<String, List<String>> query);
}
