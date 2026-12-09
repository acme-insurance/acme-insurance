package org.acme.claims.documents;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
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
        content = content.clone();
    }

    /**
     * Returns a copy of the content bytes.
     *
     * @return a copy of the raw bytes
     */
    @Override
    public byte[] content() {
        return content.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Document document
                && id.equals(document.id)
                && contentType.equals(document.contentType)
                && Arrays.equals(content, document.content);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, contentType, Arrays.hashCode(content));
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
