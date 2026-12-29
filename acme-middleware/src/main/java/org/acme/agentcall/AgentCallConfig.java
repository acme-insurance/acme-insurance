package org.acme.agentcall;

import io.smallrye.config.ConfigMapping;

/**
 * Configuration of the agent calls (ADR 0014).
 */
@ConfigMapping(prefix = "acme.agents")
public interface AgentCallConfig {

    /**
     * Number of agent calls that run at the same time in one instance. The default is in the shared
     * {@code microprofile-config.properties}, so that applications can use it in expressions. It must be at least 1.
     *
     * @return the limit
     */
    int maxParallelCalls();
}
