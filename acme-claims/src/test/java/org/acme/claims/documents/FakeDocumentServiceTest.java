package org.acme.claims.documents;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class FakeDocumentServiceTest {

    @Inject
    DocumentService documentService;

    @Inject
    Instance<DocumentService> implementations;

    @Test
    void estimateIsPlainTextWithTheTotal() {
        Document estimate = documentService.find("DOC-EST-1001").orElseThrow();

        assertThat(estimate.contentType()).isEqualTo("text/plain");
        assertThat(estimate.text()).contains("5,100.00 EUR");
    }

    @Test
    void estimateListsTheLineItemsFromTheGarage() {
        String text = documentService.find("DOC-EST-1001").orElseThrow().text().toLowerCase(Locale.ROOT);

        assertThat(text).contains("carrosserie martin", "lyon", "paintless dent repair, roof", "paintless dent repair, hood", "windscreen replacement", "labour");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"})
    void photosAreJpegImagesOfAUsableSizeUnder300Kb(String id) throws IOException {
        Document photo = documentService.find(id).orElseThrow();

        assertThat(photo.contentType()).isEqualTo("image/jpeg");
        assertThat(photo.content().length).isLessThanOrEqualTo(300 * 1024);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(photo.content()));
        assertThat(image).isNotNull();
        assertThat(image.getWidth()).isBetween(640, 1024);
    }

    @Test
    void unknownIdReturnsEmptyOptional() {
        assertThat(documentService.find("DOC-NOPE-1")).isEmpty();
        assertThat(documentService.find(null)).isEmpty();
    }

    @Test
    void documentServiceResolvesToExactlyOneBeanWhichIsTheFake() {
        assertThat(implementations.stream().toList()).hasSize(1).first().isInstanceOf(FakeDocumentService.class);
    }
}
