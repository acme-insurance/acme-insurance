package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Colours and fonts live in hadronic.css. Components read the custom properties only.
 */
class NoStyleInComponentsTest {

    private static final Path APP = Path.of("src/main/resources/web/app");
    private static final Pattern HEX_COLOUR = Pattern.compile("#[0-9a-fA-F]{3,8}\\b");
    private static final List<String> FONT_FAMILIES = List.of("Fraunces", "Instrument Sans", "IBM Plex Mono");

    @Test
    void noComponentHoldsAHexColourOrAFontFamilyName() throws IOException {
        List<Path> scripts;
        try (Stream<Path> files = Files.walk(APP)) {
            scripts = files.filter(f -> f.toString().endsWith(".js")).toList();
        }
        assertThat(scripts).as("component files under web/app").isNotEmpty();

        for (Path script : scripts) {
            String source = Files.readString(script);
            assertThat(HEX_COLOUR.matcher(source).find()).as("hex colour in %s", script).isFalse();
            for (String family : FONT_FAMILIES) {
                assertThat(source).as("font family in %s", script).doesNotContainIgnoringCase(family);
            }
        }
    }
}
