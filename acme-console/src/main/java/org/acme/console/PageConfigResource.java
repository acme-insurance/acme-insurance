package org.acme.console;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

/**
 * Serves the settings the page needs at start-up.
 */
@ApplicationScoped
@Path("/page-config")
public class PageConfigResource {

    private final ConsoleConfig config;

    public PageConfigResource(ConsoleConfig config) {
        this.config = config;
    }

    @GET
    public PageConfig get() {
        return new PageConfig(config.pollInterval().toMillis(), config.adjusterPollInterval().toMillis(),
                config.traceUrl().orElse(null));
    }
}
