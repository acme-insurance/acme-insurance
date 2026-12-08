package org.acme.claims.documents;

import java.util.Optional;

/**
 * Reads documents from the documents application.
 */
public interface DocumentService {

    /**
     * Finds a document by id.
     *
     * @param documentId the document id
     * @return the document, or empty when unknown
     */
    Optional<Document> find(String documentId);
}
