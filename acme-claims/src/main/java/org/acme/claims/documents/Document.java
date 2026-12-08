package org.acme.claims.documents;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * A stored document, such as a garage estimate or a damage photo.
 *
 * @param id          the document id
 * @param contentType the MIME type of the content
 * @param content     the raw bytes
 */
public record Document(String id, String contentType, byte[] content) {

    public Document {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(contentType, "contentType");
        Objects.requireNonNull(content, "content");
    }

    /**
     * Returns the content as UTF-8 text.
     *
     * @return the decoded content
     */
    public String text() {
        return new String(content, StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return "Document[id=" + id + ", contentType=" + contentType + ", size=" + content.length + "]";
    }
}
