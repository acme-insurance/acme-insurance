package org.acme.claims.policy;

import java.time.LocalDate;
import java.util.Objects;

/**
 * A cover of a policy and the date it started.
 *
 * @param name  the cover name, for example {@code COMPREHENSIVE}
 * @param since the date the cover started
 */
public record Coverage(String name, LocalDate since) {

    public Coverage {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(since, "since");
    }
}
