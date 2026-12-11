package org.acme.claims;

import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.validator.BeanValidationConfigValidatorImpl;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the default and the validation of {@link AdjusterQueueConfig} and where it is used.
 */
@QuarkusTest
class AdjusterQueueConfigTest {

    @Inject
    AdjusterQueueConfig config;

    @Test
    void pageSizeDefaultsToTwenty() {
        assertThat(config.adjusterPageSize()).isEqualTo(20);
    }

    @Test
    void pageSizeBelowOneFailsValidationAndNamesTheProperty() {
        for (var value : List.of("0", "-5")) {
            assertThatThrownBy(() -> new SmallRyeConfigBuilder()
                    .withValidator(new BeanValidationConfigValidatorImpl())
                    .withSources(new PropertiesConfigSource(Map.of("acme.claims.adjuster-page-size", value), "test", 100))
                    .withMapping(AdjusterQueueConfig.class)
                    .build()).hasMessageContaining("acme.claims.adjuster-page-size");
        }
    }

    @Test
    void serviceDoesNotImportFromTheRoutingPackageAndKeepsImportsSorted() throws IOException {
        List<String> imports = Files.readAllLines(Path.of("src/main/java/org/acme/claims/PersistentClaimService.java"))
                .stream().filter(line -> line.startsWith("import ") && !line.startsWith("import static"))
                .map(line -> line.substring("import ".length(), line.length() - 1)).toList();
        assertThat(imports).noneMatch(i -> i.startsWith("org.acme.claims.routing."));
        assertThat(imports.stream().filter(i -> i.startsWith("org.acme.")).toList()).isSorted();
    }

    @Test
    void fraudLevelOfTheAdjusterResponseIsNotConvertedThroughAString() throws IOException {
        String source = Files.readString(Path.of("src/main/java/org/acme/claims/PersistentClaimService.java"));
        assertThat(source).doesNotContain("fraud().level().name()").doesNotContain("String.valueOf");
    }
}
