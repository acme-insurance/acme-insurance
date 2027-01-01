package org.acme.console;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithConverter;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;

/**
 * Where the console forwards calls to, and how long it waits for an answer.
 */
@ConfigMapping(prefix = "acme.console")
public interface ConsoleConfig {

    /**
     * Base URL of the Claims application.
     */
    URI claimsUrl();

    /**
     * Base URL of the Pricing application.
     */
    URI pricingUrl();

    /**
     * Base URL of the CRM application.
     */
    URI crmUrl();

    /**
     * Connect and read timeout of a forwarded call.
     */
    Duration timeout();

    /**
     * How often the page polls the status of a claim that is being assessed.
     */
    Duration pollInterval();

    /**
     * How often the page polls the status of a claim that waits for an adjuster.
     */
    Duration adjusterPollInterval();

    /**
     * URL that opens one trace in the trace viewer, with a {@code {traceId}} placeholder. Without it, the page shows no
     * link to a trace.
     */
    @WithConverter(TraceUrlConverter.class)
    Optional<String> traceUrl();
}
