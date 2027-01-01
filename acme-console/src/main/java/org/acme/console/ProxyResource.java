package org.acme.console;

import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import io.quarkus.logging.Log;
import org.jboss.resteasy.reactive.client.api.QuarkusRestClientProperties;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Forwards the calls of the browser to Claims, Pricing and CRM, and returns their status and body unchanged.
 */
@ApplicationScoped
@Path("/api/{app: claims|pricing|crm}/{path: .*}")
@RunOnVirtualThread
public class ProxyResource {

    private final ConsoleConfig config;
    private final Map<Upstream, AtomicReference<TrackedClient<UpstreamClient>>> clients = new EnumMap<>(Upstream.class);

    public ProxyResource(ConsoleConfig config) {
        this.config = config;
        for (Upstream upstream : Upstream.values()) {
            clients.put(upstream, new AtomicReference<>(newClient(upstream)));
        }
    }

    private TrackedClient<UpstreamClient> newClient(Upstream upstream) {
        UpstreamClient client = buildClient(upstream);
        return new TrackedClient<>(client, () -> close(upstream, client));
    }

    private UpstreamClient buildClient(Upstream upstream) {
        return QuarkusRestClientBuilder.newBuilder()
                .baseUri(upstream.baseUrl(config))
                .connectTimeout(config.timeout().toMillis(), TimeUnit.MILLISECONDS)
                .readTimeout(config.timeout().toMillis(), TimeUnit.MILLISECONDS)
                // A kept-alive connection stays tied to the address it was opened with.
                .property(QuarkusRestClientProperties.KEEP_ALIVE_ENABLED, false)
                .build(UpstreamClient.class);
    }

    private static void close(Upstream upstream, UpstreamClient client) {
        try {
            ((AutoCloseable) client).close();
        } catch (Exception e) {
            Log.debugf("Could not close the client of the %s application: %s", upstream.applicationName(),
                    e.getClass().getSimpleName());
        }
    }

    /**
     * The HTTP client keeps the address of a host name for up to five minutes while calls continue, so a restarted
     * application at a new address would not be reached. After a call got no answer, a new client replaces the one that
     * failed and resolves the host name again. The failed client is closed when the calls still running on it have
     * ended, so they get their answer. The call that failed is not sent again.
     */
    private void replace(Upstream upstream, TrackedClient<UpstreamClient> failed) {
        if (clients.get(upstream).compareAndSet(failed, newClient(upstream))) {
            failed.retire();
        }
    }

    private TrackedClient<UpstreamClient> acquire(Upstream upstream) {
        while (true) {
            TrackedClient<UpstreamClient> tracked = clients.get(upstream).get();
            if (tracked.acquire()) {
                return tracked;
            }
        }
    }

    @GET
    public Response get(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo,
            @Context HttpHeaders headers) {
        return forward(app, client -> client.get(path, query(uriInfo), authorization(headers)));
    }

    @POST
    public Response post(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo,
            @Context HttpHeaders headers, byte[] body) {
        return forward(app, client -> client.post(path, query(uriInfo), contentType(headers), authorization(headers), body));
    }

    @PUT
    public Response put(@PathParam("app") String app, @PathParam("path") @Encoded String path, @Context UriInfo uriInfo,
            @Context HttpHeaders headers, byte[] body) {
        return forward(app, client -> client.put(path, query(uriInfo), contentType(headers), authorization(headers), body));
    }

    @DELETE
    public Response delete(@PathParam("app") String app, @PathParam("path") @Encoded String path,
            @Context UriInfo uriInfo, @Context HttpHeaders headers) {
        return forward(app, client -> client.delete(path, query(uriInfo), authorization(headers)));
    }

    private Response forward(String app, Function<UpstreamClient, Response> call) {
        Upstream upstream = Upstream.of(app);
        TrackedClient<UpstreamClient> tracked = acquire(upstream);
        try {
            return copy(call.apply(tracked.client()));
        } catch (WebApplicationException e) {
            // The client raises an exception for a 4xx or 5xx answer: that answer is still the one to return.
            return copy(e.getResponse());
        } catch (ProcessingException e) {
            Log.warnf("The %s application did not answer: %s", app, e.getClass().getSimpleName());
            replace(upstream, tracked);
            return Response.status(Response.Status.BAD_GATEWAY)
                    .entity(new ProxyError(upstream.applicationName(),
                            "The " + upstream.applicationName() + " application did not answer"))
                    .build();
        } finally {
            tracked.release();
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

    private static Map<String, List<String>> query(UriInfo uriInfo) {
        return uriInfo.getQueryParameters();
    }

    private static String authorization(HttpHeaders headers) {
        return headers.getHeaderString(HttpHeaders.AUTHORIZATION);
    }

    private static String contentType(HttpHeaders headers) {
        return headers.getHeaderString(HttpHeaders.CONTENT_TYPE);
    }
}
