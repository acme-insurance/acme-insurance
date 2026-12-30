package org.acme.agentcall;

/**
 * Agent call configuration for plain unit tests.
 *
 * @param maxParallelCalls the limit of calls
 * @param lowPriorityMaxParallelCalls the limit of low-priority calls
 */
record TestAgentCallConfig(int maxParallelCalls, int lowPriorityMaxParallelCalls) implements AgentCallConfig {

    TestAgentCallConfig(int maxParallelCalls) {
        this(maxParallelCalls, 1);
    }
}
