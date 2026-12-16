package org.acme.crm.retention;

import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Checks that Quarkus refuses to start with page size -5.
 */
class RetentionPageSizeNegativeStartupTest {

    @RegisterExtension
    static final QuarkusExtensionTest TEST = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClass(RetentionConfig.class))
            .overrideConfigKey("acme.crm.retention-tasks.page-size", "-5")
            .assertException(RetentionPageSizeStartupSupport::assertNamesPageSize);

    @Test
    void ac2_negativePageSizeFailsStartup() {
    }
}
