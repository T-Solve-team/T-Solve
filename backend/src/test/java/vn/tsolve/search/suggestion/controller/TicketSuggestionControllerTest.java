package vn.tsolve.search.suggestion.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.search.query.dto.TicketSearchResultResponse;
import vn.tsolve.search.scope.dto.TicketDepartmentRef;
import vn.tsolve.search.scope.dto.TicketProjectRef;
import vn.tsolve.search.suggestion.dto.TicketSuggestionRequest;
import vn.tsolve.search.suggestion.service.TicketSuggestionService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.search.suggestion.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class TicketSuggestionControllerTest {
    private static final String PATH = "/api/v1/search/suggestions";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TicketSuggestionService service;

    @ParameterizedTest
    @MethodSource("bodies")
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void validatesSummaryAndDescriptionBeforeSuggesting_AC_009_4(
            String body, String code, String field, Integer maxLength) throws Exception {
        when(service.suggest(any(), any())).thenReturn(List.of());

        var result = mvc.perform(
                post(PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));

        if (code == null) {
            result.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            return;
        }
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
        if (maxLength != null) {
            result.andExpect(jsonPath("$.fieldErrors[0].params.max_length").value(maxLength));
        }
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> bodies() {
        return Stream.of(
                Arguments.of("{}", "MSG01", "summary", null),
                Arguments.of("{\"summary\":null}", "MSG01", "summary", null),
                Arguments.of("{\"summary\":\"\"}", "MSG01", "summary", null),
                Arguments.of("{\"summary\":\"   \"}", "MSG01", "summary", null),
                Arguments.of("{\"summary\":\"" + "x".repeat(256) + "\"}", "MSG02", "summary", 255),
                Arguments.of("{\"summary\":\"" + "x".repeat(255) + "\"}", null, null, null),
                Arguments.of(
                        "{\"summary\":\"Printer\",\"description\":\"" + "x".repeat(32768) + "\"}",
                        "MSG02",
                        "description",
                        32767),
                Arguments.of(
                        "{\"summary\":\"Printer\",\"description\":\"" + "x".repeat(32767) + "\"}", null, null, null),
                // a NUL in the summary
                Arguments.of("{\"summary\":\"Printer\\u0000jams\"}", "MSG06", "summary", null));
    }

    @Test
    @WithTSolveUser(roles = Role.EMPLOYEE)
    void refusesForgeTokenAnonymousCallersAndEmployees_AC_009_5() throws Exception {
        mvc.perform(post(PATH)
                        .with(anonymous())
                        .with(csrf())
                        .header("Authorization", "Bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJmb3JnZSJ9.signature")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Printer\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(post(PATH)
                        .with(anonymous())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Printer\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(post(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Printer\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void allowsProjectManagerAndIgnoresWorkspaceParameter_AC_009_5_AC_006_10() throws Exception {
        when(service.suggest(any(), any())).thenReturn(List.of());
        String body = "{\"summary\":\" Printer \",\"description\":\" Paper stuck \"}";
        mvc.perform(post(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(
                        post(PATH)
                                .with(csrf())
                                .param("workspaceId", "other")
                                .header("workspaceId", "other")
                                .header("X-Workspace-Id", "other")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"summary\":\" Printer \",\"description\":\" Paper stuck \",\"workspaceId\":\"other\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        ArgumentCaptor<TicketSuggestionRequest> requests = ArgumentCaptor.forClass(TicketSuggestionRequest.class);
        verify(service, times(2)).suggest(any(), requests.capture());
        assertThat(requests.getAllValues())
                .containsExactly(
                        new TicketSuggestionRequest(" Printer ", " Paper stuck "),
                        new TicketSuggestionRequest(" Printer ", " Paper stuck "));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void returnsResultArrayWithTicketFields_AC_009_1() throws Exception {
        UUID ticket = UUID.fromString("70000000-0000-0000-0000-000000000001");
        UUID project = UUID.fromString("80000000-0000-0000-0000-000000000001");
        UUID department = UUID.fromString("90000000-0000-0000-0000-000000000001");
        when(service.suggest(any(), any()))
                .thenReturn(List.of(new TicketSearchResultResponse(
                        ticket,
                        "Printer jams",
                        new TicketProjectRef(project, "IT"),
                        new TicketDepartmentRef(department, "Support"),
                        "PUBLISHED",
                        "DEPARTMENT",
                        "Remove stuck paper",
                        75,
                        4,
                        OffsetDateTime.parse("2026-10-01T00:00:00+07:00"))));
        mvc.perform(post(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"summary\":\"Printer\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ticketId").value(ticket.toString()))
                .andExpect(jsonPath("$[0].title").value("Printer jams"))
                .andExpect(jsonPath("$[0].project.projectId").value(project.toString()))
                .andExpect(jsonPath("$[0].project.name").value("IT"))
                .andExpect(jsonPath("$[0].department.departmentId").value(department.toString()))
                .andExpect(jsonPath("$[0].department.name").value("Support"))
                .andExpect(jsonPath("$[0].excerpt").value("Remove stuck paper"))
                .andExpect(jsonPath("$[0].helpfulRate").value(75))
                .andExpect(jsonPath("$[0].resolvedAt").value("2026-10-01T00:00:00+07:00"));
    }
}
