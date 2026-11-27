import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import java.io.File;
import java.nio.file.*;

/** M0 spike: per-page text-layer stats. Usage: PdfProbe <outDir> <pdf>... */
public class PdfProbe {
    public static void main(String[] args) throws Exception {
        Path out = Files.createDirectories(Path.of(args[0]));
        System.out.println("file\tpage\tchars\tbengali\tbadChars\timages\tprices\tdates");
        for (int i = 1; i < args.length; i++) {
            File f = new File(args[i]);
            String slug = f.getName().replace(".pdf", "");
            try (PDDocument doc = Loader.loadPDF(f)) {
                PDFTextStripper s = new PDFTextStripper();
                s.setSortByPosition(true);
                for (int p = 1; p <= doc.getNumberOfPages(); p++) {
                    s.setStartPage(p);
                    s.setEndPage(p);
                    String t = s.getText(doc);
                    Files.writeString(out.resolve(slug + "-p" + p + ".txt"), t);
                    PDPage page = doc.getPage(p - 1);
                    int images = 0;
                    for (COSName n : page.getResources().getXObjectNames())
                        if (page.getResources().getXObject(n) instanceof PDImageXObject) images++;
                    System.out.printf("%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d%n", slug, p, t.strip().length(),
                        t.chars().filter(c -> c >= 0x980 && c <= 0x9FF).count(),
                        t.chars().filter(c -> c == 0xFFFD || (c >= 0xE000 && c <= 0xF8FF)).count(), images,
                        count(t, "(?i)(₹|rs\\.?\\s*)\\s*\\d[\\d,]{2,}|\\b\\d{1,3},\\d{3}\\b"),
                        count(t, "(?i)\\b\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}\\b|\\b\\d{1,2}(st|nd|rd|th)?[\\s'-]+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)"));
                }
            }
        }
    }
    static long count(String t, String re) {
        return java.util.regex.Pattern.compile(re).matcher(t).results().count();
    }
}
