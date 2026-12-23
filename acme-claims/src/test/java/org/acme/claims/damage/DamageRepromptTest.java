package org.acme.claims.damage;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.ShortLlmTimeoutProfile;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The damage agent asks the model a second time when the first answer is unusable.
 */
@QuarkusTest
@TestProfile(ShortLlmTimeoutProfile.class)
class DamageRepromptTest {

    private static final UUID CLAIM = UUID.randomUUID();

    private static final String DESCRIPTION = "Hail storm on 12 June damaged the roof, the hood and the windscreen.";

    private static final String HAIL = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],"consistentWithDescription":true,
             "rationale":"Many small round dents on horizontal surfaces."}
            """;

    private static final String WRAPPED = """
            {"type":"object","properties":{"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof"],
             "consistentWithDescription":true,"rationale":"Many small round dents."}}
            """;

    @Inject
    DamageAssessor assessor;

    @Inject
    StubChatModel model;

    @AfterEach
    void resetModel() {
        model.reset();
    }

    private static List<Document> photos() {
        List<Document> photos = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            photos.add(new Document("DOC-IMG-" + i, "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) i}));
        }
        return photos;
    }

    private void answers(String first, String second) {
        AtomicInteger calls = new AtomicInteger();
        model.answerWith(() -> calls.incrementAndGet() == 1 ? first : second);
    }

    @Test
    void ac2AFirstAnswerThatIsNotJsonIsFollowedByASecondRequest() {
        answers("The photos show hail damage.", HAIL);

        DamageAssessment result = assessor.assess(CLAIM, DESCRIPTION, photos());

        assertThat(model.requests()).hasSize(2);
        assertThat(result.damageType()).isEqualTo(DamageType.HAIL);
        assertThat(result.rationale()).isEqualTo("Many small round dents on horizontal surfaces.");
    }

    @Test
    void ac2AFirstAnswerWrappedInTheSchemaIsFollowedByASecondRequest() {
        answers(WRAPPED, HAIL);

        DamageAssessment result = assessor.assess(CLAIM, DESCRIPTION, photos());

        assertThat(model.requests()).hasSize(2);
        assertThat(result.severity()).isEqualTo(Severity.MODERATE);
    }

    @Test
    void ac2AFirstAnswerWithoutValidFieldsIsFollowedByASecondRequest() {
        answers(HAIL.replace("\"consistentWithDescription\":true,", ""), HAIL);

        DamageAssessment result = assessor.assess(CLAIM, DESCRIPTION, photos());

        assertThat(model.requests()).hasSize(2);
        assertThat(result.consistentWithDescription()).isTrue();
    }

    @Test
    void ac3TwoUnusableAnswersCallTheModelTwiceAndFailWithoutAThirdCall() {
        answers("not json", WRAPPED);

        assertThatThrownBy(() -> assessor.assess(CLAIM, DESCRIPTION, photos()))
                .isInstanceOf(DamageAssessmentException.class);

        assertThat(model.requests()).hasSize(2);
    }

    @Test
    void ac3TheSecondRequestStillHoldsAllThePhotosAndTheDescription() {
        answers("not json", WRAPPED);

        assertThatThrownBy(() -> assessor.assess(CLAIM, DESCRIPTION, photos()))
                .isInstanceOf(DamageAssessmentException.class);

        ChatRequest second = model.requests().getLast();
        List<UserMessage> users = second.messages().stream().filter(UserMessage.class::isInstance)
                .map(UserMessage.class::cast).toList();
        assertThat(users).anySatisfy(message -> {
            assertThat(message.contents()).filteredOn(ImageContent.class::isInstance).hasSize(3);
            assertThat(message.contents()).filteredOn(TextContent.class::isInstance)
                    .anyMatch(content -> ((TextContent) content).text().contains(DESCRIPTION));
        });
    }

    @Test
    void ac4TheSystemMessageSaysWhatToAnswerWhenThePhotosShowNoDamage() {
        model.answerWith(() -> HAIL);

        assessor.assess(CLAIM, DESCRIPTION, photos());

        String system = model.requests().getFirst().messages().stream().filter(SystemMessage.class::isInstance)
                .map(message -> ((SystemMessage) message).text()).findFirst().orElseThrow();
        assertThat(system).contains("show no damage").contains("UNKNOWN").contains("MINOR")
                .containsIgnoringCase("rationale");
    }
}
