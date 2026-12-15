package org.acme.crm.retention;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import jakarta.validation.constraints.Min;

/**
 * Configuration of the retention tasks.
 */
@ConfigMapping(prefix = "acme.crm")
public interface RetentionConfig {

    /**
     * Minimum number of active policies a customer needs for a rejected claim to create a retention task.
     */
    @WithDefault("2")
    int retentionMinPolicies();

    /**
     * Settings of the retention task list.
     *
     * @return the list settings
     */
    RetentionTasks retentionTasks();

    /**
     * Settings of the retention task list.
     */
    interface RetentionTasks {

        /**
         * Maximum number of tasks returned by the list of open retention tasks.
         */
        @WithDefault("100")
        @Min(1)
        int pageSize();
    }
}
