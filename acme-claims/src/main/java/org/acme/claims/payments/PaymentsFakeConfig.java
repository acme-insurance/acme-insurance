package org.acme.claims.payments;

import io.smallrye.config.ConfigMapping;
import java.util.List;
import java.util.Optional;

/**
 * Configuration of the fake Payments service.
 */
@ConfigMapping(prefix = "acme.payments.fake")
public interface PaymentsFakeConfig {

    /**
     * Policy numbers whose payments the fake bank rejects with {@code INVALID_IBAN}. Empty by default.
     */
    Optional<List<String>> invalidIbanPolicies();
}
