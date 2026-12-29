package org.acme.pricing.risk;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import javax.sql.DataSource;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;

/**
 * Ties the size limit of the model answer to the column the answer is stored in.
 */
@QuarkusTest
class RiskAnswerSizeTest {

    @Inject
    DataSource dataSource;

    @Test
    void ac1RationaleLimitEqualsTheColumnLength() throws Exception {
        int max = RiskAssessment.class.getMethod("rationale").getAnnotation(Size.class).max();

        assertThat(max).isEqualTo(columnLength("risk", "rationale"));
    }

    private int columnLength(String table, String column) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("""
                        select character_maximum_length from information_schema.columns
                        where table_name = ? and column_name = ?""")) {
            statement.setString(1, table);
            statement.setString(2, column);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).as("column %s.%s", table, column).isTrue();
                return rows.getInt(1);
            }
        }
    }
}
