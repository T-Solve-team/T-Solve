package vn.tsolve.knowledgegap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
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

    @Autowired
    private MockMvc mvc;

    @MockBean
    private KnowledgeGapQueryService queryService;

    @MockBean
    private KnowledgeGapCommandService commandService;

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
    void returnsEmptyPageForResolverWithNoAssignedTopics_Edge15_AC_003_8() throws Exception {
        when(queryService.list(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page.totalElements").value(0));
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
    void answers401WithoutSession_AC_003_8() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(get(DEPARTMENTS_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(get(DETAIL_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(get(ASSIGNEES_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(queryService, commandService);
    }

    @Test
    @WithTSolveUser
    void answers403ForEmployee_Edge15_AC_003_8() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(DEPARTMENTS_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(DETAIL_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(ASSIGNEES_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(queryService, commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void answers403ForAdminOnly_Edge15_AC_003_8() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(DEPARTMENTS_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(DETAIL_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(ASSIGNEES_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(queryService, commandService);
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

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void capsSizeAbove100To100WithoutRefusing_Edge16_AC_003_4() throws Exception {
        when(queryService.list(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 100), 0));

        mvc.perform(get(PATH)
                        .param("status", "ALL")
                        .param("assignedToMe", "true")
                        .param("departmentId", "none")
                        .param("page", "2")
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));

        ArgumentCaptor<GapListQuery> captor = ArgumentCaptor.forClass(GapListQuery.class);
        verify(queryService).list(any(), captor.capture());
        assertThat(captor.getValue())
                .isEqualTo(new GapListQuery(GapListQuery.StatusFilter.ALL, true, null, true, 2, 100));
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
        KnowledgeGapDetailResponse detail = new KnowledgeGapDetailResponse(
                GAP_ID,
                "VPN connection drops",
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.OPEN,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                LocalDate.of(2026, 12, 15),
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null);
        when(commandService.assign(
                        any(),
                        eq(GAP_ID.toString()),
                        eq(new AssignKnowledgeGapRequest(ASSIGNEE_ID, LocalDate.of(2026, 12, 15)))))
                .thenReturn(detail);

        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.assignee.id").value(ASSIGNEE_ID.toString()))
                .andExpect(jsonPath("$.assignee.name").value("Alice Nguyen"))
                .andExpect(jsonPath("$.dueDate").value("2026-12-15"));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rejectsMissingAssigneeIdOrDueDateWith400Msg01AndField_AC_004_5() throws Exception {
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dueDate\":\"2026-12-15\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("assigneeId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"));

        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":\"" + ASSIGNEE_ID + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("dueDate"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"));

        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("assigneeId"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("dueDate"));

        verifyNoInteractions(commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void answers403Msg08WhenTicketResolverCallsAssign_AC_004_8() throws Exception {
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        verifyNoInteractions(commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void mapsAssignServiceErrorsToContractStatusesAndCodes_AC_004_5_AC_004_6_AC_004_7_AC_004_8() throws Exception {
        doThrow(new KnowledgeGapClosedException()).when(commandService).assign(any(), any(), any());
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_KG_2"));

        doThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG_NEW_KG_1", Map.of(), "dueDate"))
                .when(commandService)
                .assign(any(), any(), any());
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG_NEW_KG_1"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("dueDate"));

        doThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), null))
                .when(commandService)
                .assign(any(), any(), any());
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));

        doThrow(new AccessDeniedException("MSG08")).when(commandService).assign(any(), any(), any());
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        doThrow(new KnowledgeGapNotFoundException()).when(commandService).assign(any(), any(), any());
        mvc.perform(put(ASSIGNMENT_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_ASSIGN_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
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

        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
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

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rejectsMissingLinkTypeOrLinkIdWith400Msg01AndField_Edge25_AC_005_3() throws Exception {
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkId\":\"" + LINK_ID + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("linkType"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].params.field_name").value("linkType"));

        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"linkType\":\"SOLUTION\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("linkId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].params.field_name").value("linkId"));

        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("linkId"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("linkType"));

        verifyNoInteractions(commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void mapsCloseServiceErrorsToContractStatusesAndCodes_Edge23_Edge25_AC_005_3_AC_005_4_AC_005_5() throws Exception {
        doThrow(new KnowledgeGapClosedException()).when(commandService).close(any(), any(), any());
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG_NEW_KG_2"));

        doThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG_NEW_KG_3", Map.of(), "linkId"))
                .when(commandService)
                .close(any(), any(), any());
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG_NEW_KG_3"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("linkId"));

        doThrow(new AccessDeniedException("MSG08")).when(commandService).close(any(), any(), any());
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        doThrow(new KnowledgeGapNotFoundException()).when(commandService).close(any(), any(), any());
        mvc.perform(post(CLOSE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CLOSE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void renamesKnowledgeGapWithTrimmedTitleAndReturnsDetail_Edge29_AC_007_1() throws Exception {
        KnowledgeGapDetailResponse renamed = new KnowledgeGapDetailResponse(
                GAP_ID,
                "VPN disconnects on wake",
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.OPEN,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                LocalDate.of(2026, 12, 15),
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null);
        when(commandService.rename(
                        any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest("VPN disconnects on wake"))))
                .thenReturn(renamed);

        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  VPN disconnects on wake  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(GAP_ID.toString()))
                .andExpect(jsonPath("$.title").value("VPN disconnects on wake"));

        String exact120 = "a".repeat(120);
        KnowledgeGapDetailResponse renamed120 = new KnowledgeGapDetailResponse(
                GAP_ID,
                exact120,
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.OPEN,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                null,
                null,
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null);
        when(commandService.rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(exact120))))
                .thenReturn(renamed120);

        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   " + exact120 + "   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(exact120));

        String scriptTitle = "<script>alert(1)</script>";
        KnowledgeGapDetailResponse renamedScript = new KnowledgeGapDetailResponse(
                GAP_ID,
                scriptTitle,
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.OPEN,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                null,
                null,
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null);
        when(commandService.rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(scriptTitle))))
                .thenReturn(renamedScript);

        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  " + scriptTitle + "  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(scriptTitle));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rejectsEmptyOrBlankTitleWith400Msg01_Edge29_AC_007_2() throws Exception {
        for (String body : List.of(
                "{}",
                "{\"title\":null}",
                "{\"title\":\"\"}",
                "{\"title\":\"   \"}",
                "{\"title\":\"" + " ".repeat(150) + "\"}")) {
            mvc.perform(put(TITLE_PATH)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("MSG01"))
                    .andExpect(jsonPath("$.params.field_name").value("title"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"))
                    .andExpect(jsonPath("$.fieldErrors[0].params.field_name").value("title"));
        }

        verifyNoInteractions(commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rejectsTitleLongerThan120CharactersAfterTrimWith400Msg02AndMaxLength120_Edge29_AC_007_2() throws Exception {
        String over120 = "a".repeat(121);
        doThrow(new FieldMessageCodeException(
                        HttpStatus.BAD_REQUEST, "MSG02", Map.of("field_name", "title", "max_length", 120), "title"))
                .when(commandService)
                .rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(over120)));

        for (String body : List.of("{\"title\":\"" + over120 + "\"}", "{\"title\":\"   " + over120 + "   \"}")) {
            mvc.perform(put(TITLE_PATH)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("MSG02"))
                    .andExpect(jsonPath("$.params.field_name").value("title"))
                    .andExpect(jsonPath("$.params.max_length").value(120))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG02"))
                    .andExpect(jsonPath("$.fieldErrors[0].params.field_name").value("title"))
                    .andExpect(jsonPath("$.fieldErrors[0].params.max_length").value(120));
        }

        verify(commandService, times(2))
                .rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(over120)));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void forwards120CharacterTitleOutsideTheBmpToCommandService_AC_007_1_BUG_446() throws Exception {
        String emoji120 = "\uD83D\uDE80".repeat(120);
        KnowledgeGapDetailResponse renamed = new KnowledgeGapDetailResponse(
                GAP_ID,
                emoji120,
                new GapDepartmentResponse(DEPARTMENT_ID, "IT"),
                GapStatus.OPEN,
                false,
                5,
                3,
                Instant.parse("2026-12-09T08:00:00Z"),
                null,
                null,
                false,
                Instant.parse("2026-11-01T08:00:00Z"),
                List.of(),
                null,
                null,
                null,
                null,
                null);
        when(commandService.rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(emoji120))))
                .thenReturn(renamed);

        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + emoji120 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value(emoji120));

        verify(commandService).rename(any(), eq(GAP_ID.toString()), eq(new RenameKnowledgeGapRequest(emoji120)));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void answers403Msg08WhenTicketResolverCallsRename_AC_007_3() throws Exception {
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        verifyNoInteractions(commandService);
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void mapsRenameServiceErrorsToContractStatusesAndCodes_AC_007_2_AC_007_3() throws Exception {
        doThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "title"), "title"))
                .when(commandService)
                .rename(any(), any(), any());
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));

        doThrow(new FieldMessageCodeException(
                        HttpStatus.BAD_REQUEST, "MSG02", Map.of("field_name", "title", "max_length", 120), "title"))
                .when(commandService)
                .rename(any(), any(), any());
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG02"))
                .andExpect(jsonPath("$.params.max_length").value(120))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max_length").value(120));

        doThrow(new AccessDeniedException("MSG08")).when(commandService).rename(any(), any(), any());
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        doThrow(new KnowledgeGapNotFoundException()).when(commandService).rename(any(), any(), any());
        mvc.perform(put(TITLE_PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_RENAME_BODY))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG04"));
    }
}
