package org.acme.claims.damage;

import java.util.List;

import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * AI Service that asks the chat model what damage the photos of a claim show.
 */
@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.NoChatMemoryProviderSupplier.class)
public interface DamageAiService extends DamageAgent {

    /**
     * Assesses the damage shown by the photos.
     *
     * @param description the description of the claim, as written by the customer
     * @param photos the photos, sent as image content in the same request
     * @return the assessment mapped from the model answer
     */
    @SystemMessage("""
            You assess the damage shown by the attached photos of a vehicle insurance claim.
            Say what damage the photos show and whether it matches the description of the claim.
            The damageType is one of HAIL, COLLISION, OTHER, UNKNOWN.
            The severity is one of MINOR, MODERATE, SEVERE.
            """)
    @UserMessage("""
            Description of the claim:
            {description}
            """)
    @Override
    DamageAssessment assess(String description, List<ImageContent> photos);
}
