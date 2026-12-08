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
    void findsTheStageObjectWhenProseFollowsIt() {
        var text = """
                Writing up the verdict now.
                ```json
                {"stage":"review","pr":35,"criteria":[{"id":"AC1","met":true}],"comments":[{"body":"a { brace"}]}
                ```
                On `tests_first`: the first commit {d5009d1} also holds the pom changes.
                """;
        assertThat(Json.lastObject(text)).hasValueSatisfying(node -> {
            assertThat(node.path("pr").asInt()).isEqualTo(35);
            assertThat(node.path("criteria")).hasSize(1);
        });
    }

    @Test
    void takesTheLastStageObject() {
        var text = "Example: {\"stage\":\"review\",\"pr\":1}\nResult: {\"stage\":\"review\",\"pr\":2}\nDone.";
        assertThat(Json.lastObject(text)).hasValueSatisfying(node -> assertThat(node.path("pr").asInt()).isEqualTo(2));
    }

    @Test
    void ignoresObjectsWithoutAStage() {
        assertThat(Json.lastObject("{\"a\":1}\nDone.")).isEmpty();
    }

    @Test
    void emptyWithoutJson() {
        assertThat(Json.lastObject("I could not finish.")).isEmpty();
        assertThat(Json.lastObject("")).isEmpty();
    }
}
