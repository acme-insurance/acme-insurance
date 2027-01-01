package org.acme.audit;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

/**
 * Test endpoint that records one audit entry during a request.
 */
@Path("/test/audit")
public class AuditRecordingResource {

    private final AuditLog auditLog;

    AuditRecordingResource(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    @POST
    @Path("{subject}")
    @RolesAllowed("adjuster")
    public void record(@PathParam("subject") String subject) {
        auditLog.record(subject, "FraudAgent", "fraud", "{}");
    }
}
