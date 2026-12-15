package org.acme.crm.retention;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import java.util.List;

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
     * Lists the oldest open retention tasks, at most one page.
     *
     * @return the open tasks, empty if there is none
     */
    @GET
    @Transactional
    public List<RetentionTaskResponse> listOpen() {
        return RetentionTaskEntity.listOpen(config.retentionTasks().pageSize()).stream()
                .map(task -> new RetentionTaskResponse(task.customerId, task.claimId, task.reason, task.createdAt))
                .toList();
    }
}
