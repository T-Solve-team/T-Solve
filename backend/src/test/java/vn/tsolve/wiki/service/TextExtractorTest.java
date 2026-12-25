package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.common.exception.CodedException;

class TextExtractorTest {
    private final TextCleaner cleaner = new TextCleaner();
    private final TextExtractor extractor = new TextExtractor(cleaner);

    @ParameterizedTest
    @CsvSource({
        "guide.pdf, GUIDE.PDF, Wiki guide with readable text.",
        "guide.docx, GUIDE.DOCX, DOCX guide with readable text."
    })
    void extractsPdfAndDocxIgnoringExtensionCase_AC_004_1(String fixtureName, String fileName, String expected)
            throws IOException {
        assertThat(extractor.extract(fixture(fixtureName), fileName)).contains(expected);
    }

    @Test
    void removesPdfEdgeNoiseWithoutDroppingInteriorOrRareLines_AC_008_4() throws IOException {
        byte[] bytes = pdf(
                new String[] {
                    "Wiki Build 91", "Rare edge", "First body", "Wiki Build 91", "1", "Legal 12", "Page - 1 - of 5"
                },
                new String[] {"WIKI BUILD 82", "Special title", "Second body", "Extra detail", "legal 18", "Trang 2 / 5"
                },
                new String[] {"Wiki Build 73", "Unique title", "Third body", "Extra steps", "Legal 34", "- 3 -"},
                new String[] {"Fourth title", "Rare edge", "Fourth body", "Extra steps", "Footer four", "4"},
                new String[] {"Fifth title", "Last section", "Fifth body", "Extra steps", "Footer five", "PAGE 5"});

        assertThat(extractor.extract(bytes, "manual.pdf").lines())
                .containsExactly(
                        "Rare edge",
                        "First body",
                        "Wiki Build 91",
                        "1",
                        "Special title",
                        "Second body",
                        "Extra detail",
                        "Unique title",
                        "Third body",
                        "Extra steps",
                        "Fourth title",
                        "Rare edge",
                        "Fourth body",
                        "Extra steps",
                        "Footer four",
                        "Fifth title",
                        "Last section",
                        "Fifth body",
                        "Extra steps",
                        "Footer five");
    }

    @Test
    @DisplayName("Does not mistake PDF text for a page break (BUG-425)")
    void preservesPhysicalPageEdgesWhenTextContainsFormFeed_BUG_425_AC_008_4() throws IOException {
        byte[] source = pdf(
                new String[] {"Heading", "First", "1~9", "Details", "Footer"},
                new String[0],
                new String[] {"Heading", "Second", "Other text", "Details", "Footer"},
                new String[] {"Heading", "Third", "Final text", "Details", "Footer"});
        var bytes = new ByteArrayOutputStream();
        try (var document = Loader.loadPDF(source)) {
            var fonts = document.getPage(0).getResources();
            var font = fonts.getFont(fonts.getFontNames().iterator().next());
            String cmap = """
                    begincmap
                    1 begincodespacerange
                    <00> <FF>
                    endcodespacerange
                    1 beginbfchar
                    <7E> <000C>
                    endbfchar
                    endcmap
                    """;
            var stream = new PDStream(document, new ByteArrayInputStream(cmap.getBytes(StandardCharsets.US_ASCII)));
            font.getCOSObject().setItem(COSName.TO_UNICODE, stream);
            document.save(bytes);
        }
        try (var document = Loader.loadPDF(bytes.toByteArray())) {
            assertThat(new PDFTextStripper().getText(document)).contains("1\f9");
        }
        assertThat(extractor.extract(bytes.toByteArray(), "form-feed.pdf").lines())
                .containsExactly("First", "19", "", "Second", "Other text", "Third", "Final text");
    }

    @Test
    void retainsRepeatedEdgeLinesAndNumbersInTwoPagePdf_AC_008_4() throws IOException {
        byte[] bytes = pdf(
                new String[] {"Repeated heading", "First body", "1"},
                new String[] {"Repeated heading", "Second body", "2"});

        assertThat(extractor.extract(bytes, "short.pdf").lines())
                .containsExactly("Repeated heading", "First body", "1", "Repeated heading", "Second body", "2");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void putsLettersOfASecondFontBackInTheirPlace_BUG_639(int pageCount) throws IOException {
        String[] labels = {"Alpha", "Beta", "Gamma"};
        String[][] splitLines = {{"The lab ", "u", "ses PLA only"}, {"Order the ", "k", "ey today"}};
        var bytes = new ByteArrayOutputStream();
        var expected = new ArrayList<String>();
        try (var document = new PDDocument()) {
            var helvetica = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var times = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN);
            for (int i = 0; i < pageCount; i++) {
                String label = labels[i];
                var page = new PDPage();
                document.addPage(page);
                try (var stream = new PDPageContentStream(document, page)) {
                    drawAt(stream, helvetica, 45, 740, label + " top");
                    drawAt(stream, helvetica, 45, 722, label + " lead");
                    float y = 704;
                    for (String[] parts : splitLines) {
                        float gapX = 45 + helvetica.getStringWidth(parts[0]) / 1000 * 12;
                        float afterX = gapX + times.getStringWidth(parts[1]) / 1000 * 12;
                        drawAt(stream, helvetica, 45, y, parts[0]);
                        drawAt(stream, helvetica, afterX, y, parts[2]);
                        drawAt(stream, times, gapX, y, parts[1]);
                        y -= 18;
                    }
                    drawAt(stream, helvetica, 45, 668, label + " note");
                    drawAt(stream, helvetica, 45, 650, label + " end");
                }
                expected.add(label + " top");
                expected.add(label + " lead");
                expected.add("The lab uses PLA only");
                expected.add("Order the key today");
                expected.add(label + " note");
                expected.add(label + " end");
            }
            document.save(bytes);
        }

        String extracted = extractor.extract(bytes.toByteArray(), "two-fonts.pdf");
        assertThat(extracted.lines()).containsExactlyElementsOf(expected);
    }

    @Test
    void keepsColumnsApartWhenTheyAreDrawnOneAfterTheOther_BUG_639() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            var page = new PDPage();
            document.addPage(page);
            try (var stream = new PDPageContentStream(document, page)) {
                drawAt(stream, font, 45, 740, "Left one");
                drawAt(stream, font, 45, 722, "Left two");
                drawAt(stream, font, 320, 740, "Right one");
                drawAt(stream, font, 320, 722, "Right two");
            }
            document.save(bytes);
        }

        String extracted = extractor.extract(bytes.toByteArray(), "columns.pdf");
        assertThat(extracted.lines()).containsExactly("Left one", "Left two", "Right one", "Right two");
    }

    @Test
    void readsDocxBodyAndTableWithoutDefaultOrSectionHeadersAndFooters_AC_008_4() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var document = new XWPFDocument()) {
            var body = document.createParagraph();
            body.createRun().setText("Body text");
            var section = new XWPFHeaderFooterPolicy(
                    document, body.getCTP().addNewPPr().addNewSectPr());
            section.createHeader(XWPFHeaderFooterPolicy.DEFAULT)
                    .createParagraph()
                    .createRun()
                    .setText("Section header");
            section.createFooter(XWPFHeaderFooterPolicy.DEFAULT)
                    .createParagraph()
                    .createRun()
                    .setText("Section footer");
            var styled = document.createParagraph();
            styled.getCTP().addNewPPr();
            styled.createRun().setText("Styled text");
            var defaults = document.createHeaderFooterPolicy();
            defaults.createHeader(XWPFHeaderFooterPolicy.DEFAULT)
                    .createParagraph()
                    .createRun()
                    .setText("Default header");
            defaults.createFooter(XWPFHeaderFooterPolicy.DEFAULT)
                    .createParagraph()
                    .createRun()
                    .setText("Default footer");
            document.createTable(1, 2).getRow(0).getCell(0).setText("Table value");
            document.write(bytes);
        }

        assertThat(extractor.extract(bytes.toByteArray(), "manual.docx").strip())
                .isEqualTo("Body text\nStyled text\nTable value");
    }

    @ParameterizedTest
    @MethodSource("unreadableDocuments")
    void returnsNoTextForUnreadableDocuments_AC_004_2(byte[] bytes, String fileName) {
        assertThat(extractor.extract(bytes, fileName)).isEmpty();
    }

    private static Stream<Arguments> unreadableDocuments() throws IOException {
        return Stream.of(
                Arguments.of(fixture("encrypted.pdf"), "encrypted.pdf"),
                Arguments.of(ownerEncryptedPdf(), "owner-encrypted.pdf"),
                Arguments.of(fixture("image-only.pdf"), "image-only.pdf"),
                Arguments.of("%PDF-broken".getBytes(StandardCharsets.US_ASCII), "broken.pdf"),
                Arguments.of(new byte[] {'P', 'K', 3, 4}, "broken.docx"),
                Arguments.of(docxWithText("   \t   "), "whitespace.docx"));
    }

    @Test
    void scannedFixtureContainsAnImageAndNoText_AC_004_2_BUG_274() throws IOException {
        try (var document = Loader.loadPDF(fixture("image-only.pdf"))) {
            assertThat(document.getPage(0).getResources().getXObjectNames()).isNotEmpty();
        }
        assertThat(extractor.extract(fixture("image-only.pdf"), "image-only.pdf"))
                .isEmpty();
    }

    @Test
    void returnsNoTextForDocxWithDuplicateEntryNames_BUG_366() throws IOException {
        // CVE-2025-31672: two readers may see different parts of a .docx with a repeated entry; POI 5.4+ rejects it.
        // java.util.zip refuses duplicate names, so commons-compress writes the second copy.
        var bytes = new ByteArrayOutputStream();
        try (var in = new ZipInputStream(new ByteArrayInputStream(fixture("guide.docx")));
                var out = new ZipArchiveOutputStream(bytes)) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null; ) {
                byte[] content = in.readAllBytes();
                out.putArchiveEntry(new ZipArchiveEntry(entry.getName()));
                out.write(content);
                out.closeArchiveEntry();
                if (entry.getName().equals("word/document.xml")) {
                    out.putArchiveEntry(new ZipArchiveEntry(entry.getName()));
                    out.write(content);
                    out.closeArchiveEntry();
                }
            }
        }
        assertThat(extractor.extract(bytes.toByteArray(), "duplicate.docx")).isEmpty();
    }

    @Test
    void keepsPoiZipBombProtection_AC_004_2() throws IOException {
        byte[] bytes = docxWithText("readable ".repeat(250_000));
        assertThatThrownBy(() -> new XWPFDocument(new ByteArrayInputStream(bytes)))
                .hasStackTraceContaining("Zip bomb detected");
        assertThat(extractor.extract(bytes, "bomb.docx")).isEmpty();
        assertThat(ZipSecureFile.getMinInflateRatio()).isEqualTo(0.01);
    }

    @Test
    void readsDocxWithTheCommonsIoThatCsvImportNeeds_BUG_297() throws Exception {
        // commons-csv 1.12 reads through this class (commons-io 2.17+); POI must run on the same commons-io.
        Class.forName("org.apache.commons.io.input.UnsynchronizedBufferedReader");
        assertThat(extractor.extract(fixture("guide.docx"), "guide.docx")).contains("DOCX guide");
    }

    @Test
    void stripsNulThatPdfBoxEmitsForUnmappedGlyphs_BUG_293() {
        assertThat(cleaner.clean("Wiki\u0000 guide\u0000")).isEqualTo("Wiki guide");
        assertThat(cleaner.clean("\u0000 \u0000")).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("invalidMagicOrExtensionCases")
    void rejectsFalseMagicAndDisallowedExtensions_AC_004_4(byte[] bytes, String name) {
        assertThatThrownBy(() -> extractor.extract(bytes, name)).isInstanceOfSatisfying(CodedException.class, error -> {
            assertThat(error.getCode()).isEqualTo("MSG89");
            assertThat(error.getParams()).containsEntry("file_name", name);
        });
    }

    private static Stream<Arguments> invalidMagicOrExtensionCases() throws IOException {
        byte[] validPdf = fixture("guide.pdf");
        return Stream.of(
                Arguments.of(fixture("fake.pdf"), "fake.pdf"),
                Arguments.of(new byte[] {1, 2}, "short.pdf"),
                Arguments.of(validPdf, "guide.txt"),
                Arguments.of(validPdf, "guide.docx"),
                Arguments.of(validPdf, "guide"));
    }

    private static byte[] fixture(String name) throws IOException {
        try (var input = TextExtractorTest.class.getResourceAsStream("/wiki/" + name)) {
            return input.readAllBytes();
        }
    }

    private static byte[] docxWithText(String text) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var document = new XWPFDocument()) {
            document.createParagraph().createRun().setText(text);
            document.write(bytes);
        }
        return bytes.toByteArray();
    }

    private static byte[] ownerEncryptedPdf() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            document.addPage(new PDPage());
            document.protect(new StandardProtectionPolicy("owner", "", new AccessPermission()));
            document.save(bytes);
        }
        return bytes.toByteArray();
    }

    private byte[] pdf(String[]... pages) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String[] lines : pages) {
                var page = new PDPage();
                document.addPage(page);
                try (var stream = new PDPageContentStream(document, page)) {
                    stream.beginText();
                    stream.setFont(font, 12);
                    stream.setLeading(18);
                    stream.newLineAtOffset(45, 740);
                    for (String line : lines) {
                        stream.showText(line);
                        stream.newLine();
                    }
                    stream.endText();
                }
            }
            document.save(bytes);
        }
        return bytes.toByteArray();
    }

    private static void drawAt(PDPageContentStream stream, PDType1Font font, float x, float y, String text)
            throws IOException {
        stream.beginText();
        stream.setFont(font, 12);
        stream.newLineAtOffset(x, y);
        stream.showText(text);
        stream.endText();
    }
}
