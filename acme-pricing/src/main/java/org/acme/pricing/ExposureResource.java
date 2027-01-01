package org.acme.pricing;

import java.time.Instant;

import org.acme.api.claims.IncidentType;
import org.acme.api.pricing.ExposureResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;
import jakarta.transaction.Transactional;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

/**
 * Shows what the losses of a region cost Acme.
 */
@Path("/exposures/{region}")
@RunOnVirtualThread
public class ExposureResource {

    static final String REGION_PATTERN = "[A-Z]{2}-[A-Z0-9]{1,3}";

    private final ExposureConfig config;

    ExposureResource(ExposureConfig config) {
        this.config = config;
    }

    /**
     * Reads the exposure of a region.
     *
     * @param region the ISO 3166-2 code of the region
     * @param incidentType the kind of incident
     * @return the number of losses and their total in euros over the exposure period
     */
    @GET
    @RolesAllowed({"adjuster", "regulator"})
    @Transactional
    public ExposureResponse exposure(@PathParam("region") @Pattern(regexp = REGION_PATTERN) String region,
            @QueryParam("incidentType") @NotNull IncidentType incidentType) {
        LossEntity.Exposure exposure = LossEntity.exposure(region, incidentType,
                Instant.now().minus(config.exposurePeriod()));
        return new ExposureResponse(region, incidentType, exposure.losses(), exposure.total());
    }
}
