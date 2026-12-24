package vn.tsolve.analytics;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import vn.tsolve.analytics.controller.DashboardController;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse;
import vn.tsolve.analytics.exception.InvalidDashboardFilterException;
import vn.tsolve.analytics.service.DashboardService;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;

@WebMvcTest(DashboardController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class DashboardControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockBean
    private DashboardService service;

    @ParameterizedTest
    @MethodSource("allowedCallers")
    void servesAllowedRolesWithContractShapeAndPassesFilters_AC_004_1(
            TSolveUser user,
            MultiValueMap<String, String> params,
            String from,
            String to,
            String departmentId,
            String projectId)
            throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 7);
        var zero = KnowledgeDashboardResponse.Rate.of(0, 0);
        var response = new KnowledgeDashboardResponse(
                new KnowledgeDashboardResponse.Period(date, date),
                new KnowledgeDashboardResponse.Options(List.of(), List.of()),
                new KnowledgeDashboardResponse.Outcomes(
                        0,
                        0,
                        0,
                        null,
                        0,
                        0,
                        0,
                        List.of(new KnowledgeDashboardResponse.DayOutcome(date, 0, 0, 0)),
                        List.of()),
                new KnowledgeDashboardResponse.Coverage(0, 0, null, List.of()),
                new KnowledgeDashboardResponse.Feedback(0, 0, null, List.of(), List.of()),
                new KnowledgeDashboardResponse.KnowledgeGaps(null),
                new KnowledgeDashboardResponse.IssueAssist(
                        0,
                        zero,
                        zero,
                        zero,
                        zero,
                        zero,
                        zero,
                        null,
                        List.of(),
                        null,
                        0,
                        KnowledgeDashboardResponse.BaselineStatus.NOT_ENOUGH_DATA,
                        null,
                        0,
                        null,
                        null,
                        List.of()),
                new KnowledgeDashboardResponse.Chatbot(zero, null),
                new KnowledgeDashboardResponse.Freshness(null, false));
        when(service.dashboard(any(), any(), any(), any(), any())).thenReturn(response);

        mvc.perform(get("/api/v1/dashboard").with(auth(user)).params(params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.from").value("2026-11-07"))
                .andExpect(jsonPath("$.period.to").value("2026-11-07"))
                .andExpect(jsonPath("$.options.departments").isArray())
                .andExpect(jsonPath("$.options.projects").isArray())
                .andExpect(jsonPath("$.outcomes.approved").value(0))
                .andExpect(jsonPath("$.outcomes.rejected").value(0))
                .andExpect(jsonPath("$.outcomes.changesRequested").value(0))
                .andExpect(jsonPath("$.outcomes.pendingReview").value(0))
                .andExpect(jsonPath("$.outcomes.expired").value(0))
                .andExpect(jsonPath("$.outcomes", hasKey("approvalRate")))
                .andExpect(jsonPath("$.outcomes.approvalRate").value(nullValue()))
                .andExpect(jsonPath("$.outcomes.perDay[0].date").value("2026-11-07"))
                .andExpect(jsonPath("$.outcomes.perDay[0].approved").value(0))
                .andExpect(jsonPath("$.outcomes.perDay[0].rejected").value(0))
                .andExpect(jsonPath("$.outcomes.perDay[0].changesRequested").value(0))
                .andExpect(jsonPath("$.outcomes.perProject").isArray())
                .andExpect(jsonPath("$.coverage.publishedTickets").value(0))
                .andExpect(jsonPath("$.coverage.allTickets").value(0))
                .andExpect(jsonPath("$.coverage", hasKey("publishedShare")))
                .andExpect(jsonPath("$.coverage.publishedShare").value(nullValue()))
                .andExpect(jsonPath("$.coverage.perDepartment").isArray())
                .andExpect(jsonPath("$.feedback.helpful").value(0))
                .andExpect(jsonPath("$.feedback.notHelpful").value(0))
                .andExpect(jsonPath("$.feedback", hasKey("helpfulRate")))
                .andExpect(jsonPath("$.feedback.helpfulRate").value(nullValue()))
                .andExpect(jsonPath("$.feedback.topRated").isArray())
                .andExpect(jsonPath("$.feedback.lowestRated").isArray())
                .andExpect(jsonPath("$.outcomes.needsUpdate").value(0))
                .andExpect(jsonPath("$.knowledgeGaps.openTopics").value(nullValue()))
                .andExpect(jsonPath("$.issueAssist.accuracy.numerator").value(0))
                .andExpect(jsonPath("$.issueAssist.accuracy.value").value(nullValue()))
                .andExpect(jsonPath("$.chatbot.countedThrough").value(nullValue()))
                .andExpect(jsonPath("$.freshness.lastRunFailed").value(false));
        verify(service).dashboard(user, from, to, departmentId, projectId);
    }

    @ParameterizedTest
    @MethodSource("serviceErrors")
    void rendersServiceErrorAsProblemDetail_AC_004_3_AC_004_5_AC_004_7_AC_006_19(
            Role role, RuntimeException failure, HttpStatus expectedStatus, String code) throws Exception {
        when(service.dashboard(any(), any(), any(), any(), any())).thenThrow(failure);
        mvc.perform(get("/api/v1/dashboard").with(auth(user(role))))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.issueAssist").doesNotExist());
    }

    @ParameterizedTest
    @MethodSource("unauthorizedCallers")
    void rejectsUnauthorizedCallerBeforeService_AC_004_14(
            RequestPostProcessor caller, HttpStatus expectedStatus, String code) throws Exception {
        mvc.perform(get("/api/v1/dashboard").with(caller))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(jsonPath("$.code").value(code));
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> allowedCallers() {
        var filters = new LinkedMultiValueMap<String, String>();
        filters.add("from", "2026-11-01");
        filters.add("to", "2026-11-07");
        filters.add("departmentId", "raw-department");
        filters.add("projectId", "raw-project");
        var empty = new LinkedMultiValueMap<String, String>();
        return Stream.of(
                Arguments.of(user(Role.ADMIN), filters, "2026-11-01", "2026-11-07", "raw-department", "raw-project"),
                Arguments.of(user(Role.PROJECT_MANAGER), empty, null, null, null, null));
    }

    private static Stream<Arguments> serviceErrors() {
        return Stream.of(
                Arguments.of(Role.ADMIN, new InvalidDashboardFilterException("MSG39"), BAD_REQUEST, "MSG39"),
                Arguments.of(Role.ADMIN, new InvalidDashboardFilterException("MSG06"), BAD_REQUEST, "MSG06"),
                Arguments.of(Role.ADMIN, new NotFoundException("MSG04", Map.of()), NOT_FOUND, "MSG04"),
                Arguments.of(Role.PROJECT_MANAGER, new AccessDeniedException("MSG08"), FORBIDDEN, "MSG08"),
                Arguments.of(Role.ADMIN, new IllegalStateException("Source failed"), INTERNAL_SERVER_ERROR, "MSG06"));
    }

    private static Stream<Arguments> unauthorizedCallers() {
        RequestPostProcessor anonymous = request -> request;
        return Stream.of(
                Arguments.of(auth(user()), HttpStatus.FORBIDDEN, "MSG08"),
                Arguments.of(anonymous, HttpStatus.UNAUTHORIZED, "MSG07"));
    }

    private static TSolveUser user(Role... roles) {
        return new TSolveUser(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "user@example.test",
                "Test User",
                Set.of(roles));
    }

    private static RequestPostProcessor auth(TSolveUser user) {
        var token = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return authentication(token);
    }
}
