package org.acme.claims.documents;

import jakarta.enterprise.context.ApplicationScoped;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * In-process fake of the documents application, loaded from an index file and classpath resources.
 */
@ApplicationScoped
public class FakeDocumentService implements DocumentService {

    /**
     * One line of the index file.
     *
     * @param id          the document id
     * @param contentType the MIME type
     * @param resource    the classpath location of the content
     */
    record IndexEntry(String id, String contentType, String resource) {
    }

    private final Map<String, Document> documents;

    public FakeDocumentService(DocumentsFakeConfig config, ObjectMapper mapper) {
        List<IndexEntry> index = read(config.indexResource(), in -> mapper.readValue(in, new TypeReference<List<IndexEntry>>() { }));
        this.documents = index.stream()
                .map(entry -> new Document(entry.id(), entry.contentType(),
                        read(entry.resource(), InputStream::readAllBytes)))
                .collect(Collectors.toUnmodifiableMap(Document::id, Function.identity()));
    }

    @Override
    public Optional<Document> find(String documentId) {
        return Optional.ofNullable(documentId).map(documents::get);
    }

    private interface Reader<T> {
        T read(InputStream in) throws IOException;
    }

    private static <T> T read(String resource, Reader<T> reader) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Sample resource not found: " + resource);
            }
            return reader.read(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read sample resource " + resource, e);
        }
    }
}
