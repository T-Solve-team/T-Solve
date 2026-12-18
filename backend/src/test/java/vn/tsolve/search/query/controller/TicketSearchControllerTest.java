package vn.tsolve.search.query.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.search.query.dto.RankFilter;
import vn.tsolve.search.query.dto.TicketSearchQuery;
import vn.tsolve.search.query.service.TicketSearchService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.search.query.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class TicketSearchControllerTest {
    private static final String PATH = "/api/v1/search/tickets";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TicketSearchService tickets;

    @ParameterizedTest
    @MethodSource("rejectedRequests")
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void answers400WithTheCodeAndTheFieldErrorBeforeSearching_AC_007_7_BUG_150(
            Map<String, String> params, String code, String field) throws Exception {
        when(tickets.search(any(), any())).thenReturn(Page.empty(PageRequest.of(0, 20)));
        MockHttpServletRequestBuilder request = get(PATH);
        params.forEach(request::param);

        var result = mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
        if (field != null) {
            result.andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
        }
        if ("MSG02".equals(code)) {
            result.andExpect(jsonPath("$.fieldErrors[0].params.field_name").value("q"))
                    .andExpect(jsonPath("$.fieldErrors[0].params.max_length").value(200));
        }
        verifyNoInteractions(tickets);
    }

    private static Stream<Arguments> rejectedRequests() {
        return Stream.of(
                // missing or blank q
                Arguments.of(Map.of(), "MSG01", "q"),
                Arguments.of(Map.of("q", ""), "MSG01", "q"),
                Arguments.of(Map.of("q", "   "), "MSG01", "q"),
                Arguments.of(Map.of("q", "\t\n"), "MSG01", "q"),
                // BUG-150: a NUL byte in q
                Arguments.of(Map.of("q", "\0"), "MSG01", "q"),
                Arguments.of(Map.of("q", "a\0b"), "MSG06", "q"),
                Arguments.of(Map.of("q", "\0VPN"), "MSG06", "q"),
                Arguments.of(Map.of("q", "VPN\0"), "MSG06", "q"),
                // q longer than 200 characters, by code points
                Arguments.of(Map.of("q", "x".repeat(201)), "MSG02", "q"),
                Arguments.of(Map.of("q", "😀".repeat(201)), "MSG02", "q"),
                // a value TicketSearchQuery rejects
                Arguments.of(Map.of("q", "VPN", "departmentId", "not-a-uuid"), "MSG06", null),
                Arguments.of(
                        Map.of("q", "VPN", "resolvedFrom", "2026-10-02", "resolvedTo", "2026-10-01"), "MSG39", null));
    }

    @ParameterizedTest
    @MethodSource("acceptedQueries")
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void acceptsTheBoundariesOfQAndTheOffset_BUG_155_BUG_157(Map<String, String> params, String q, long offset)
            throws Exception {
        when(tickets.search(any(), any())).thenReturn(Page.empty(PageRequest.of(0, 20)));
        MockHttpServletRequestBuilder request = get(PATH);
        params.forEach(request::param);

        mvc.perform(request).andExpect(status().isOk());

        ArgumentCaptor<TicketSearchQuery> query = ArgumentCaptor.forClass(TicketSearchQuery.class);
        verify(tickets).search(any(), query.capture());
        assertThat(query.getValue().q()).isEqualTo(q);
        assertThat(query.getValue().page().getOffset()).isEqualTo(offset);
    }

    private static Stream<Arguments> acceptedQueries() {
        String emoji = "😀".repeat(200);
        return Stream.of(
                Arguments.of(Map.of("q", "x".repeat(200) + "   "), "x".repeat(200), 0L),
                Arguments.of(Map.of("q", emoji), emoji, 0L),
                Arguments.of(Map.of("q", "VPN", "page", "2147483647", "size", "1"), "VPN", (long) Integer.MAX_VALUE));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void bindsEveryFilterAndIgnoresTheWorkspaceParameter_AC_007_3_AC_006_10() throws Exception {
        UUID departmentId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(tickets.search(any(), any())).thenReturn(Page.empty(PageRequest.of(0, 20)));

        mvc.perform(get(PATH)
                        .param("q", "  VPN  ")
                        .param("departmentId", departmentId.toString())
                        .param("projectId", projectId.toString())
                        .param("source", "UPDATE")
                        .param("status", "NEEDS_UPDATE")
                        .param("scope", "PROJECT")
                        .param("mine", "true")
                        .param("resolvedFrom", "2026-10-01")
                        .param("resolvedTo", "2026-10-02")
                        .param("workspaceId", "other")
                        .header("X-Workspace-Id", "other"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(20));

        verify(tickets)
                .search(
                        any(),
                        eq(new TicketSearchQuery(
                                "VPN",
                                new RankFilter(
                                        departmentId,
                                        projectId,
                                        "UPDATE",
                                        "NEEDS_UPDATE",
                                        "PROJECT",
                                        true,
                                        LocalDate.of(2026, 10, 1),
                                        LocalDate.of(2026, 10, 2)),
                                PageRequest.of(0, 20))));
    }

    @Test
    @WithTSolveUser
    void answers401And403_AC_007_8() throws Exception {
        mvc.perform(get(PATH).with(anonymous()).param("q", "VPN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(get(PATH).param("q", "VPN"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(tickets);
    }
}
