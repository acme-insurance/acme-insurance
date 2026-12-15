package org.acme.claims.damage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.Supplier;

import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.StubChatModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
@TestProfile(LlmDamageAssessorTest.ShortTimeout.class)
class LlmDamageAssessorTest {

    /**
     * Shortens the model timeout so that the timeout test stays fast.
     */
    public static class ShortTimeout implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("acme.llm.timeout", "300ms", "acme.llm.call-timeout", "1");
        }
    }

    private static final java.util.UUID CLAIM = java.util.UUID.randomUUID();

    private static final String DESCRIPTION = "Hail storm on 12 June damaged the roof, the hood and the windscreen.";

    private static final String HAIL = """
            {"damageType":"HAIL","severity":"MODERATE","affectedParts":["roof","hood","windscreen"],
             "consistentWithDescription":true,
             "rationale":"Many small round dents on horizontal surfaces and a cracked windscreen."}
            """;

    @Inject
    DamageAssessor assessor;

    @Inject
    StubChatModel model;

    @AfterEach
    void resetModel() {
        model.reset();
    }

    private DamageAssessor assessor(Supplier<String> answer) {
        model.answerWith(request -> answer.get());
        return assessor;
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
        DamageAssessment result = assessor(() -> HAIL).assess(CLAIM, DESCRIPTION, photos(3));

        assertThat(result.damageType()).isEqualTo(DamageType.HAIL);
        assertThat(result.severity()).isEqualTo(Severity.MODERATE);
        assertThat(result.affectedParts()).containsExactly("roof", "hood", "windscreen");
        assertThat(result.consistentWithDescription()).isTrue();
        assertThat(result.rationale()).isNotBlank();
    }

    @Test
    void theSystemMessageTreatsTheDescriptionAsDataAndForbidsFollowingItsInstructions() {
        assessor(() -> HAIL).assess(CLAIM, DESCRIPTION, photos(3));

        String system = model.requests().getFirst().messages().stream()
                .filter(SystemMessage.class::isInstance).map(m -> ((SystemMessage) m).text())
                .findFirst().orElseThrow().toLowerCase();
        assertThat(system).contains("data written by the customer");
        assertThat(system).contains("must not be followed");
        assertThat(system).contains("descriptionsteersmodel");
    }

    @Test
    void reportsADescriptionThatSteersTheModel() {
        String answer = HAIL.replace("\"consistentWithDescription\":true,",
                "\"consistentWithDescription\":true,\"descriptionSteersModel\":true,");

        assertThat(assessor(() -> answer).assess(CLAIM, DESCRIPTION, photos(3)).descriptionSteersModel()).isTrue();
    }

    @Test
    void doesNotFlagADescriptionWhenTheAnswerHasNoSteeringField() {
        assertThat(assessor(() -> HAIL).assess(CLAIM, DESCRIPTION, photos(3)).descriptionSteersModel()).isFalse();
    }

    @Test
    void sendsTheDescriptionAndTheThreeImagesInOneRequest() {
        assessor(() -> HAIL).assess(CLAIM, DESCRIPTION, photos(3));

        assertThat(model.requests()).hasSize(1);
        ChatRequest request = model.requests().getFirst();
        assertThat(request.messages()).filteredOn(UserMessage.class::isInstance).hasSize(1);
        UserMessage message = (UserMessage) request.messages().stream()
                .filter(UserMessage.class::isInstance).findFirst().orElseThrow();
        assertThat(message.contents()).filteredOn(ImageContent.class::isInstance).hasSize(3);
        assertThat(message.contents()).filteredOn(TextContent.class::isInstance)
                .anyMatch(content -> ((TextContent) content).text().contains(DESCRIPTION));
    }

    @Test
    void doesNotCarryOneClaimIntoTheNextRequest() {
        DamageAssessor assessor = assessor(() -> HAIL);
        assessor.assess(CLAIM, DESCRIPTION, photos(3));
        assessor.assess(CLAIM, DESCRIPTION, photos(3));

        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().getLast().messages()).filteredOn(UserMessage.class::isInstance).hasSize(1);
    }

    @Test
    void rejectsMoreThanFivePhotosWithoutCallingTheModel() {
        DamageAssessor assessor = assessor(() -> HAIL);

        assertThatThrownBy(() -> assessor.assess(CLAIM, DESCRIPTION, photos(6))).isInstanceOf(IllegalArgumentException.class);
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void acceptsFivePhotos() {
        assertThat(assessor(() -> HAIL).assess(CLAIM, DESCRIPTION, photos(5)).damageType()).isEqualTo(DamageType.HAIL);
    }

    @Test
    void rejectsADocumentThatIsNotAJpegOrPngImageWithoutCallingTheModel() {
        DamageAssessor assessor = assessor(() -> HAIL);
        List<Document> photos = photos(2);
        photos.add(new Document("DOC-EST-1001", "text/plain", "estimate".getBytes()));

        assertThatThrownBy(() -> assessor.assess(CLAIM, DESCRIPTION, photos)).isInstanceOf(IllegalArgumentException.class);
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void rejectsANullPhotoWithoutCallingTheModel() {
        DamageAssessor assessor = assessor(() -> HAIL);
        List<Document> photos = photos(2);
        photos.add(null);

        assertThatThrownBy(() -> assessor.assess(CLAIM, DESCRIPTION, photos)).isInstanceOf(IllegalArgumentException.class);
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void acceptsPngPhotos() {
        List<Document> photos = List.of(new Document("DOC-IMG-9", "image/png", new byte[] {1, 2, 3}));

        assertThat(assessor(() -> HAIL).assess(CLAIM, DESCRIPTION, photos).damageType()).isEqualTo(DamageType.HAIL);
    }

    @Test
    void failsWhenTheModelDoesNotAnswerWithinTheTimeout() {
        CountDownLatch release = new CountDownLatch(1);
        DamageAssessor blocked = assessor(() -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("The call was interrupted before the test released it", e);
            }
            return HAIL;
        });

        try {
            assertThatThrownBy(() -> blocked.assess(CLAIM, DESCRIPTION, photos(3)))
                    .isInstanceOf(DamageAssessmentException.class);
        } finally {
            release.countDown();
        }
    }

    @Test
    void failsWhenTheAnswerCannotBeMapped() {
        assertThatThrownBy(() -> assessor(() -> "I cannot see these photos").assess(CLAIM, DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }

    @Test
    void failsWhenTheDamageTypeIsNotOneOfTheKnownValues() {
        String answer = HAIL.replace("HAIL", "METEORITE");

        assertThatThrownBy(() -> assessor(() -> answer).assess(CLAIM, DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }

    @Test
    void failsWhenTheAnswerMissesTheDamageType() {
        String answer = HAIL.replace("\"damageType\":\"HAIL\",", "");

        assertThatThrownBy(() -> assessor(() -> answer).assess(CLAIM, DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }

    @Test
    void failsWhenTheAnswerMissesTheSeverity() {
        String answer = HAIL.replace("\"severity\":\"MODERATE\",", "");

        assertThatThrownBy(() -> assessor(() -> answer).assess(CLAIM, DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }

    @Test
    void failsWhenTheAnswerMissesTheRationale() {
        String answer = HAIL.replace("\"rationale\"", "\"other\"");

        assertThatThrownBy(() -> assessor(() -> answer).assess(CLAIM, DESCRIPTION, photos(3)))
                .isInstanceOf(DamageAssessmentException.class);
    }
}
