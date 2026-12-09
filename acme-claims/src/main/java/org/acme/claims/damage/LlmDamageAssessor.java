package org.acme.claims.damage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.Content;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import jakarta.enterprise.context.ApplicationScoped;
import org.acme.claims.documents.Document;
import org.acme.claims.llm.LlmConfig;

/**
 * {@link DamageAssessor} backed by a chat model with image input.
 */
@ApplicationScoped
public class LlmDamageAssessor implements DamageAssessor {

    private static final int MAX_PHOTOS = 5;

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");

    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private static final String INSTRUCTIONS = """
            You assess the damage shown by the attached photos of a vehicle insurance claim.
            Say what damage the photos show and whether it matches the description of the claim.
            Answer with a single JSON object and nothing else:
            {"damageType": "HAIL" | "COLLISION" | "OTHER" | "UNKNOWN",
             "severity": "MINOR" | "MODERATE" | "SEVERE",
             "affectedParts": [string], "consistentWithDescription": boolean, "rationale": string}

            Description of the claim:
            """;

    private final ChatModel chatModel;
    private final LlmConfig config;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Creates the agent.
     *
     * @param chatModel the model to call
     * @param config LLM configuration, including the timeout
     */
    public LlmDamageAssessor(ChatModel chatModel, LlmConfig config) {
        this.chatModel = chatModel;
        this.config = config;
    }

    @Override
    public DamageAssessment assess(String claimDescription, List<Document> photos) {
        Objects.requireNonNull(claimDescription, "claimDescription");
        Objects.requireNonNull(photos, "photos");
        validate(photos);
        String answer = callModel(request(claimDescription, photos));
        try {
            return map(mapper.readTree(stripFences(answer)));
        } catch (IOException | RuntimeException e) {
            throw new DamageAssessmentException("The model answer cannot be mapped to a damage assessment", e);
        }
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

    private static ChatRequest request(String claimDescription, List<Document> photos) {
        List<Content> contents = new ArrayList<>();
        contents.add(TextContent.from(INSTRUCTIONS + claimDescription));
        for (Document photo : photos) {
            contents.add(ImageContent.from(Base64.getEncoder().encodeToString(photo.content()), photo.contentType()));
        }
        return ChatRequest.builder().messages(UserMessage.from(contents)).build();
    }

    private String callModel(ChatRequest request) {
        Future<String> future = EXECUTOR.submit(() -> chatModel.chat(request).aiMessage().text());
        try {
            return future.get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new DamageAssessmentException("The model did not answer within " + config.timeout(), e);
        } catch (ExecutionException e) {
            throw new DamageAssessmentException("The model call failed", e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new DamageAssessmentException("Interrupted while waiting for the model", e);
        }
    }

    private static String stripFences(String answer) {
        String text = answer == null ? "" : answer.strip();
        if (text.startsWith("```")) {
            int start = text.indexOf('\n');
            int end = text.lastIndexOf("```");
            if (start >= 0 && end > start) {
                text = text.substring(start + 1, end).strip();
            }
        }
        return text;
    }

    private static DamageAssessment map(JsonNode json) {
        JsonNode parts = json.required("affectedParts");
        if (!parts.isArray()) {
            throw new IllegalArgumentException("affectedParts is not an array");
        }
        List<String> affectedParts = new ArrayList<>();
        parts.forEach(part -> affectedParts.add(part.asText()));
        JsonNode consistent = json.required("consistentWithDescription");
        if (!consistent.isBoolean()) {
            throw new IllegalArgumentException("consistentWithDescription is not a boolean");
        }
        return new DamageAssessment(DamageType.valueOf(json.required("damageType").asText()),
                Severity.valueOf(json.required("severity").asText()), affectedParts, consistent.asBoolean(),
                json.required("rationale").asText());
    }
}
