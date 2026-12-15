package org.acme.claims.assessment;

import java.util.HashMap;
import java.util.Map;

/**
 * The recovery profile with a batch size of two claims.
 */
public class RecoveryBatchProfile extends RegisteredClaimProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        Map<String, String> overrides = new HashMap<>(super.getConfigOverrides());
        overrides.put("acme.claims.recovery-batch-size", "2");
        return overrides;
    }
}
