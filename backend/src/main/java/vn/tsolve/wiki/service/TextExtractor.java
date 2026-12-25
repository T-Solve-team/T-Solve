package vn.tsolve.wiki.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.tsolve.common.exception.FieldMessageCodeException;

@Component
public class TextExtractor {
    private static final Pattern DIGITS = Pattern.compile("\\p{Nd}+");
    private static final String PAGE_NUMBER_TEXT =
            "(?:(?:page|trang)\\h+)?(?:\\p{Nd}+|-\\h*\\p{Nd}+\\h*-)(?:\\h*(?:/|of)\\h*\\p{Nd}+)?";
    private static final Pattern PAGE_NUMBER =
            Pattern.compile("(?iu)(?:" + PAGE_NUMBER_TEXT + "|-\\h*" + PAGE_NUMBER_TEXT + "\\h*-)");
    private final TextCleaner cleaner;

    public TextExtractor(TextCleaner cleaner) {
        this.cleaner = cleaner;
    }

    public String extract(byte[] bytes, String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        boolean pdf = name.endsWith(".pdf") && startsWith(bytes, "%PDF-".getBytes(StandardCharsets.US_ASCII));
        boolean docx = name.endsWith(".docx") && startsWith(bytes, new byte[] {'P', 'K', 3, 4});
        if (!pdf && !docx) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG89", Map.of("file_name", fileName), null);
        }
        try {
            if (pdf) {
                // ponytail: no page cap yet; add one if large PDFs time out in the request thread.
                try (var document = Loader.loadPDF(bytes)) {
                    if (document.isEncrypted()) return "";
                    return cleaner.clean(pdfText(document));
                }
            }
            // Keep POI's ZipSecureFile defaults: malformed archives and zip bombs are unreadable.
            try (var document = new XWPFDocument(new ByteArrayInputStream(bytes));
                    var extractor = new XWPFWordExtractor(document)) {
                var text = new StringBuilder();
                for (var element : document.getBodyElements()) {
                    if (element instanceof XWPFParagraph paragraph
                            && paragraph.getCTP().isSetPPr()
                            && paragraph.getCTP().getPPr().isSetSectPr()) {
                        // POI's body-element extractor also emits the headers and footers of a section break.
                        text.append(paragraph.getText());
                    } else {
                        extractor.appendBodyElementText(text, element);
                    }
                    text.append('\n');
                }
                return cleaner.clean(text.toString());
            }
        } catch (IOException | RuntimeException unreadable) {
            return "";
        }
    }

    private boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) return false;
        }
        return true;
    }

    private String pdfText(PDDocument document) throws IOException {
        int pageCount = document.getNumberOfPages();
        if (pageCount < 3) return new LineOrderStripper().getText(document);

        var stripper = new LineOrderStripper() {
            @Override
            protected void writeString(String text) throws IOException {
                // A glyph's Unicode mapping can contain a form feed, which would look like a page break.
                super.writeString(text.replace("\f", ""));
            }
        };
        stripper.setPageEnd("\f");
        String[] rawPages = stripper.getText(document).split("\f", -1);

        var pages = new ArrayList<PdfPage>(pageCount);
        var pageCounts = new HashMap<String, Integer>();
        for (int index = 0; index < rawPages.length - 1; index++) {
            // Restore PDFBox's original end-of-page newline, including on pages with no extracted text.
            var page = new PdfPage(
                    (rawPages[index] + stripper.getLineSeparator()).lines().toList());
            pages.add(page);
            for (String key : new HashSet<>(page.edges().values())) {
                pageCounts.merge(key, 1, Integer::sum);
            }
        }

        // ponytail: digit and case matching misses running headers and footers with other wording changes.
        int threshold = (pageCount + 1) / 2;
        var text = new StringBuilder();
        for (PdfPage page : pages) {
            for (int index = 0; index < page.lines().size(); index++) {
                String line = page.lines().get(index);
                String key = page.edges().get(index);
                if (key != null
                        && (pageCounts.get(key) >= threshold
                                || PAGE_NUMBER.matcher(line.strip()).matches())) {
                    continue;
                }
                text.append(line).append('\n');
            }
        }
        return text.toString();
    }

    private record PdfPage(List<String> lines, Map<Integer, String> edges) {
        PdfPage(List<String> lines) {
            this(lines, new HashMap<>());
            collectEdges(0, 1);
            collectEdges(lines.size() - 1, -1);
        }

        private void collectEdges(int start, int step) {
            int found = 0;
            for (int index = start; index >= 0 && index < lines.size() && found < 2; index += step) {
                String line = lines.get(index).strip();
                if (!line.isEmpty()) {
                    edges.put(
                            index, DIGITS.matcher(line.toLowerCase(Locale.ROOT)).replaceAll("#"));
                    found++;
                }
            }
        }
    }

    // Glyphs of a second font are drawn after the line; sort each consecutive baseline run by x.
    private static class LineOrderStripper extends PDFTextStripper {
        @Override
        protected void writePage() throws IOException {
            for (List<TextPosition> glyphs : charactersByArticle) {
                int from = 0;
                while (from < glyphs.size()) {
                    TextPosition first = glyphs.get(from);
                    int to = from + 1;
                    while (to < glyphs.size() && sameBaseline(first, glyphs.get(to))) {
                        to++;
                    }
                    if (to - from > 1) {
                        glyphs.subList(from, to).sort(Comparator.comparingDouble(TextPosition::getXDirAdj));
                    }
                    from = to;
                }
            }
            super.writePage();
        }

        private static boolean sameBaseline(TextPosition first, TextPosition glyph) {
            return glyph.getDir() == first.getDir() && Math.abs(glyph.getYDirAdj() - first.getYDirAdj()) < 1f;
        }
    }
}
