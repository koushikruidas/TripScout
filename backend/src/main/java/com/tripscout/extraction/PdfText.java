package com.tripscout.extraction;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/** Per-page text layer. Scanned pages (no text) are not supported yet: they fail loudly. */
public final class PdfText {
    private static final int MAX_BYTES = 50 * 1024 * 1024;
    private static final int MAX_PAGES = 120;
    private static final int MIN_CHARS_PER_PAGE = 100;

    private PdfText() {}

    public static List<String> pages(byte[] pdf) throws IOException {
        if (pdf.length > MAX_BYTES) throw new IOException("PDF larger than 50 MB");
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            int n = doc.getNumberOfPages();
            if (n > MAX_PAGES) throw new IOException("PDF has more than 120 pages");
            var stripper = new PDFTextStripper();
            var pages = new ArrayList<String>(n);
            for (int p = 1; p <= n; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = stripper.getText(doc);
                if (text.strip().length() < MIN_CHARS_PER_PAGE) {
                    throw new IOException("Page " + p + " has no usable text layer (OCR not implemented)");
                }
                pages.add(text);
            }
            return pages;
        }
    }
}
