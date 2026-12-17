package org.acme.console;

import java.net.URI;
import java.util.function.Function;

/**
 * The applications the console forwards to. The browser calls {@code /api/<name>/<path>}.
 */
public enum Upstream {
    CLAIMS("claims", ConsoleConfig::claimsUrl),
    PRICING("pricing", ConsoleConfig::pricingUrl),
    CRM("crm", ConsoleConfig::crmUrl);

    private final String name;
    private final Function<ConsoleConfig, URI> baseUrl;

    Upstream(String name, Function<ConsoleConfig, URI> baseUrl) {
        this.name = name;
        this.baseUrl = baseUrl;
    }

    public String applicationName() {
        return name;
    }

    public URI baseUrl(ConsoleConfig config) {
        return baseUrl.apply(config);
    }

    public static Upstream of(String name) {
        for (Upstream upstream : values()) {
            if (upstream.name.equals(name)) {
                return upstream;
            }
        }
        throw new IllegalArgumentException("Unknown application: " + name);
    }
}
