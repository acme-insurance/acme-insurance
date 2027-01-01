package org.acme.crm.retention;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.transaction.Transactional;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import java.util.List;
import java.util.UUID;

/**
 * Lists the retention tasks.
 */
@Path("/retention-tasks")
@RunOnVirtualThread
public class RetentionTaskResource {

    private final RetentionConfig config;

    public RetentionTaskResource(RetentionConfig config) {
        this.config = config;
    }

    /**
     * Lists the open retention tasks. Without a claim id, the newest ones first, at most one page. With a claim id,
     * the open tasks of that claim.
     *
     * @param claimId the claim to filter on, or null for no filter
     * @return the open tasks, empty if there is none
     */
    @GET
    @RolesAllowed("adjuster")
    @Transactional
    public List<RetentionTaskResponse> listOpen(@QueryParam("claimId") UUID claimId) {
        List<RetentionTaskEntity> tasks = claimId == null
                ? RetentionTaskEntity.listOpen(config.retentionTasks().pageSize())
                : RetentionTaskEntity.listOpenByClaimId(claimId);
        return tasks.stream()
                .map(task -> new RetentionTaskResponse(task.customerId, task.claimId, task.reason, task.createdAt))
                .toList();
    }
}
