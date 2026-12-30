package org.acme.agentcall;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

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

    /**
     * Number of low-priority agent calls that run at the same time in one instance. A low-priority call beyond it is
     * shed. A value above {@code max-parallel-calls} counts as
     * {@code max-parallel-calls}.
     *
     * @return the limit
     */
    @WithDefault("2")
    int lowPriorityMaxParallelCalls();
}
