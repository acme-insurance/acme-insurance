package org.acme.crm;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.transaction.Transactional;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import org.acme.api.crm.InteractionResponse;

import java.util.List;
import java.util.UUID;

/**
 * Reads the interactions recorded for a claim.
 */
@Path("/claims/{id}/interactions")
@RunOnVirtualThread
public class InteractionResource {

    /**
     * Reads the interactions of a claim.
     *
     * @param id the claim id
     * @return the interactions, empty when CRM recorded none for this claim
     */
    @GET
    @RolesAllowed("adjuster")
    public List<InteractionResponse> interactions(@PathParam("id") UUID id) {
        return read(id);
    }

    @Transactional
    List<InteractionResponse> read(UUID id) {
        return InteractionEntity.listByClaimId(id).stream()
                .map(interaction -> new InteractionResponse(interaction.claimId,
                        interaction.outcome.toClaimOutcome(), interaction.decidedAt))
                .toList();
    }
}
