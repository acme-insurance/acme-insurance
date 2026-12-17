package org.acme.console;

import java.net.URI;
import java.util.function.Function;

/**
 * The applications the console forwards to. The browser calls {@code /api/<name>/<path>}.
 */
public enum Upstream {
    CLAIMS("claims", "claims/", ConsoleConfig::claimsUrl),
    PRICING("pricing", "", ConsoleConfig::pricingUrl),
    CRM("crm", "", ConsoleConfig::crmUrl);

    private final String name;
    private final String pathPrefix;
    private final Function<ConsoleConfig, URI> baseUrl;

    Upstream(String name, String pathPrefix, Function<ConsoleConfig, URI> baseUrl) {
        this.name = name;
        this.pathPrefix = pathPrefix;
        this.baseUrl = baseUrl;
    }

    public String applicationName() {
        return name;
    }

    /**
     * The path in the application: Claims serves its resources under {@code /claims}, the others at the root.
     */
    public String upstreamPath(String path) {
        return pathPrefix + path;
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
