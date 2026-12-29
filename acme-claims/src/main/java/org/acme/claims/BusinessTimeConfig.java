package org.acme.claims;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.NotNull;

import java.time.ZoneId;

/**
 * Settings of the business time zone: the zone in which the customer reads "today".
 */
@ConfigMapping(prefix = "acme.business")
public interface BusinessTimeConfig {

    /**
     * Time zone used to decide what "today" is when a request is validated.
     */
    @WithDefault("Europe/Paris")
    @NotNull
    ZoneId zone();
}
