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

    @Transactional
    List<RetentionTaskResponse> open() {
        return RetentionTaskEntity.listOpen().stream()
                .map(task -> new RetentionTaskResponse(task.customerId, task.claimId, task.reason, task.createdAt))
                .toList();
    }

    /**
     * Lists the open retention tasks.
     *
     * @return the open tasks, empty if there is none
     */
    @GET
    public List<RetentionTaskResponse> listOpen() {
        return open();
    }
}
