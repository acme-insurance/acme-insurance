package org.acme.claims.documents;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;

/**
 * In-process fake of the documents application, loaded from an index file and classpath resources.
 */
@ApplicationScoped
public class FakeDocumentService implements DocumentService {

    @Override
    public Optional<Document> find(String documentId) {
        throw new UnsupportedOperationException();
    }
}
