package org.acme.claims.schema;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the check that Hibernate does at startup with {@code schema-management.strategy=validate}, on a table that
 * lacks a column of its entity.
 */
@QuarkusTest
class MissingColumnValidationTest {

    @Inject
    DataSource dataSource;

    @Inject
    SessionFactory sessionFactory;

    @Test
    void ac3HibernateValidatesTheSchemaAtStartup() {
        assertThat(sessionFactory.getProperties())
                .containsEntry("jakarta.persistence.schema-generation.database.action", "validate");
    }

    @Test
    void ac3ValidationFailsNamingAColumnThatNoMigrationCreates() throws SQLException {
        sessionFactory.getSchemaManager().validateMappedObjects();

        execute("alter table payment drop column rejectionreason");
        try {
            assertThatThrownBy(() -> sessionFactory.getSchemaManager().validateMappedObjects())
                    .hasMessageContaining("rejectionReason");
        } finally {
            execute("alter table payment add column rejectionreason varchar(32) "
                    + "check (rejectionreason in ('INVALID_IBAN'))");
        }
        sessionFactory.getSchemaManager().validateMappedObjects();
    }

    private void execute(String sql) throws SQLException {
        try (var c = dataSource.getConnection(); var st = c.createStatement()) {
            st.execute(sql);
        }
    }
}
