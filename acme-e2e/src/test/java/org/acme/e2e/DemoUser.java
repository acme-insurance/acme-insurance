package org.acme.e2e;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * The demo users of the Compose stack (ADR 0019). The name of a constant, in lower case, is the user name.
 */
enum DemoUser {

    /** The customer: files claims and follows her own. */
    MARIE,
    /** The adjuster: reads the queue and decides. */
    DUPONT,
    /** Reads the token usage and the agent calls. */
    OPERATOR,
    /** Reads the decided claims and the audit trails. */
    REGULATOR;

    private static final String PASSWORD = "demo";

    /**
     * The value of the {@code Authorization} header for HTTP Basic.
     */
    String authorization() {
        String credentials = name().toLowerCase(java.util.Locale.ROOT) + ":" + PASSWORD;
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }
}
