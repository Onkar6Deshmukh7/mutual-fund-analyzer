package dev.mfanalyzer.importer;

import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/** Local in-memory extraction only. Extracted text contains personal data: never log it. */
public final class PdfTextExtractor {
    public String extract(byte[] pdf, String password) throws IOException {
        if (pdf.length == 0 || pdf.length > 20 * 1024 * 1024) throw new IllegalArgumentException("PDF must be between 1 byte and 20 MiB");
        try (var document = Loader.loadPDF(pdf, password == null ? "" : password)) {
            if (document.getNumberOfPages() > 200) throw new IllegalArgumentException("PDF exceeds 200 pages");
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }
}
