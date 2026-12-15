package org.acme.crm.retention;

import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.validator.BeanValidationConfigValidatorImpl;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetentionConfigValidationTest {

    private static SmallRyeConfig configWith(String... pairs) {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder()
                .withMapping(RetentionConfig.class)
                .withValidateUnknown(false)
                .addDefaultInterceptors()
                .withValidator(new BeanValidationConfigValidatorImpl());
        for (int i = 0; i < pairs.length; i += 2) {
            builder.withDefaultValue(pairs[i], pairs[i + 1]);
        }
        return builder.build();
    }

    @Test
    void ac1_pageSizeZeroFailsAndNamesTheProperty() {
        assertThatThrownBy(() -> configWith("acme.crm.retention-tasks.page-size", "0"))
                .hasMessageContaining("acme.crm.retention-tasks.page-size");
    }

    @Test
    void ac2_negativePageSizeFailsAndNamesTheProperty() {
        assertThatThrownBy(() -> configWith("acme.crm.retention-tasks.page-size", "-5"))
                .hasMessageContaining("acme.crm.retention-tasks.page-size");
    }

    @Test
    void ac3_pageSizeDefaultsTo100() {
        SmallRyeConfig config = configWith();

        assertThat(config.getConfigMapping(RetentionConfig.class).retentionTasks().pageSize()).isEqualTo(100);
    }
}
