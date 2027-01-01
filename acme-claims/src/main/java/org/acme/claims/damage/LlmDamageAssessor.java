package org.acme.claims.damage;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import dev.langchain4j.data.message.ImageContent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.agentcall.AgentCallException;
import org.acme.claims.documents.Document;
import org.acme.redaction.RedactionService;

/**
 * {@link DamageAssessor} backed by the {@link DamageAgent} AI Service. It checks the photos, redacts the description
 * before the call, so that the audit entry never holds a health term, and raises a {@link DamageAssessmentException}
 * for every failure of the agent call.
 */
@ApplicationScoped
public class LlmDamageAssessor implements DamageAssessor {

    private static final int MAX_PHOTOS = 5;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");

    private final DamageAgent agent;
    private final RedactionService redactor;

    /**
     * Creates the assessor.
     *
     * @param agent the AI Service that calls the model
     * @param redactor hides the health terms from the description before the call
     */
    @Inject
    public LlmDamageAssessor(DamageAgent agent, RedactionService redactor) {
        this.agent = agent;
        this.redactor = redactor;
    }

    @Override
    public DamageAssessment assess(UUID claimId, String claimDescription, List<Document> photos) {
        Objects.requireNonNull(claimDescription, "claimDescription");
        Objects.requireNonNull(photos, "photos");
        validate(photos);
        List<ImageContent> images = new ArrayList<>();
        for (Document photo : photos) {
            images.add(ImageContent.from(Base64.getEncoder().encodeToString(photo.content()), photo.contentType()));
        }
        try {
            return agent.assess(claimId, redactor.redact(claimDescription).text(), photos.stream().map(Document::id).toList(),
                    images);
        } catch (AgentCallException e) {
            throw new DamageAssessmentException("The model call failed or its answer cannot be mapped", e);
        }
    }

    private static void validate(List<Document> photos) {
        if (photos.size() > MAX_PHOTOS) {
            throw new IllegalArgumentException("At most " + MAX_PHOTOS + " photos are accepted, got " + photos.size());
        }
        if (photos.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Photos must not contain null");
        }
        for (Document photo : photos) {
            if (!IMAGE_TYPES.contains(photo.contentType())) {
                throw new IllegalArgumentException(
                        "Document " + photo.id() + " is not image/jpeg or image/png: " + photo.contentType());
            }
        }
    }
}
