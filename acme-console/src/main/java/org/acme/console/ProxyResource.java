package org.acme.console;

import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import io.quarkus.logging.Log;
import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.Encoded;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Forwards the calls of the browser to Claims, Pricing and CRM, and returns their status and body unchanged.
 */
@ApplicationScoped
@Path("/api/{app: claims|pricing|crm}/{path: .*}")
@RunOnVirtualThread
public class ProxyResource {

    private final Map<Upstream, UpstreamClient> clients = new EnumMap<>(Upstream.class);

    public ProxyResource(ConsoleConfig config) {
        for (Upstream upstream : Upstream.values()) {
            clients.put(upstream, QuarkusRestClientBuilder.newBuilder()
                    .baseUri(upstream.baseUrl(config))
                    .connectTimeout(config.timeout().toMillis(), TimeUnit.MILLISECONDS)
                    .readTimeout(config.timeout().toMillis(), TimeUnit.MILLISECONDS)
                    .build(UpstreamClient.class));
        }
    }

    @GET
    public Response get(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo) {
        return forward(app, client -> client.get(upstreamPath(app, path), query(uriInfo)));
    }

    @POST
    public Response post(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo,
            @Context HttpHeaders headers, byte[] body) {
        return forward(app, client -> client.post(upstreamPath(app, path), query(uriInfo), contentType(headers), body));
    }

    @PUT
    public Response put(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo,
            @Context HttpHeaders headers, byte[] body) {
        return forward(app, client -> client.put(upstreamPath(app, path), query(uriInfo), contentType(headers), body));
    }

    @DELETE
    public Response delete(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo) {
        return forward(app, client -> client.delete(upstreamPath(app, path), query(uriInfo)));
    }

    private Response forward(String app, Function<UpstreamClient, Response> call) {
        Upstream upstream = Upstream.of(app);
        try {
            return copy(call.apply(clients.get(upstream)));
        } catch (WebApplicationException e) {
            // The client raises an exception for a 4xx or 5xx answer: that answer is still the one to return.
            return copy(e.getResponse());
        } catch (ProcessingException e) {
            Log.warnf("The %s application did not answer: %s", app, e.getClass().getSimpleName());
            return Response.status(Response.Status.BAD_GATEWAY)
                    .entity(new ProxyError(upstream.applicationName(),
                            "The " + upstream.applicationName() + " application did not answer"))
                    .build();
        }
    }

    private static Response copy(Response answer) {
        try (answer) {
            Response.ResponseBuilder builder = Response.status(answer.getStatus());
            if (answer.hasEntity()) {
                builder.entity(answer.readEntity(byte[].class));
            }
            if (answer.getMediaType() != null) {
                builder.type(answer.getMediaType());
            }
            return builder.build();
        }
    }

    private static String upstreamPath(String app, String path) {
        return Upstream.of(app).upstreamPath(path);
    }

    private static Map<String, List<String>> query(UriInfo uriInfo) {
        return uriInfo.getQueryParameters();
    }

    private static String contentType(HttpHeaders headers) {
        return headers.getHeaderString(HttpHeaders.CONTENT_TYPE);
    }
}
