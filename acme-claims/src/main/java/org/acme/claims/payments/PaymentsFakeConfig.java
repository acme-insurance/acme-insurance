package org.acme.claims.payments;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.util.List;

/**
 * Configuration of the fake Payments service.
 */
@ConfigMapping(prefix = "acme.payments.fake")
public interface PaymentsFakeConfig {

    /**
     * Policy numbers whose payments the fake bank rejects with {@code INVALID_IBAN}. Empty by default.
     */
    @WithDefault("")
    List<String> invalidIbanPolicies();
}
