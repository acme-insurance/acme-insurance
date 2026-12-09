package org.acme.claims.damage;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;

import dev.langchain4j.data.message.ImageContent;
import io.quarkus.virtual.threads.VirtualThreads;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.LlmCalls;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link DamageAssessor} backed by the {@link DamageAiService} AI Service.
 */
@ApplicationScoped
public class LlmDamageAssessor implements DamageAssessor {

    private static final int MAX_PHOTOS = 5;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");

    private final DamageAiService service;
    private final LlmCalls calls;

    /**
     * Creates the agent.
     *
     * @param service the AI Service that calls the model
     * @param executor the Quarkus virtual-thread executor the call runs on
     * @param config LLM configuration, including the timeout
     */
    public LlmDamageAssessor(DamageAiService service, @VirtualThreads ExecutorService executor, LlmConfig config) {
        this.service = service;
        this.calls = new LlmCalls(config, executor);
    }

    @Override
    public DamageAssessment assess(String claimDescription, List<Document> photos) {
        Objects.requireNonNull(claimDescription, "claimDescription");
        Objects.requireNonNull(photos, "photos");
        validate(photos);
        List<ImageContent> images = new ArrayList<>();
        for (Document photo : photos) {
            images.add(ImageContent.from(Base64.getEncoder().encodeToString(photo.content()), photo.contentType()));
        }
        return callModel(claimDescription, images);
    }

    private static void validate(List<Document> photos) {
        if (photos.size() > MAX_PHOTOS) {
            throw new IllegalArgumentException("At most " + MAX_PHOTOS + " photos are accepted, got " + photos.size());
        }
        for (Document photo : photos) {
            if (!IMAGE_TYPES.contains(photo.contentType())) {
                throw new IllegalArgumentException(
                        "Document " + photo.id() + " is not image/jpeg or image/png: " + photo.contentType());
            }
        }
    }

    private DamageAssessment callModel(String claimDescription, List<ImageContent> images) {
        return calls.call(() -> service.assess(claimDescription, images), DamageAssessmentException::new);
    }
}
