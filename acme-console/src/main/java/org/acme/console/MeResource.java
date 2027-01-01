package org.acme.console;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import java.util.List;
import org.acme.identity.CurrentActor;

/**
 * Tells the page who is signed in.
 */
@ApplicationScoped
@Path("/me")
public class MeResource {

    private final CurrentActor actor;
    private final SecurityIdentity identity;

    public MeResource(CurrentActor actor, SecurityIdentity identity) {
        this.actor = actor;
        this.identity = identity;
    }

    /**
     * The user name and the roles, or an empty name and no role when security is off.
     *
     * @return who is signed in
     */
    @GET
    public MeResponse get() {
        return actor.person()
                .map(name -> new MeResponse(name, identity.getRoles().stream().sorted().toList()))
                .orElseGet(() -> new MeResponse("", List.of()));
    }
}
