package org.acme.claims.damage;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import dev.langchain4j.data.message.ImageContent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.acme.audit.AuditLog;
import org.acme.promptversion.PromptVersions;
import tools.jackson.databind.ObjectMapper;
import org.acme.claims.AssessmentSteps;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.LlmConfig;
import org.acme.claims.llm.TokenUsageDetails;
import org.acme.claims.llm.TokenUsageScope;

/**
 * {@link DamageAssessor} backed by the {@link DamageAgent} AI Service.
 */
@ApplicationScoped
public class LlmDamageAssessor implements DamageAssessor {

    private static final int MAX_PHOTOS = 5;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");

    private static final String ACTOR = "DamageAgent";
    private static final String ACTION = "agent-call";

    private record Input(String description, List<String> documentIds) {
    }

    private record Details(String model, String promptVersion, Input input, Object output, long durationMs,
            TokenUsageDetails tokenUsage) {
    }

    private final DamageAgent service;
    private final LlmConfig config;
    private final AuditLog auditLog;
    private final PromptVersions promptVersions;
    private final ObjectMapper mapper;
    private final HealthTermRedactor redactor;

    /**
     * Creates the agent.
     *
     * @param service the AI Service that calls the model
     * @param config LLM configuration, for the model name
     * @param auditLog where the call is recorded
     * @param promptVersions computes the prompt version of the agent
     * @param mapper writes the details of the audit entry
     * @param redactor removes the health terms from the description stored in the audit entry
     */
    @Inject
    public LlmDamageAssessor(DamageAgent service, LlmConfig config,
            AuditLog auditLog, PromptVersions promptVersions, ObjectMapper mapper,
            HealthTermRedactor redactor) {
        this.service = service;
        this.config = config;
        this.auditLog = auditLog;
        this.promptVersions = promptVersions;
        this.mapper = mapper;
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
        long start = System.nanoTime();
        try (TokenUsageScope tokens = TokenUsageScope.open()) {
            DamageAssessment assessment;
            try {
                assessment = callModel(claimDescription, images);
            } catch (RuntimeException e) {
                audit(claimId, claimDescription, photos, AssessmentSteps.reason(AssessmentSteps.DAMAGE), start,
                        tokens.usage());
                throw e;
            }
            audit(claimId, claimDescription, photos, AssessmentSteps.toStep(assessment), start, tokens.usage());
            return assessment;
        }
    }

    /**
     * Records the call. Only the document ids of the photos are stored, never their content. The exception of a
     * failed write carries no message of the model or of the log.
     */
    private void audit(UUID claimId, String claimDescription, List<Document> photos, Object output,
            long startNanos, TokenUsageDetails tokenUsage) {
        try {
            long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
            Input input = new Input(redactor.redact(claimDescription), photos.stream().map(Document::id).toList());
            String details = mapper.writeValueAsString(new Details(config.modelName(),
                    promptVersions.of(DamageAgent.class), input, output, durationMs, tokenUsage));
            auditLog.record(claimId.toString(), ACTOR, ACTION, details);
        } catch (RuntimeException e) {
            throw new DamageAssessmentException("The damage call could not be recorded in the audit log");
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

    private DamageAssessment callModel(String claimDescription, List<ImageContent> images) {
        try {
            return service.assess(claimDescription, images);
        } catch (RuntimeException e) {
            throw new DamageAssessmentException("The model call failed or its answer cannot be mapped", e);
        }
    }
}
