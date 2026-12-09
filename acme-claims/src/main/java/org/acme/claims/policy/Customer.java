package org.acme.claims.policy;

import java.time.LocalDate;
import java.util.Objects;

/**
 * A policyholder, as known by the policy administration system.
 *
 * @param id            the customer id
 * @param firstName     the first name
 * @param lastName      the last name
 * @param customerSince the date the customer signed their first contract
 */
public record Customer(String id, String firstName, String lastName, LocalDate customerSince) {

    public Customer {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(firstName, "firstName");
        Objects.requireNonNull(lastName, "lastName");
        Objects.requireNonNull(customerSince, "customerSince");
    }

    /**
     * Redacts the first and last names, which are personal data.
     */
    @Override
    public String toString() {
        return "Customer[id=" + id + ", firstName=[REDACTED], lastName=[REDACTED], customerSince=" + customerSince
                + "]";
    }
}
