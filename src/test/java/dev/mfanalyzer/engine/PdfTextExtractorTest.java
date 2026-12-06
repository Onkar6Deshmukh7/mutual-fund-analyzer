package dev.mfanalyzer.engine;

import dev.mfanalyzer.importer.PdfTextExtractor;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.encryption.*;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class PdfTextExtractorTest {
    @Test void opensPasswordProtectedPdfInMemory() throws IOException {
        byte[] pdf;
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage(); document.addPage(page);
            try (var content = new PDPageContentStream(document, page)) {
                content.beginText(); content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(40, 700); content.showText("Synthetic CAS fixture"); content.endText();
            }
            document.protect(new StandardProtectionPolicy("owner", "sample", new AccessPermission()));
            document.save(output); pdf = output.toByteArray();
        }
        assertTrue(new PdfTextExtractor().extract(pdf, "sample").contains("Synthetic CAS fixture"));
        assertThrows(InvalidPasswordException.class, () -> new PdfTextExtractor().extract(pdf, "wrong"));
    }
    @Test void rejectsEmptyInput() {
        assertThrows(IllegalArgumentException.class, () -> new PdfTextExtractor().extract(new byte[0], ""));
    }
}
