package org.acme.claims.payments;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ListenerTimeoutProfileTest {

    @Test
    void overridesAreTheInvalidIbanOnesPlusTheListenerTimeout() {
        Map<String, String> expected = new HashMap<>(new InvalidIbanProfile().getConfigOverrides());
        expected.put("acme.claims.payments.listener-timeout", "1s");

        assertThat(new ListenerTimeoutProfile().getConfigOverrides()).isEqualTo(expected);
    }
}
