package org.acme.redaction;

import java.util.List;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.GuardrailResult;
import dev.langchain4j.guardrail.InputGuardrailResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of {@link RedactionGuardrail}, without a chat model.
 */
class RedactionGuardrailTest {

    private static RedactionGuardrail guardrail(String... terms) {
        return new RedactionGuardrail(new TermRedactionService(() -> List.of(terms)));
    }

    private static String rewritten(RedactionGuardrail guardrail, String text) {
        InputGuardrailResult result = guardrail.validate(UserMessage.from(text));
        assertThat(result.result()).isIn(GuardrailResult.Result.SUCCESS, GuardrailResult.Result.SUCCESS_WITH_RESULT);
        return result.successfulText() == null ? text : result.successfulText();
    }

    @Test
    void ac4ReplacesAHealthTermAndKeepsTheRest() {
        assertThat(rewritten(guardrail("neck"), "Hail hit the car and I hurt my neck."))
                .isEqualTo("Hail hit the car and I hurt my [redacted-1].");
    }

    @Test
    void ac4MatchesUpperCase() {
        assertThat(rewritten(guardrail("neck"), "MY NECK HURTS")).isEqualTo("MY [redacted-1] HURTS");
    }

    @Test
    void ac4MatchesATermInsideALongerSentence() {
        assertThat(rewritten(guardrail("whiplash", "hospital"),
                "On the way home from work, in the rain, I got Whiplash and went to the hospital at night."))
                .isEqualTo("On the way home from work, in the rain, I got [redacted-1] and went to the [redacted-2] at night.");
    }

    @Test
    void ac4ReplacesEveryOccurrenceAndMultiWordTerms() {
        assertThat(rewritten(guardrail("back pain", "pain"), "Back pain, then more pain."))
                .isEqualTo("[redacted-1], then more [redacted-2].");
    }

    @Test
    void ac4DoesNotTouchAWordThatOnlyContainsATerm() {
        assertThat(rewritten(guardrail("pain"), "The painting on the door is scratched."))
                .isEqualTo("The painting on the door is scratched.");
    }

    @Test
    void ac4LeavesATextWithoutHealthTermUnchanged() {
        assertThat(rewritten(guardrail("neck"), "Hail damaged the roof and the hood."))
                .isEqualTo("Hail damaged the roof and the hood.");
    }

    @Test
    void ac4TreatsTermCharactersLiterally() {
        assertThat(rewritten(guardrail("a.b"), "axb and a.b")).isEqualTo("axb and [redacted-1]");
    }

    @Test
    void ac4WorksWithAnEmptyTermList() {
        assertThat(rewritten(guardrail(), "I hurt my neck")).isEqualTo("I hurt my neck");
    }
}
