package org.acme.identity;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * Test endpoint that only adjusters may call and that reports the current actor.
 */
@Path("/test/actor")
public class ActorResource {

    /**
     * The actor answer.
     *
     * @param person the person, empty when unknown
     * @param workload the workload
     */
    public record ActorResponse(String person, String workload) {
    }

    private final CurrentActor actor;

    ActorResource(CurrentActor actor) {
        this.actor = actor;
    }

    @GET
    @RolesAllowed("adjuster")
    public ActorResponse actor() {
        return new ActorResponse(actor.person().orElse(""), actor.workload());
    }
}
