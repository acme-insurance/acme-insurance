package org.acme.sdlc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsonTest {

    @Test
    void findsTheFinalObjectAfterProse() {
        var text = """
                I checked {the rubric} and the spec.
                ```json
                {"stage":"triage","issue":12,"proposal":{"kind":"none","body":"a } inside"}}
                ```
                """;
        assertThat(Json.lastObject(text)).hasValueSatisfying(node -> {
            assertThat(node.path("issue").asInt()).isEqualTo(12);
            assertThat(node.path("proposal").path("body").asString()).isEqualTo("a } inside");
        });
    }

    @Test
    void ignoresTextAfterTheObjectOnlyWhenItIsAFence() {
        assertThat(Json.lastObject("{\"a\":1}\nDone.")).isEmpty();
    }

    @Test
    void emptyWithoutJson() {
        assertThat(Json.lastObject("I could not finish.")).isEmpty();
        assertThat(Json.lastObject("")).isEmpty();
    }
}
