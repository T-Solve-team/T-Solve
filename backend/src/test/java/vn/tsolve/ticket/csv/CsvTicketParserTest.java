package vn.tsolve.ticket.csv;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.exception.CsvFileRejectedException;

class CsvTicketParserTest {

    private static final String HEADER = "ticket_id,title,symptoms,root_cause,resolution_steps,scope";

    private final CsvTicketParser parser = new CsvTicketParser();

    private ParsedCsv parse(String text) {
        return parser.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), ImportType.WITH_SOLUTION);
    }

    private static CsvFileRejectedException rejected(Runnable call) {
        try {
            call.run();
        } catch (CsvFileRejectedException e) {
            return e;
        }
        throw new AssertionError("expected CsvFileRejectedException");
    }

    @Test
    void readsRowsByHeaderName() {
        ParsedCsv csv = parse(HEADER + ",workaround\nT-1,Login fails,Error 500,Bad token,Restart,All users,None\n");

        assertThat(csv.rows()).hasSize(1);
        ParsedCsv.Row row = csv.rows().get(0);
        assertThat(row.rowNo()).isEqualTo(1);
        ImportPreviewRow.Values v = row.values();
        assertThat(v.ticketId()).isEqualTo("T-1");
        assertThat(v.title()).isEqualTo("Login fails");
        assertThat(v.resolutionSteps()).isEqualTo("Restart");
        assertThat(v.workaround()).isEqualTo("None");
        assertThat(v.description()).isNull();
    }

    @ParameterizedTest
    @MethodSource("unreadableFiles")
    void rejectsAFileItCannotReadOrWithoutDataRows_AC_001_3_AC_001_6(byte[] bytes, String code) {
        CsvFileRejectedException e =
                rejected(() -> parser.parse(new ByteArrayInputStream(bytes), ImportType.WITH_SOLUTION));

        assertThat(e.getCode()).isEqualTo(code);
    }

    static Stream<Arguments> unreadableFiles() {
        return Stream.of(
                Arguments.of(
                        (HEADER + "\nT-1,Lỗi đăng nhập,a,b,c,d\n").getBytes(Charset.forName("windows-1258")), "MSG27"),
                Arguments.of((HEADER + "\nT-1,\"never closed,a,b,c,d\n").getBytes(StandardCharsets.UTF_8), "MSG27"),
                Arguments.of("".getBytes(StandardCharsets.UTF_8), "MSG27"),
                Arguments.of((HEADER + ",Title\nT-1,a,b,c,d,e,f\n").getBytes(StandardCharsets.UTF_8), "MSG27"),
                Arguments.of((HEADER + "\n").getBytes(StandardCharsets.UTF_8), "MSG04"));
    }

    private ParsedCsv parseWithoutSolutions(String text) {
        return parser.parse(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), ImportType.WITHOUT_SOLUTION);
    }

    @Test
    void fileWithoutSolutionsNeedsOnlyTicketIdAndTitle_AC_012_3() {
        ParsedCsv csv = parseWithoutSolutions("ticket_id,title\nT-1,Login fails\n");

        assertThat(csv.rows()).hasSize(1);
        assertThat(csv.rows().get(0).values().title()).isEqualTo("Login fails");
    }

    @Test
    void fileWithoutSolutionsIgnoresSolutionColumns_AC_012_4() {
        ParsedCsv csv = parseWithoutSolutions(
                "ticket_id,title,description,author,resolved_date,symptoms,root_cause,resolution_steps,workaround,scope\n"
                        + "T-1,Login fails,Long story,Anh,2026-10-01,a,b,c,d,e\n");

        ImportPreviewRow.Values v = csv.rows().get(0).values();
        assertThat(v.description()).isEqualTo("Long story");
        assertThat(v.author()).isEqualTo("Anh");
        assertThat(v.resolvedDate()).isEqualTo("2026-10-01");
        assertThat(v.symptoms()).isNull();
        assertThat(v.rootCause()).isNull();
        assertThat(v.resolutionSteps()).isNull();
        assertThat(v.workaround()).isNull();
        assertThat(v.scope()).isNull();
    }

    static Stream<Arguments> headersMissingAColumn() {
        String semicolons = HEADER.replace(',', ';') + "\nT-1;a;b;c;d;e\n";
        return Stream.of(
                Arguments.of(ImportType.WITHOUT_SOLUTION, "description\nx\n", "ticket_id, title"),
                Arguments.of(
                        ImportType.WITH_SOLUTION,
                        "ticket_id,title,symptoms\nT-1,a,b\n",
                        "root_cause, resolution_steps"),
                // the template without Solutions uploaded as a file with them
                Arguments.of(
                        ImportType.WITH_SOLUTION, "ticket_id,title\nT-1,Login fails\n", "root_cause, resolution_steps"),
                Arguments.of(ImportType.WITH_SOLUTION, semicolons, "ticket_id, title, root_cause, resolution_steps"));
    }

    @ParameterizedTest
    @MethodSource("headersMissingAColumn")
    void listsEveryMissingRequiredColumn_AC_001_5_AC_012_3_AC_016_1(ImportType type, String text, String columns) {
        CsvFileRejectedException e =
                rejected(() -> parser.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), type));

        assertThat(e.getCode()).isEqualTo("MSG29");
        assertThat(e.getParams()).isEqualTo(Map.of("column_names", columns));
    }

    @Test
    void readsAFileWithoutSymptomsAndScopeColumns_AC_001_5() {
        var csv = parse("ticket_id,title,root_cause,resolution_steps\nT-1,a,b,c\n");

        assertThat(csv.rows().get(0).values().symptoms()).isNull();
        assertThat(csv.rows().get(0).values().scope()).isNull();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\uFEFF" + HEADER + "\nT-1,a,b,c,d,e\n",
                " Ticket_ID ,TITLE,Symptoms,root_cause,resolution_steps,scope\nT-1,a,b,c,d,e\n"
            })
    void matchesHeaderNamesPastAByteOrderMarkCaseAndSpaces_AC_001_7(String text) {
        assertThat(parse(text).rows().get(0).values().ticketId()).isEqualTo("T-1");
    }

    @Test
    void ignoresColumnsNotInTheTemplateAndEmptyHeaderCells_AC_001_8() {
        ParsedCsv csv = parse(HEADER + ", ,priority\nT-1,a,b,c,d,e,ignored,high\n");

        assertThat(csv.rows()).hasSize(1);
        assertThat(csv.rows().get(0).values().scope()).isEqualTo("e");
    }

    @Test
    void readsCommasQuotesAndLineBreaksInsideQuotedValues_AC_001_12() {
        String text = HEADER + "\r\n"
                + "T-1,\"Login, then fail\",\"He said \"\"no\"\"\",\"line one\r\nline two\",\"a\nb\",e\r\n";

        ParsedCsv.Row row = parse(text).rows().get(0);

        assertThat(row.values().title()).isEqualTo("Login, then fail");
        assertThat(row.values().symptoms()).isEqualTo("He said \"no\"");
        assertThat(row.values().rootCause()).isEqualTo("line one\r\nline two");
        assertThat(row.values().resolutionSteps()).isEqualTo("a\nb");
    }

    @Test
    void numbersRowsByRecordSoMultiLineValuesCountOnce() {
        ParsedCsv csv = parse(HEADER + "\nT-1,a,\"x\ny\",c,d,e\nT-2,a,b,c,d,e\n");

        assertThat(csv.rows()).extracting(ParsedCsv.Row::rowNo).containsExactly(1, 2);
    }

    @Test
    void skipsBlankLines() {
        ParsedCsv csv = parse(HEADER + "\nT-1,a,b,c,d,e\n\n\nT-2,a,b,c,d,e\n\n");

        assertThat(csv.rows()).extracting(r -> r.values().ticketId()).containsExactly("T-1", "T-2");
    }

    @Test
    void readsMissingTrailingCellsAsNull() {
        ParsedCsv csv = parse(HEADER + "\nT-1,a,b\n");

        ImportPreviewRow.Values v = csv.rows().get(0).values();
        assertThat(v.symptoms()).isEqualTo("b");
        assertThat(v.rootCause()).isNull();
        assertThat(v.scope()).isNull();
    }
}
