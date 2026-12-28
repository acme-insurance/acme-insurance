package org.acme.claims.schema;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;

/**
 * Starts on a database created before the indexes existed, with rows, and the prod schema strategy.
 */
public class LegacySchemaProfile implements QuarkusTestProfile {

    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of(
                "quarkus.hibernate-orm.schema-management.strategy", "update",
                "quarkus.datasource.devservices.init-script-path", "schema/legacy-schema.sql");
    }
}
