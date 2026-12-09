package org.acme.claims.assessment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.acme.claims.documents.Document;
import org.acme.claims.documents.DocumentService;
import org.acme.claims.documents.FakeDocumentService;

import java.util.Optional;

/**
 * Test double for the documents service: the fake one, except that the id {@link #BROKEN} throws.
 */
@Alternative
@ApplicationScoped
public class StubDocumentService implements DocumentService {

    /**
     * The id that makes the lookup throw.
     */
    public static final String BROKEN = "DOC-BROKEN-1";

    private final FakeDocumentService delegate;

    public StubDocumentService(FakeDocumentService delegate) {
        this.delegate = delegate;
    }

    @Override
    public Optional<Document> find(String documentId) {
        if (BROKEN.equals(documentId)) {
            throw new IllegalStateException("documents down, claim of Marie Dupont");
        }
        return delegate.find(documentId);
    }
}
