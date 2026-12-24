package vn.tsolve.triage.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.triage.dto.HistoryQuery;
import vn.tsolve.triage.dto.SuggestionProject;
import vn.tsolve.triage.dto.SuggestionResultDetail;
import vn.tsolve.triage.dto.SuggestionResultSummary;
import vn.tsolve.triage.exception.InvalidHistoryFilterException;
import vn.tsolve.triage.exception.ProjectNotManagedException;
import vn.tsolve.triage.service.SuggestionResultService;

@WebMvcTest(SuggestionResultController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"tsolve.cors.allowed-origins=http://localhost:5173", "server.port=0"})
class SuggestionResultControllerTest {

    private static final String LIST = "/api/v1/suggestion-results";
    private static final String PROJECTS = LIST + "/projects";
    private static final String PM = "pm@example.test";
    private static final String ACCOUNT_ID = "00000000-0000-0000-0000-000000000001";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private SuggestionResultService results;

    @Test
    @WithTSolveUser(
            id = ACCOUNT_ID,
            roles = {Role.TICKET_RESOLVER, Role.PROJECT_MANAGER})
    void returnsThePagedHistoryForAProjectManagerWithCombinedRoles_AC_003_1() throws Exception {
        SuggestionResultSummary row = new SuggestionResultSummary(
                "ITSUP-1",
                null,
                new SuggestionProject("p-1", "ITSUP"),
                Instant.parse("2026-11-01T10:00:00Z"),
                2,
                1,
                "Check the VPN.",
                null);
        HistoryQuery query = new HistoryQuery(null, "NONE", "2026-11-01", "2026-11-02", null, null, null);
        when(results.history(ACCOUNT_ID, query)).thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        mvc.perform(get(LIST)
                        .param("answer", "NONE")
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].issueKey").value("ITSUP-1"))
                .andExpect(jsonPath("$.content[0].project.key").value("ITSUP"))
                .andExpect(jsonPath("$.content[0].jiraIssueUrl").isEmpty())
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.PROJECT_MANAGER)
    void AC_003_7_routesProjectsToTheOptionsListInsteadOfIssueDetail() throws Exception {
        String projectId = "00000000-0000-4000-8000-000000000101";
        when(results.projects(ACCOUNT_ID)).thenReturn(List.of(new SuggestionProject(projectId, "ITSUP")));

        mvc.perform(get(PROJECTS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].projectId").value(projectId))
                .andExpect(jsonPath("$[0].key").value("ITSUP"));
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, PROJECTS})
    void requiresASessionForHistoryAndProjectOptions_AC_003_3_AC_003_7(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(results);
    }

    @ParameterizedTest
    @ValueSource(strings = {LIST, PROJECTS})
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.TICKET_RESOLVER)
    void requiresProjectManagerForHistoryAndProjectOptions_AC_003_3_AC_003_7(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(results);
    }

    @Test
    @WithMockUser(username = PM, roles = "PROJECT_MANAGER")
    void answersAnUnmanagedProjectWithMsg08_AC_003_3() throws Exception {
        when(results.history(eq(PM), any(HistoryQuery.class))).thenThrow(new ProjectNotManagedException());

        mvc.perform(get(LIST).param("projectId", "other"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    @WithMockUser(username = PM, roles = "PROJECT_MANAGER")
    void answersABadFilterWithItsCode_AC_003_4() throws Exception {
        when(results.history(eq(PM), any(HistoryQuery.class))).thenThrow(new InvalidHistoryFilterException("MSG39"));
        mvc.perform(get(LIST).param("from", "2026-02-30").param("to", "2026-03-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG39"));

        mvc.perform(get(LIST).param("page", "first"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.PROJECT_MANAGER)
    void returnsTheDetailForAProjectManager_AC_004_1() throws Exception {
        SuggestionResultDetail detail = new SuggestionResultDetail(
                "ITSUP-1",
                "https://acme.atlassian.net/browse/ITSUP-1",
                new SuggestionProject("p-1", "ITSUP"),
                Instant.parse("2026-11-01T10:00:00Z"),
                2,
                0,
                "Check the VPN.",
                "YES",
                "Check the VPN.",
                List.of());
        when(results.detail(ACCOUNT_ID, true, "ITSUP-1")).thenReturn(detail);

        mvc.perform(get(LIST + "/ITSUP-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issueKey").value("ITSUP-1"))
                .andExpect(jsonPath("$.suggestedSolution").value("Check the VPN."));
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.TICKET_RESOLVER)
    void masksTheDetailForANonProjectManagerWithMsg04_AC_004_2() throws Exception {
        when(results.detail(ACCOUNT_ID, false, "ITSUP-1")).thenThrow(new NotFoundException("MSG04", Map.of()));

        mvc.perform(get(LIST + "/ITSUP-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }
}
