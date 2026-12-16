package org.acme.crm.retention;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared assertion for the page size startup tests.
 */
final class RetentionPageSizeStartupSupport {

    private RetentionPageSizeStartupSupport() {
    }

    /**
     * Checks that a startup failure names the page size property somewhere in its cause chain.
     *
     * @param failure the startup failure
     */
    static void assertNamesPageSize(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        for (Throwable t = failure; t != null; t = t.getCause()) {
            messages.append(t.getMessage()).append('\n');
        }
        assertThat(messages.toString()).contains("acme.crm.retention-tasks.page-size");
    }
}
