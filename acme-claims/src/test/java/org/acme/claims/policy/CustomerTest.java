package org.acme.claims.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class CustomerTest {

    private static final LocalDate SINCE = LocalDate.of(2014, 3, 1);

    private final Customer marie = new Customer("C-1001", "Marie", "Laurent", SINCE);

    @Test
    void toStringContainsNeitherFirstNorLastName() {
        assertThat(marie.toString()).doesNotContain("Marie").doesNotContain("Laurent");
    }

    @Test
    void toStringStillContainsTheCustomerId() {
        assertThat(marie.toString()).contains("C-1001");
    }

    @Test
    void accessorsAndEqualsBehaveAsBefore() {
        assertThat(marie.id()).isEqualTo("C-1001");
        assertThat(marie.firstName()).isEqualTo("Marie");
        assertThat(marie.lastName()).isEqualTo("Laurent");
        assertThat(marie.customerSince()).isEqualTo(SINCE);
        assertThat(marie).isEqualTo(new Customer("C-1001", "Marie", "Laurent", SINCE))
                .hasSameHashCodeAs(new Customer("C-1001", "Marie", "Laurent", SINCE))
                .isNotEqualTo(new Customer("C-1001", "Marie", "Other", SINCE));
    }
}
