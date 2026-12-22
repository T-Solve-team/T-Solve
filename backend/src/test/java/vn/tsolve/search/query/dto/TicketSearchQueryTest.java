package vn.tsolve.search.query.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.domain.PageRequest;
import vn.tsolve.search.query.exception.InvalidSearchQueryException;

class TicketSearchQueryTest {
    private static final UUID DEPARTMENT = UUID.fromString("80000000-0000-0000-0000-00000000000a");
    private static final UUID PROJECT = UUID.fromString("70000000-0000-0000-0000-000000000001");

    @ParameterizedTest
    @MethodSource("invalidQueries")
    void rejectsInvalidQueriesWithTheirCodeAndField_AC_007_7_BUG_155_BUG_157_BUG_158(
            Map<String, String> params, String code, String field) {
        assertThatThrownBy(() -> parse(params)).isInstanceOfSatisfying(InvalidSearchQueryException.class, error -> {
            assertThat(error.getCode()).isEqualTo(code);
            assertThat(error.getField()).isEqualTo(field);
        });
    }

    private static Stream<Arguments> invalidQueries() {
        List<Arguments> rows = new ArrayList<>();
        for (String blank : new String[] {null, "", "   ", "\t\n"}) {
            rows.add(Arguments.of(row("q", blank), "MSG01", "q"));
        }
        for (String tooLong : new String[] {"x".repeat(201), "😀".repeat(201), " " + "x".repeat(201)}) {
            rows.add(Arguments.of(row("q", tooLong), "MSG02", "q"));
        }
        rows.add(Arguments.of(row("resolvedFrom", "2026-10-02", "resolvedTo", "2026-10-01"), "MSG39", null));
        rows.add(Arguments.of(row("page", "2147483647", "size", "20"), "MSG06", null));
        rows.add(Arguments.of(row("page", "107374183", "size", "20"), "MSG06", null));
        invalidValues("departmentId", "not-a-uuid", "1-1-1-1-1", "").forEach(rows::add);
        invalidValues("projectId", "not-a-uuid", "1-1-1-1-1", "").forEach(rows::add);
        invalidValues("source", "BAD", "csv", "").forEach(rows::add);
        invalidValues("status", "DRAFT", "UNPUBLISHED", "published", "").forEach(rows::add);
        invalidValues("scope", "TEAM", "company", "").forEach(rows::add);
        invalidValues("mine", "1", "TRUE", "").forEach(rows::add);
        invalidValues("page", "-1", "2147483648", "1.0", "").forEach(rows::add);
        invalidValues("size", "0", "101", "ten", "").forEach(rows::add);
        for (String date : new String[] {
            "+999999999-12-31",
            "2026-1-5",
            "2026-02-30",
            "2025-02-29",
            "2026-10-01T00:00:00Z",
            " 2026-10-01",
            "",
            "0000-01-01"
        }) {
            invalidValues("resolvedFrom", date).forEach(rows::add);
            invalidValues("resolvedTo", date).forEach(rows::add);
        }
        return rows.stream();
    }

    private static List<Arguments> invalidValues(String name, String... values) {
        List<Arguments> rows = new ArrayList<>();
        for (String value : values) {
            rows.add(Arguments.of(row(name, value), "MSG06", null));
        }
        return rows;
    }

    @ParameterizedTest
    @MethodSource("validQueries")
    void parsesTheTrimmedQueryFiltersAndPaging_AC_007_1_AC_007_3_BUG_155_BUG_157(
            Map<String, String> params, TicketSearchQuery expected) {
        assertThat(parse(params)).isEqualTo(expected);
    }

    private static Stream<Arguments> validQueries() {
        RankFilter none = RankFilter.NONE;
        LocalDate first = LocalDate.of(2026, 10, 1);
        LocalDate second = LocalDate.of(2026, 10, 2);
        return Stream.of(
                Arguments.of(row(), new TicketSearchQuery("VPN", none, PageRequest.of(0, 20))),
                Arguments.of(row("q", "  VPN  "), new TicketSearchQuery("VPN", none, PageRequest.of(0, 20))),
                Arguments.of(
                        row("q", "x".repeat(200) + "   "),
                        new TicketSearchQuery("x".repeat(200), none, PageRequest.of(0, 20))),
                Arguments.of(
                        row("q", "😀".repeat(200)),
                        new TicketSearchQuery("😀".repeat(200), none, PageRequest.of(0, 20))),
                Arguments.of(
                        row("page", "2147483647", "size", "1"),
                        new TicketSearchQuery("VPN", none, PageRequest.of(Integer.MAX_VALUE, 1))),
                Arguments.of(
                        row(
                                "departmentId", DEPARTMENT.toString().toUpperCase(),
                                "projectId", PROJECT.toString(),
                                "source", "UPDATE",
                                "status", "NEEDS_UPDATE",
                                "scope", "PROJECT",
                                "mine", "true",
                                "resolvedFrom", "2026-10-01",
                                "resolvedTo", "2026-10-01",
                                "page", "2",
                                "size", "100"),
                        new TicketSearchQuery(
                                "VPN",
                                new RankFilter(
                                        DEPARTMENT, PROJECT, "UPDATE", "NEEDS_UPDATE", "PROJECT", true, first, first),
                                PageRequest.of(2, 100))),
                Arguments.of(
                        row("mine", "false", "source", "CSV", "status", "PUBLISHED", "scope", "COMPANY"),
                        new TicketSearchQuery(
                                "VPN",
                                new RankFilter(null, null, "CSV", "PUBLISHED", "COMPANY", false, null, null),
                                PageRequest.of(0, 20))),
                Arguments.of(
                        row("resolvedFrom", "2026-10-01"),
                        new TicketSearchQuery(
                                "VPN",
                                new RankFilter(null, null, null, null, null, false, first, null),
                                PageRequest.of(0, 20))),
                Arguments.of(
                        row("resolvedTo", "2026-10-02"),
                        new TicketSearchQuery(
                                "VPN",
                                new RankFilter(null, null, null, null, null, false, null, second),
                                PageRequest.of(0, 20))),
                Arguments.of(
                        row("resolvedFrom", "2026-10-01", "resolvedTo", "2026-10-02"),
                        new TicketSearchQuery(
                                "VPN",
                                new RankFilter(null, null, null, null, null, false, first, second),
                                PageRequest.of(0, 20))));
    }

    /** The parameters by name, the query "VPN" unless given; a null value is a parameter that was not sent. */
    private static Map<String, String> row(String... namesAndValues) {
        Map<String, String> params = new HashMap<>();
        params.put("q", "VPN");
        for (int i = 0; i < namesAndValues.length; i += 2) {
            params.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return params;
    }

    private static TicketSearchQuery parse(Map<String, String> params) {
        return TicketSearchQuery.parse(
                params.get("q"),
                params.get("departmentId"),
                params.get("projectId"),
                params.get("source"),
                params.get("status"),
                params.get("scope"),
                params.get("mine"),
                params.get("resolvedFrom"),
                params.get("resolvedTo"),
                params.get("page"),
                params.get("size"));
    }
}
