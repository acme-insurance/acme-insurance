package org.acme.crm.offer;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.lang.reflect.RecordComponent;

import javax.sql.DataSource;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;

/**
 * Ties the size limits of the model answer to the columns the answer is stored in.
 */
@QuarkusTest
class HailOfferSizeTest {

    @Inject
    DataSource dataSource;

    @Test
    void ac2TextLimitEqualsTheColumnLength() throws Exception {
        assertThat(limit("text")).isEqualTo(columnLength("hail_offer", "text"));
    }

    @Test
    void ac2RationaleLimitEqualsTheColumnLength() throws Exception {
        assertThat(limit("rationale")).isEqualTo(columnLength("hail_offer", "rationale"));
    }

    private static int limit(String component) throws NoSuchFieldException {
        for (RecordComponent c : HailOffer.class.getRecordComponents()) {
            if (c.getName().equals(component)) {
                return c.getAccessor().getAnnotation(Size.class).max();
            }
        }
        throw new NoSuchFieldException(component);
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
