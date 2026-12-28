package org.acme.schema;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the indexes of a table from the database metadata. Shared by the schema tests of the applications.
 */
public final class IndexedColumns {

    private IndexedColumns() {
    }

    /**
     * Lists the first column of every index of a table.
     *
     * @param dataSource the database to read
     * @param table the table name
     * @return the first column of each index, in lower case, empty when the table has no index
     */
    public static List<String> firstColumns(DataSource dataSource, String table) {
        List<String> columns = new ArrayList<>();
        try (var connection = dataSource.getConnection();
                var indexes = connection.getMetaData().getIndexInfo(null, null, table, false, false)) {
            while (indexes.next()) {
                String column = indexes.getString("COLUMN_NAME");
                if (indexes.getShort("ORDINAL_POSITION") == 1 && column != null) {
                    columns.add(column.toLowerCase());
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot read the indexes of " + table, e);
        }
        return columns;
    }
}
