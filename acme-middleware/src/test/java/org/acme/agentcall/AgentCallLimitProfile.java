package org.acme.agentcall;

import java.util.Map;

import io.quarkus.test.junit.QuarkusTestProfile;

/**
 * Two agent calls at the same time, and a Fault Tolerance timeout that a blocked stub model does not reach.
 */
public class AgentCallLimitProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("acme.agents.max-parallel-calls", "2", "acme.agents.low-priority-max-parallel-calls", "1",
                "quarkus.fault-tolerance.global.timeout.value", "60");
    }
}
