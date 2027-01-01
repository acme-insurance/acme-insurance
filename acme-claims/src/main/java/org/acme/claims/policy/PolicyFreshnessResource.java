package org.acme.claims.policy;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import java.util.List;

/**
 * Reports how fresh the Policy view is.
 */
@Path("/policies/freshness")
@RunOnVirtualThread
public class PolicyFreshnessResource {

    private final PolicyFreshness freshness;

    public PolicyFreshnessResource(PolicyFreshness freshness) {
        this.freshness = freshness;
    }

    /**
     * Reports the freshness of each read table.
     *
     * @return one entry per table
     */
    @GET
    @RolesAllowed("operator")
    public List<TableFreshness> freshness() {
        return freshness.tables();
    }
}
