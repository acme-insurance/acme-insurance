package org.acme.claims.damage;

import java.util.List;

import dev.langchain4j.data.message.ImageContent;

/**
 * Asks the chat model what damage the photos of a claim show.
 */
public interface DamageAgent {

    /**
     * Assesses the damage shown by the photos.
     *
     * @param description the description of the claim, as written by the customer
     * @param photos the photos, sent as image content in the same request
     * @return the assessment mapped from the model answer
     */
    DamageAssessment assess(String description, List<ImageContent> photos);
}
