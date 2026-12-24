package org.acme.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Starts only the PostgreSQL service of the Compose stack and reads the Policy database, {@code acme_policy}.
 */
class PolicyDatabaseTest {

    private static final String DATABASE = "acme_policy";

    @BeforeAll
    static void start() {
        ComposeStack.removeVolumes();
        ComposeStack.upServices("postgres");
    }

    @AfterAll
    static void stop() {
        ComposeStack.down(PolicyDatabaseTest.class);
    }

    /**
     * AC1.
     */
    @Test
    void holdsMariesCustomerPolicyAndCoverages() {
        assertThat(ComposeStack.query(DATABASE,
                "SELECT id, first_name, last_name, customer_since FROM customers WHERE id = 'C-1001'"))
                .containsExactly("C-1001|Marie|Laurent|2014-03-01");
        assertThat(ComposeStack.query(DATABASE,
                "SELECT number, customer_id, type, region, start_date, end_date, deductible, \"limit\" "
                        + "FROM policies WHERE number = 'CAR-2024-0042'"))
                .containsExactly("CAR-2024-0042|C-1001|CAR|FR-69|2024-05-01|2027-04-30|300|18000");
        assertThat(ComposeStack.query(DATABASE,
                "SELECT name, since FROM coverages WHERE policy_number = 'CAR-2024-0042' ORDER BY name"))
                .containsExactly("COMPREHENSIVE|2026-10-30", "THIRD_PARTY|2024-05-01");
        assertThat(ComposeStack.query(DATABASE, "SELECT number FROM policies ORDER BY number"))
                .containsExactly("CAR-2024-0042", "HOME-2019-0117", "LIFE-2016-0008");
        assertThat(ComposeStack.query(DATABASE,
                "SELECT medical_notes FROM policies WHERE number = 'LIFE-2016-0008'"))
                .containsExactly("TEST DATA: treated hypertension, non-smoker");
    }

    /**
     * AC2.
     */
    @Test
    void walLevelIsLogical() {
        assertThat(ComposeStack.query(DATABASE, "SHOW wal_level")).containsExactly("logical");
    }

    /**
     * AC3.
     */
    @Test
    void aSecondStartOnTheSameVolumeDoesNotSeedAgain() {
        ComposeStack.downKeepingVolumes();
        ComposeStack.upServices("postgres");

        assertThat(ComposeStack.query(DATABASE, "SELECT count(*) FROM customers")).isEqualTo(List.of("1"));
        assertThat(ComposeStack.query(DATABASE, "SELECT count(*) FROM policies")).isEqualTo(List.of("3"));
        assertThat(ComposeStack.query(DATABASE, "SELECT count(*) FROM coverages")).isEqualTo(List.of("6"));
    }
}
