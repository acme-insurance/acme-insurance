package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The ripple screen asks Pricing for the exposure of a region, and {@code ClaimResponse} has no region: the console
 * keeps it in a preset of its own.
 */
class MarieRipplePresetTest {

    private static final Path PRESET = Path.of("src/main/resources/web/app/presets/marie-ripple.json");

    @Test
    void holdsTheRegionOfMarie() throws IOException {
        String preset = Files.readString(PRESET);

        assertThat(preset).containsPattern("\"region\"\\s*:\\s*\"FR-69\"");
    }
}
