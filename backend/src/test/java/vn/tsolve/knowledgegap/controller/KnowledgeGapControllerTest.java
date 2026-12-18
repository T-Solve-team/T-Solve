package vn.tsolve.knowledgegap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapListQuery;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapExampleResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.dto.RenameKnowledgeGapRequest;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.exception.KnowledgeGapClosedException;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.KnowledgeGapCommandService;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.knowledgegap.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class KnowledgeGapControllerTest {

    private static final String PATH = "/api/v1/knowledge-gaps";
    private static final String DEPARTMENTS_PATH = PATH + "/departments";
    private static final String ASSIGNEES_PATH = PATH + "/assignees";
    private static final UUID GAP_ID = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final String DETAIL_PATH = PATH + "/" + GAP_ID;
    private static final String ASSIGNMENT_PATH = DETAIL_PATH + "/assignment";
    private static final String TITLE_PATH = DETAIL_PATH + "/title";
    private static final String CLOSE_PATH = DETAIL_PATH + "/close";
    private static final UUID DEPARTMENT_ID = UUID.fromString("80000000-0000-0000-0000-000000000002");
    private static final UUID ASSIGNEE_ID = UUID.fromString("80000000-0000-0000-0000-000000000003");
    private static final UUID LINK_ID = UUID.fromString("80000000-0000-0000-0000-000000000004");
    private static final UUID PREV_LINK_ID = UUID.fromString("80000000-0000-0000-0000-000000000005");
    private static final String VALID_ASSIGN_BODY =
            "{\"assigneeId\":\"" + ASSIGNEE_ID + "\",\"dueDate\":\"2026-12-15\"}";
    private static final String VALID_RENAME_BODY = "{\"title\":\"VPN disconnects on wake\"}";
    private static final String VALID_CLOSE_BODY = "{\"linkType\":\"SOLUTION\",\"linkId\":\"" + LINK_ID + "\"}";

    /** One call of the API: the verb, the path and the JSON body of a write. */
    record Call(HttpMethod method, String path, String body) {}

    private static final List<Call> EVERY_ENDPOINT = List.of(
            new Call(HttpMethod.GET, PATH, null),
            new Call(HttpMethod.GET, DEPARTMENTS_PATH, null),
            new Call(HttpMethod.GET, DETAIL_PATH, null),
            new Call(HttpMethod.GET, ASSIGNEES_PATH, null),
            new Call(HttpMethod.PUT, ASSIGNMENT_PATH, VALID_ASSIGN_BODY),
            new Call(HttpMethod.PUT, TITLE_PATH, VALID_RENAME_BODY),
            new Call(HttpMethod.POST, CLOSE_PATH, VALID_CLOSE_BODY));

    @Autowired
    private MockMvc mvc;

    @MockBean
    private KnowledgeGapQueryService queryService;

    @MockBean
    private KnowledgeGapCommandService commandService;

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            nullValues = "none",
            value = {
                "no session, none, 401, MSG07",
                "employee without a gap role, EMPLOYEE, 403, MSG08",
                "admin only, ADMIN, 403, MSG08"
            })
    void answers401WithoutSessionAnd403ForRolesWithoutKnowledgeGapAccessOnEveryEndpoint_Edge15_AC_003_8(
            String label, String roleName, int expectedStatus, String expectedCode) throws Exception {
        RequestPostProcessor caller = null;
        if (roleName != null) {
            caller = signedInAs("EMPLOYEE".equals(roleName) ? new Role[0] : new Role[] {Role.valueOf(roleName)});
        }

        for (Call call : EVERY_ENDPOINT) {
            perform(call, caller)
                    .andExpect(status().is(expectedStatus))
                    .andExpect(jsonPath("$.code").value(expectedCode));
        }

        verifyNoInteractions(queryService, commandService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writesAResolverMayNotMake")
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void answers403Msg08WhenTicketResolverAssignsOrRenames_AC_004_8_AC_007_3(String label, Call call) throws Exception {
        perform(call, null)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        verifyNoInteractions(commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsPagedKnowledgeGapsMatchingContract_AC_003_1() throws Exception {
        KnowledgeGapResponse row = new KnowledgeGapResponse(
                GAP_ID,
                "VPN connection drops",
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.OPEN,
                true,
                9,
                4,
                Instant.parse("2026-12-09T08:00:00Z"),
                new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                LocalDate.of(2026, 12, 15),
                false);
        when(queryService.list(any(), any())).thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.content[0].title").value("VPN connection drops"))
                .andExpect(jsonPath("$.content[0].department.id").value(DEPARTMENT_ID.toString()))
                .andExpect(jsonPath("$.content[0].department.name").value("IT"))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].reopened").value(true))
                .andExpect(jsonPath("$.content[0].signalCount").value(9))
                .andExpect(jsonPath("$.content[0].signalCountLast30Days").value(4))
                .andExpect(jsonPath("$.content[0].lastSignalAt").value("2026-12-09T08:00:00Z"))
                .andExpect(jsonPath("$.content[0].assignee.id").value(ASSIGNEE_ID.toString()))
                .andExpect(jsonPath("$.content[0].assignee.name").value("Alice Nguyen"))
                .andExpect(jsonPath("$.content[0].dueDate").value("2026-12-15"))
                .andExpect(jsonPath("$.content[0].overdue").value(false))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.totalPages").value(1));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void
            answersEmptyPageForResolverWithNoAssignedTopicsAndCapsSizeAbove100To100WithoutRefusing_Edge15_Edge16_AC_003_4_AC_003_8()
                    throws Exception {
        when(queryService.list(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 100), 0));

        mvc.perform(get(PATH)
                        .param("status", "ALL")
                        .param("assignedToMe", "true")
                        .param("departmentId", "none")
                        .param("page", "2")
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page.size").value(100))
                .andExpect(jsonPath("$.page.totalElements").value(0));

        ArgumentCaptor<GapListQuery> captor = ArgumentCaptor.forClass(GapListQuery.class);
        verify(queryService).list(any(), captor.capture());
        assertThat(captor.getValue())
                .isEqualTo(new GapListQuery(GapListQuery.StatusFilter.ALL, true, null, true, 2, 100));
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void returnsDepartmentsIncludingNullIdForNoDepartment_AC_003_7() throws Exception {
        when(queryService.departments(any()))
                .thenReturn(List.of(
                        new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                        new GapDepartmentResponse(null, "No Department")));

        mvc.perform(get(DEPARTMENTS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(DEPARTMENT_ID.toString()))
                .andExpect(jsonPath("$[0].name").value("IT"))
                .andExpect(jsonPath("$[1].id").isEmpty())
                .andExpect(jsonPath("$[1].name").value("No Department"));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsKnowledgeGapDetailMatchingContract_AC_003_5() throws Exception {
        KnowledgeGapDetailResponse detail = new KnowledgeGapDetailResponse(
                GAP_ID,
                "VPN connection drops",
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.CLOSED,
                true,
                9,
                4,
                Instant.parse("2026-12-09T08:00:00Z"),
                new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                LocalDate.of(2026, 12, 15),
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(
                        new KnowledgeGapExampleResponse(
                                "VPN drops on reconnect",
                                GapSignalKind.ISSUE,
                                Instant.parse("2026-12-09T08:00:00Z"),
                                "SUP-42"),
                        new KnowledgeGapExampleResponse(
                                "How to fix VPN?",
                                GapSignalKind.CHATBOT_WEB,
                                Instant.parse("2026-12-08T08:00:00Z"),
                                null)),
                Instant.parse("2026-12-09T09:00:00Z"),
                "Bob Tran",
                new KnowledgeGapLinkResponse(GapLinkType.SOLUTION, LINK_ID, "VPN Fix Runbook"),
                Instant.parse("2026-12-05T08:00:00Z"),
                new KnowledgeGapLinkResponse(GapLinkType.WIKI_PAGE, PREV_LINK_ID, "Old VPN Guide"));
        when(queryService.detail(any(), eq(GAP_ID.toString()))).thenReturn(detail);

        mvc.perform(get(DETAIL_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.title").value("VPN connection drops"))
                .andExpect(jsonPath("$.department.id").value(DEPARTMENT_ID.toString()))
                .andExpect(jsonPath("$.department.name").value("IT"))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.reopened").value(true))
                .andExpect(jsonPath("$.signalCount").value(9))
                .andExpect(jsonPath("$.signalCountLast30Days").value(4))
                .andExpect(jsonPath("$.lastSignalAt").value("2026-12-09T08:00:00Z"))
                .andExpect(jsonPath("$.assignee.id").value(ASSIGNEE_ID.toString()))
                .andExpect(jsonPath("$.assignee.name").value("Alice Nguyen"))
                .andExpect(jsonPath("$.dueDate").value("2026-12-15"))
                .andExpect(jsonPath("$.overdue").value(false))
                .andExpect(jsonPath("$.createdAt").value("2026-11-01T08:00:00Z"))
                .andExpect(jsonPath("$.examples[0].text").value("VPN drops on reconnect"))
                .andExpect(jsonPath("$.examples[0].kind").value("ISSUE"))
                .andExpect(jsonPath("$.examples[0].occurredAt").value("2026-12-09T08:00:00Z"))
                .andExpect(jsonPath("$.examples[0].issueKey").value("SUP-42"))
                .andExpect(jsonPath("$.examples[1].kind").value("CHATBOT_WEB"))
                .andExpect(jsonPath("$.examples[1].issueKey").isEmpty())
                .andExpect(jsonPath("$.closedAt").value("2026-12-09T09:00:00Z"))
                .andExpect(jsonPath("$.closedBy").value("Bob Tran"))
                .andExpect(jsonPath("$.link.type").value("SOLUTION"))
                .andExpect(jsonPath("$.link.id").value(LINK_ID.toString()))
                .andExpect(jsonPath("$.link.title").value("VPN Fix Runbook"))
                .andExpect(jsonPath("$.reopenedAt").value("2026-12-05T08:00:00Z"))
                .andExpect(jsonPath("$.previousLink.type").value("WIKI_PAGE"))
                .andExpect(jsonPath("$.previousLink.id").value(PREV_LINK_ID.toString()))
                .andExpect(jsonPath("$.previousLink.title").value("Old VPN Guide"));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void answers404Msg04ForUnknownOrNonUuidGapId_Edge14_AC_003_9() throws Exception {
        when(queryService.detail(any(), any())).thenThrow(new KnowledgeGapNotFoundException());

        mvc.perform(get(DETAIL_PATH))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG04"));
        mvc.perform(get(PATH + "/abc"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG04"));

        verify(queryService).detail(any(), eq(GAP_ID.toString()));
        verify(queryService).detail(any(), eq("abc"));
    }

    @ParameterizedTest
    @CsvSource({
        "size, 0",
        "size, -1",
        "size, abc",
        "page, -1",
        "page, ten",
        "status, open",
        "status, INVALID",
        "status, ''",
        "departmentId, x",
        "departmentId, NONE",
        "departmentId, 1-1-1-1-1",
        "departmentId, ''",
        "assignedToMe, maybe",
        "assignedToMe, yes",
        "assignedToMe, 1",
        "assignedToMe, ''"
    })
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rejectsInvalidQueryParametersWith400Msg06BeforeAnyRead_Edge16_AC_003_10(String parameter, String value)
            throws Exception {
        mvc.perform(get(PATH).param(parameter, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verifyNoInteractions(queryService);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsMatchingAssigneesMatchingContract_AC_004_4() throws Exception {
        when(queryService.assignees("alice"))
                .thenReturn(List.of(
                        new AssigneeOption(ASSIGNEE_ID, "Alice Nguyen", "alice@example.test"),
                        new AssigneeOption(LINK_ID, null, "alice.ops@example.test")));

        mvc.perform(get(ASSIGNEES_PATH).param("q", "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(ASSIGNEE_ID.toString()))
                .andExpect(jsonPath("$[0].fullName").value("Alice Nguyen"))
                .andExpect(jsonPath("$[0].email").value("alice@example.test"))
                .andExpect(jsonPath("$[1].id").value(LINK_ID.toString()))
                .andExpect(jsonPath("$[1].fullName").isEmpty())
                .andExpect(jsonPath("$[1].email").value("alice.ops@example.test"));

        verify(queryService).assignees("alice");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void assignsKnowledgeGapAndReturnsDetail_AC_004_1() throws Exception {
        when(commandService.assign(
                        any(),
                        eq(GAP_ID.toString()),
                        eq(new AssignKnowledgeGapRequest(ASSIGNEE_ID, LocalDate.of(2026, 12, 15)))))
                .thenReturn(detail("VPN connection drops", GapStatus.OPEN, true));

        perform(new Call(HttpMethod.PUT, ASSIGNMENT_PATH, VALID_ASSIGN_BODY), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.assignee.id").value(ASSIGNEE_ID.toString()))
                .andExpect(jsonPath("$.assignee.name").value("Alice Nguyen"))
                .andExpect(jsonPath("$.dueDate").value("2026-12-15"));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void closesKnowledgeGapAndReturnsDetailForResolverAssignee_AC_005_1() throws Exception {
        KnowledgeGapDetailResponse closed = new KnowledgeGapDetailResponse(
                GAP_ID,
                "VPN connection drops",
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.CLOSED,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                LocalDate.of(2026, 12, 15),
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                Instant.parse("2026-12-10T04:00:00Z"),
                "Alice Nguyen",
                new KnowledgeGapLinkResponse(GapLinkType.SOLUTION, LINK_ID, "VPN Fix Runbook"),
                null,
                null);
        when(commandService.close(
                        any(), eq(GAP_ID.toString()), eq(new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, LINK_ID))))
                .thenReturn(closed);

        perform(new Call(HttpMethod.POST, CLOSE_PATH, VALID_CLOSE_BODY), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").value("2026-12-10T04:00:00Z"))
                .andExpect(jsonPath("$.closedBy").value("Alice Nguyen"))
                .andExpect(jsonPath("$.link.type").value("SOLUTION"))
                .andExpect(jsonPath("$.link.id").value(LINK_ID.toString()))
                .andExpect(jsonPath("$.link.title").value("VPN Fix Runbook"))
                .andExpect(jsonPath("$.assignee.id").value(ASSIGNEE_ID.toString()))
                .andExpect(jsonPath("$.dueDate").value("2026-12-15"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("titlesToRename")
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void renamesKnowledgeGapWithTrimmedTitleAndReturnsDetail_Edge29_AC_007_1_BUG_446(
            String label, String sentTitle, String expectedTitle) throws Exception {
        when(commandService.rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(expectedTitle))))
                .thenReturn(detail(expectedTitle, GapStatus.OPEN, false));

        perform(new Call(HttpMethod.PUT, TITLE_PATH, "{\"title\":\"" + sentTitle + "\"}"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.title").value(expectedTitle));

        verify(commandService).rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(expectedTitle)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("requestsWithMissingFields")
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rejectsMissingFieldsWith400Msg01AndFieldBeforeCallingTheService_Edge25_Edge29_AC_004_5_AC_005_3_AC_007_2(
            String label, Call call, List<String> fields) throws Exception {
        ResultActions result = perform(call, null)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"));
        for (int i = 0; i < fields.size(); i++) {
            result.andExpect(jsonPath("$.fieldErrors[" + i + "].field").value(fields.get(i)))
                    .andExpect(jsonPath("$.fieldErrors[" + i + "].code").value("MSG01"))
                    .andExpect(jsonPath("$.fieldErrors[" + i + "].params.field_name")
                            .value(fields.get(i)));
        }
        if (fields.size() == 1) {
            result.andExpect(jsonPath("$.params.field_name").value(fields.getFirst()));
        }

        verifyNoInteractions(commandService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("serviceErrors")
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void
            mapsServiceErrorsToContractStatusesAndCodes_Edge23_Edge25_AC_004_5_AC_004_6_AC_004_7_AC_004_8_AC_005_3_AC_005_4_AC_005_5_AC_007_2_AC_007_3(
                    String label,
                    Call call,
                    RuntimeException failure,
                    int expectedStatus,
                    String code,
                    String field,
                    Integer maxLength)
                    throws Exception {
        switch (call.path().substring(call.path().lastIndexOf('/') + 1)) {
            case "assignment" -> doThrow(failure).when(commandService).assign(any(), any(), any());
            case "close" -> doThrow(failure).when(commandService).close(any(), any(), any());
            default -> doThrow(failure).when(commandService).rename(any(), any(), any());
        }

        ResultActions result = perform(call, null)
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(code));
        if (field != null) {
            result.andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        }
        if (maxLength != null) {
            result.andExpect(jsonPath("$.params.max_length").value(maxLength))
                    .andExpect(jsonPath("$.fieldErrors[0].params.max_length").value(maxLength));
        }
    }

    private static Stream<Arguments> writesAResolverMayNotMake() {
        return Stream.of(
                Arguments.of("assign", new Call(HttpMethod.PUT, ASSIGNMENT_PATH, VALID_ASSIGN_BODY)),
                Arguments.of("rename", new Call(HttpMethod.PUT, TITLE_PATH, VALID_RENAME_BODY)));
    }

    private static Stream<Arguments> titlesToRename() {
        String exact120 = "a".repeat(120);
        String scriptTitle = "<script>alert(1)</script>";
        String emoji120 = "🚀".repeat(120);
        return Stream.of(
                Arguments.of("trims surrounding spaces", "  VPN disconnects on wake  ", "VPN disconnects on wake"),
                Arguments.of("exactly 120 characters", "   " + exact120 + "   ", exact120),
                Arguments.of("HTML-like title is kept as text", "  " + scriptTitle + "  ", scriptTitle),
                Arguments.of("120 code points outside the BMP", emoji120, emoji120));
    }

    private static Stream<Arguments> requestsWithMissingFields() {
        Call assign = new Call(HttpMethod.PUT, ASSIGNMENT_PATH, null);
        Call close = new Call(HttpMethod.POST, CLOSE_PATH, null);
        Call rename = new Call(HttpMethod.PUT, TITLE_PATH, null);
        return Stream.of(
                Arguments.of(
                        "assign without assigneeId",
                        new Call(assign.method(), assign.path(), "{\"dueDate\":\"2026-12-15\"}"),
                        List.of("assigneeId")),
                Arguments.of(
                        "assign without dueDate",
                        new Call(assign.method(), assign.path(), "{\"assigneeId\":\"" + ASSIGNEE_ID + "\"}"),
                        List.of("dueDate")),
                Arguments.of(
                        "assign with neither",
                        new Call(assign.method(), assign.path(), "{}"),
                        List.of("assigneeId", "dueDate")),
                Arguments.of(
                        "close without linkType",
                        new Call(close.method(), close.path(), "{\"linkId\":\"" + LINK_ID + "\"}"),
                        List.of("linkType")),
                Arguments.of(
                        "close without linkId",
                        new Call(close.method(), close.path(), "{\"linkType\":\"SOLUTION\"}"),
                        List.of("linkId")),
                Arguments.of(
                        "close with neither",
                        new Call(close.method(), close.path(), "{}"),
                        List.of("linkId", "linkType")),
                Arguments.of("rename with no title", new Call(rename.method(), rename.path(), "{}"), List.of("title")),
                Arguments.of(
                        "rename with null title",
                        new Call(rename.method(), rename.path(), "{\"title\":null}"),
                        List.of("title")),
                Arguments.of(
                        "rename with empty title",
                        new Call(rename.method(), rename.path(), "{\"title\":\"\"}"),
                        List.of("title")),
                Arguments.of(
                        "rename with blank title",
                        new Call(rename.method(), rename.path(), "{\"title\":\"   \"}"),
                        List.of("title")),
                Arguments.of(
                        "rename with 150 spaces",
                        new Call(rename.method(), rename.path(), "{\"title\":\"" + " ".repeat(150) + "\"}"),
                        List.of("title")));
    }

    private static Stream<Arguments> serviceErrors() {
        Call assign = new Call(HttpMethod.PUT, ASSIGNMENT_PATH, VALID_ASSIGN_BODY);
        Call close = new Call(HttpMethod.POST, CLOSE_PATH, VALID_CLOSE_BODY);
        Call rename = new Call(HttpMethod.PUT, TITLE_PATH, VALID_RENAME_BODY);
        return Stream.of(
                Arguments.of(
                        "assign: closed", assign, new KnowledgeGapClosedException(), 409, "MSG_NEW_KG_2", null, null),
                Arguments.of(
                        "assign: due date in the past",
                        assign,
                        new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG_NEW_KG_1", Map.of(), "dueDate"),
                        400,
                        "MSG_NEW_KG_1",
                        "dueDate",
                        null),
                Arguments.of(
                        "assign: ineligible assignee",
                        assign,
                        new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), null),
                        400,
                        "MSG06",
                        null,
                        null),
                Arguments.of("assign: forbidden", assign, new AccessDeniedException("MSG08"), 403, "MSG08", null, null),
                Arguments.of(
                        "assign: not found", assign, new KnowledgeGapNotFoundException(), 404, "MSG04", null, null),
                Arguments.of(
                        "close: already closed",
                        close,
                        new KnowledgeGapClosedException(),
                        409,
                        "MSG_NEW_KG_2",
                        null,
                        null),
                Arguments.of(
                        "close: link cannot be opened",
                        close,
                        new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG_NEW_KG_3", Map.of(), "linkId"),
                        400,
                        "MSG_NEW_KG_3",
                        "linkId",
                        null),
                Arguments.of("close: forbidden", close, new AccessDeniedException("MSG08"), 403, "MSG08", null, null),
                Arguments.of("close: not found", close, new KnowledgeGapNotFoundException(), 404, "MSG04", null, null),
                Arguments.of(
                        "rename: title required",
                        rename,
                        new FieldMessageCodeException(
                                HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "title"), "title"),
                        400,
                        "MSG01",
                        "title",
                        null),
                Arguments.of(
                        "rename: title too long",
                        rename,
                        new FieldMessageCodeException(
                                HttpStatus.BAD_REQUEST,
                                "MSG02",
                                Map.of("field_name", "title", "max_length", 120),
                                "title"),
                        400,
                        "MSG02",
                        "title",
                        120),
                Arguments.of("rename: forbidden", rename, new AccessDeniedException("MSG08"), 403, "MSG08", null, null),
                Arguments.of(
                        "rename: not found", rename, new KnowledgeGapNotFoundException(), 404, "MSG04", null, null));
    }

    private ResultActions perform(Call call, RequestPostProcessor caller) throws Exception {
        MockHttpServletRequestBuilder builder = request(call.method(), call.path());
        if (call.body() != null) {
            builder.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(call.body());
        }
        if (caller != null) {
            builder.with(caller);
        }
        return mvc.perform(builder);
    }

    private static RequestPostProcessor signedInAs(Role... roles) {
        TSolveUser user = new TSolveUser(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "user@example.test",
                "Test User",
                Set.of(roles));
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    private static KnowledgeGapDetailResponse detail(String title, GapStatus status, boolean assigned) {
        return new KnowledgeGapDetailResponse(
                GAP_ID,
                title,
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                status,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                assigned ? new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen") : null,
                assigned ? LocalDate.of(2026, 12, 15) : null,
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null);
    }
}
