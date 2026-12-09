package vn.tsolve.knowledgegap.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapListQuery;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.knowledgegap.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class KnowledgeGapControllerTest {

    private static final String PATH = "/api/v1/knowledge-gaps";
    private static final String DEPARTMENTS_PATH = PATH + "/departments";
    private static final UUID GAP_ID = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private static final UUID DEPARTMENT_ID = UUID.fromString("80000000-0000-0000-0000-000000000002");
    private static final UUID ASSIGNEE_ID = UUID.fromString("80000000-0000-0000-0000-000000000003");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private KnowledgeGapQueryService queryService;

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
        verifyNoInteractions(queryService);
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
        verifyNoInteractions(queryService);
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
        verifyNoInteractions(queryService);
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
}
