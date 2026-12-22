package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks that the animations of the Lit components respect the reduced-motion preference.
 */
class ComponentAnimationTest {

    private static final Path APP = Path.of("src/main/resources/web/app");

    @Test
    void everyComponentAnimationIsInsideTheNoPreferenceMotionQuery() throws IOException {
        assertNoAnimationOutside(APP);
        assertThat(Files.readString(APP.resolve("acme-claim-timeline.js")))
                .as("the pulse stays in the query").contains(MotionQueryCheck.MOTION_QUERY);
    }

    @Test
    void theLoopFailureNamesTheComponentFile(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("acme-good.js"), MotionQueryCheck.MOTION_QUERY + " { .a { animation: x 1s; } }");
        Files.writeString(dir.resolve("acme-bad.js"), ".a { animation: x 1s; }");
        assertThatThrownBy(() -> ComponentAnimationTest.assertNoAnimationOutside(dir))
                .isInstanceOf(AssertionError.class).hasMessageContaining("acme-bad.js");
    }

    @Test
    void keyframesOutsideTheQueryAreFound() {
        assertThat(MotionQueryCheck.hasAnimationOutsideMotionQuery("@keyframes glow { from { opacity: 0; } }")).isTrue();
    }

    @Test
    void keyframesInsideTheQueryAreAllowed() {
        assertThat(MotionQueryCheck.hasAnimationOutsideMotionQuery(
                MotionQueryCheck.MOTION_QUERY + " { @keyframes glow { from { opacity: 0; } } }")).isFalse();
    }

    @Test
    void anAnimationOutsideTheQueryIsFound() {
        String style = ".dot { animation: glow 1s; } " + MotionQueryCheck.MOTION_QUERY
                + " { .dot { animation: glow 1s; } @keyframes glow { from { opacity: 0; } } }";
        assertThat(MotionQueryCheck.hasAnimationOutsideMotionQuery(style)).isTrue();
        assertThat(MotionQueryCheck.hasAnimationOutsideMotionQuery(
                MotionQueryCheck.MOTION_QUERY + " { .dot { animation: glow 1s; } }")).isFalse();
    }

    @Test
    void theFailureNamesTheComponentFile() {
        assertThatThrownBy(() -> ComponentAnimationTest.assertNoAnimationOutside("acme-bad.js", ".a { animation: x 1s; }"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("acme-bad.js");
    }

    static void assertNoAnimationOutside(Path directory) throws IOException {
        List<Path> components;
        try (Stream<Path> files = Files.list(directory)) {
            components = files.filter(p -> p.getFileName().toString().endsWith(".js")).sorted().toList();
        }
        assertThat(components).as("component files").isNotEmpty();
        for (Path component : components) {
            assertNoAnimationOutside(component.getFileName().toString(), Files.readString(component));
        }
    }

    static void assertNoAnimationOutside(String fileName, String text) {
        assertThat(MotionQueryCheck.hasAnimationOutsideMotionQuery(text))
                .as("animation outside the motion query in %s", fileName).isFalse();
    }
}
