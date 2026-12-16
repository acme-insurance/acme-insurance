package org.acme.crm.retention;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Checks that a startup-failure test whose name does not start with RetentionPageSize
 * runs in the startup-failure-tests execution.
 */
class InvalidRetentionPageSizeStartupTest {

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClass(RetentionConfig.class))
            .overrideConfigKey("acme.crm.retention-tasks.page-size", "0")
            .assertException(RetentionPageSizeStartupSupport::assertNamesPageSize);

    @Test
    void ac1_anyStartupTestNameRunsInStartupExecution() {
    }
}
