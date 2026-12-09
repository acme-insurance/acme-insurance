package org.acme.claims.damage;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.LlmConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmDamageAssessorTest {

    private static final String DESCRIPTION = "Hail storm on 12 June damaged the roof, the hood and the windscreen.";

    private static final String HAIL = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,
             "rationale":"Many small round dents on horizontal surfaces and a cracked windscreen."}
            """;

    private final List<ChatRequest> requests = new CopyOnWriteArrayList<>();

    private DamageAssessor assessor(Supplier<String> answer) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                requests.add(request);
                return ChatResponse.builder().aiMessage(AiMessage.from(answer.get())).build();
            }
        };
        LlmConfig config = () -> Duration.ofMillis(300);
        return new LlmDamageAssessor(model, config);
    }

    private static List<Document> photos(int count) {
        List<Document> photos = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            photos.add(new Document("DOC-IMG-" + i, "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) i}));
        }
        return photos;
    }

    @Test
    void assessesMariesHailDamage() {
        DamageAssessment result = assessor(() -> HAIL).assess(DESCRIPTION, photos(3));

        assertThat(result.damageType()).isEqualTo(DamageType.HAIL);
        assertThat(result.severity()).isEqualTo(Severity.MODERATE);
        assertThat(result.affectedParts()).containsExactly("roof", "hood", "windscreen");
        assertThat(result.consistentWithDescription()).isTrue();
        assertThat(result.rationale()).isNotBlank();
    }

    @Test
    void sendsTheDescriptionAndTheThreeImagesInOneRequest() {
        assessor(() -> HAIL).assess(DESCRIPTION, photos(3));

        assertThat(requests).hasSize(1);
        assertThat(requests.getFirst().messages()).filteredOn(UserMessage.class::isInstance).hasSize(1);
        UserMessage message = (UserMessage) requests.getFirst().messages().stream()
                .filter(UserMessage.class::isInstance).findFirst().orElseThrow();
        assertThat(message.contents()).filteredOn(ImageContent.class::isInstance).hasSize(3);
        assertThat(message.contents()).filteredOn(TextContent.class::isInstance)
                .anyMatch(content -> ((TextContent) content).text().contains(DESCRIPTION));
    }

    @Test
    void rejectsMoreThanFivePhotosWithoutCallingTheModel() {
        DamageAssessor assessor = assessor(() -> HAIL);

        assertThatThrownBy(() -> assessor.assess(DESCRIPTION, photos(6))).isInstanceOf(IllegalArgumentException.class);
        assertThat(requests).isEmpty();
    }

    @Test
    void acceptsFivePhotos() {
        assertThat(assessor(() -> HAIL).assess(DESCRIPTION, photos(5)).damageType()).isEqualTo(DamageType.HAIL);
    }

    @Test
    void rejectsADocumentThatIsNotAJpegOrPngImageWithoutCallingTheModel() {
        DamageAssessor assessor = assessor(() -> HAIL);
        List<Document> photos = photos(2);
        photos.add(new Document("DOC-EST-1001", "text/plain", "estimate".getBytes()));

        assertThatThrownBy(() -> assessor.assess(DESCRIPTION, photos)).isInstanceOf(IllegalArgumentException.class);
        assertThat(requests).isEmpty();
    }

    @Test
    void acceptsPngPhotos() {
        List<Document> photos = List.of(new Document("DOC-IMG-9", "image/png", new byte[] {1, 2, 3}));

        assertThat(assessor(() -> HAIL).assess(DESCRIPTION, photos).damageType()).isEqualTo(DamageType.HAIL);
    }

    @Test
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        DamageAssessor slow = assessor(() -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return HAIL;
        });

        assertThatThrownBy(() -> slow.assess(DESCRIPTION, photos(3))).isInstanceOf(DamageAssessmentException.class);
    }

    @Test
    void failsWhenTheAnswerCannotBeMapped() {
        assertThatThrownBy(() -> assessor(() -> "I cannot see these photos").assess(DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }

    @Test
    void failsWhenTheDamageTypeIsNotOneOfTheKnownValues() {
        String answer = HAIL.replace("HAIL", "METEORITE");

        assertThatThrownBy(() -> assessor(() -> answer).assess(DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }
}
