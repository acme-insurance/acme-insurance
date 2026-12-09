package org.acme.claims.documents;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DocumentTest {

    @Test
    void contentIsCopiedOnConstruction() {
        byte[] bytes = {1, 2, 3};
        Document document = new Document("DOC-1", "image/png", bytes);

        bytes[0] = 9;

        assertThat(document.content()).containsExactly(1, 2, 3);
    }

    @Test
    void contentIsCopiedOnAccess() {
        Document document = new Document("DOC-1", "image/png", new byte[] {1, 2, 3});

        document.content()[0] = 9;

        assertThat(document.content()).containsExactly(1, 2, 3);
    }

    @Test
    void documentsWithEqualBytesAreEqual() {
        Document first = new Document("DOC-1", "image/png", new byte[] {1, 2, 3});
        Document second = new Document("DOC-1", "image/png", new byte[] {1, 2, 3});

        assertThat(first).isEqualTo(second);
        assertThat(first).hasSameHashCodeAs(second);
    }

    @Test
    void documentsDifferingInOneByteAreNotEqual() {
        Document first = new Document("DOC-1", "image/png", new byte[] {1, 2, 3});
        Document second = new Document("DOC-1", "image/png", new byte[] {1, 2, 4});

        assertThat(first).isNotEqualTo(second);
    }
}
