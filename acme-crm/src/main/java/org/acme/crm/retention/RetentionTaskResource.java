package org.acme.crm.retention;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import java.util.List;

/**
 * Lists the retention tasks.
 */
@Path("/retention-tasks")
@RunOnVirtualThread
public class RetentionTaskResource {

    /**
     * Lists the open retention tasks.
     *
     * @return the open tasks, empty if there is none
     */
    @GET
    public List<RetentionTaskResponse> listOpen() {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
