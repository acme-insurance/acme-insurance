package org.acme.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Checks the contrast of the colour tokens and the finish layers of hadronic.css.
 */
class HadronicCssTest {

    private static final Path CSS = Path.of("src/main/resources/web/app/hadronic.css");
    private static final Map<String, String> LAYERS = Map.of("grain", "body::before", "vignette", "body::after");
    private static final String MOTION_QUERY = "@media (prefers-reduced-motion: no-preference)";

    @Test
    void textColoursReachTheirContrastOnBothBackgrounds() throws IOException {
        String css = Files.readString(CSS);
        for (String background : new String[] {"--bg", "--bg-panel"}) {
            for (String body : new String[] {"--ink", "--ink-body", "--ink-dim"}) {
                assertThat(contrast(token(css, body), token(css, background)))
                        .as("%s on %s", body, background).isGreaterThanOrEqualTo(4.5);
            }
            assertThat(contrast(token(css, "--ink-faint"), token(css, background)))
                    .as("--ink-faint on %s", background).isGreaterThanOrEqualTo(3.0);
        }
    }

    @Test
    void grainAndVignetteLetClicksThrough() throws IOException {
        String css = Files.readString(CSS);
        for (String layer : LAYERS.keySet()) {
            assertLayerLetsClicksThrough(css, layer);
        }
    }

    @Test
    void layerRulesAreFoundWithoutTheirComments() throws IOException {
        String css = Files.readString(CSS).replaceAll("/\\*.*?\\*/", "");
        assertThat(css).doesNotContain("grain layer").doesNotContain("vignette layer");
        for (String layer : LAYERS.keySet()) {
            assertLayerLetsClicksThrough(css, layer);
        }
    }

    @Test
    void aLayerWithoutPointerEventsNoneFailsAndNamesTheLayer() {
        String css = "body::before { z-index: 1000; }\nbody::after { pointer-events: none; }";
        assertThatThrownBy(() -> assertLayerLetsClicksThrough(css, "grain"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("grain layer");
        assertLayerLetsClicksThrough(css, "vignette");
    }

    /**
     * Finds the rule of a layer by its own selector and checks that it has pointer-events: none.
     */
    private static void assertLayerLetsClicksThrough(String css, String layer) {
        String selector = LAYERS.get(layer);
        Matcher rule = Pattern.compile("(?:^|[};])\\s*" + Pattern.quote(selector) + "\\s*\\{([^}]*)\\}").matcher(css.replaceAll("(?s)/\\*.*?\\*/", ""));
        assertThat(rule.find()).as("a rule for the %s layer (selector %s)", layer, selector).isTrue();
        assertThat(rule.group(1)).as("%s layer", layer).containsPattern("pointer-events:\\s*none");
    }

    @Test
    void everyAnimationIsInsideTheNoPreferenceMotionQuery() throws IOException {
        String css = Files.readString(CSS);
        String outside = css;
        int start;
        while ((start = outside.indexOf(MOTION_QUERY)) >= 0) {
            int depth = 0;
            int end = outside.indexOf('{', start);
            for (int i = end; i < outside.length(); i++) {
                char c = outside.charAt(i);
                if (c == '{') {
                    depth++;
                } else if (c == '}' && --depth == 0) {
                    end = i;
                    break;
                }
            }
            outside = outside.substring(0, start) + outside.substring(end + 1);
        }
        assertThat(css).as("the motion query").contains(MOTION_QUERY);
        assertThat(outside).doesNotContain("animation").doesNotContain("@keyframes");
    }

    private static double[] token(String css, String name) {
        Matcher m = Pattern.compile(Pattern.quote(name) + ":\\s*#([0-9a-fA-F]{6})").matcher(css);
        assertThat(m.find()).as("token %s", name).isTrue();
        int rgb = Integer.parseInt(m.group(1), 16);
        return new double[] {(rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0};
    }

    private static double luminance(double[] c) {
        double[] l = new double[3];
        for (int i = 0; i < 3; i++) {
            l[i] = c[i] <= 0.03928 ? c[i] / 12.92 : Math.pow((c[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * l[0] + 0.7152 * l[1] + 0.0722 * l[2];
    }

    private static double contrast(double[] a, double[] b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }
}
