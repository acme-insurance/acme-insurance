package org.acme.crm.schema;

import io.quarkus.test.QuarkusExtensionTest;
import org.acme.crm.InteractionEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import static org.assertj.core.api.Assertions.assertThat;

class MissingColumnStartupTest {

    /**
     * The extra location holds a script that drops the column {@code outcome}, so the migrations no longer create a
     * column that {@link InteractionEntity} maps.
     */
    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClass(InteractionEntity.class))
            .overrideConfigKey("quarkus.flyway.locations",
                    "classpath:db/migration,classpath:db/middleware,classpath:db/missing-column")
            .assertException(e -> {
                StringBuilder messages = new StringBuilder();
                for (Throwable t = e; t != null; t = t.getCause()) {
                    messages.append(t.getMessage()).append('\n');
                }
                assertThat(messages.toString()).contains("outcome");
            });

    @Test
    void ac3StartupFailsNamingTheColumnNoMigrationCreates() {
        // The assertion is in assertException: the application must not start.
    }
}
