package vn.tsolve.triage.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistQuery;
import vn.tsolve.triage.dto.IssueAssistSummary;
import vn.tsolve.triage.dto.SuggestionProject;
import vn.tsolve.triage.dto.WrongMarkRequest;
import vn.tsolve.triage.service.IssueAssistService;
import vn.tsolve.triage.service.WrongMarkService;

@WebMvcTest(IssueAssistController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"tsolve.cors.allowed-origins=http://localhost:5173", "server.port=0"})
class IssueAssistControllerTest {

    private static final String MARK = "/api/v1/issue-assist/ITSUP-1/wrong-mark";
    private static final String LIST = "/api/v1/issue-assist";
    private static final String ACCOUNT_ID = "00000000-0000-0000-0000-000000000001";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private WrongMarkService wrongMarks;

    @MockBean
    private IssueAssistService issueAssist;

    @Test
    @WithTSolveUser(id = ACCOUNT_ID)
    void exposesTheResultListToAnEmployee_AC_009_1() throws Exception {
        when(issueAssist.list(any(), eq(new IssueAssistQuery(null, null, null, null, null, null, null))))
                .thenReturn(Page.empty(PageRequest.of(0, 20)));
        mvc.perform(get(LIST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(20));
    }

    @Test
    void requiresASessionForTheResultList_AC_009_6() throws Exception {
        mvc.perform(get(LIST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(issueAssist);
    }

    @Test
    @WithTSolveUser
    void returnsSummaryFieldsAtTheTopLevelOfDetail_AC_009_4() throws Exception {
        var summary = new IssueAssistSummary(
                "ITSUP-1",
                null,
                new SuggestionProject(ACCOUNT_ID, "ITSUP"),
                Instant.EPOCH,
                null,
                null,
                null,
                null,
                null,
                null);
        when(issueAssist.detail(any(), eq("ITSUP-1")))
                .thenReturn(new IssueAssistDetail(
                        summary,
                        "Restart the VPN.",
                        List.of(),
                        1,
                        null,
                        List.of(),
                        List.of(),
                        new IssueAssistDetail.Permissions(false, false)));

        mvc.perform(get(LIST + "/ITSUP-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issueKey").value("ITSUP-1"))
                .andExpect(jsonPath("$.project.key").value("ITSUP"))
                .andExpect(jsonPath("$.suggestedSolution").value("Restart the VPN."))
                .andExpect(jsonPath("$.restrictedSourceCount").value(1))
                .andExpect(jsonPath("$.actions.canDecideDuplicate").value(false));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void acceptsTheDuplicateDecisionWith204_AC_009_7() throws Exception {
        mvc.perform(post(LIST + "/ITSUP-1/duplicate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"CONFIRM\"}"))
                .andExpect(status().isNoContent());
        verify(issueAssist).decideDuplicate(any(), eq("ITSUP-1"), eq(new IssueAssistDecision("CONFIRM")));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void answersJiraRefusalWith502Msg06_E21() throws Exception {
        doThrow(new FieldMessageCodeException(HttpStatus.BAD_GATEWAY, "MSG06", Map.of(), null))
                .when(issueAssist)
                .decideDuplicate(any(), eq("ITSUP-1"), any());
        mvc.perform(post(LIST + "/ITSUP-1/duplicate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"CONFIRM\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.TICKET_RESOLVER)
    void storesTheMarkWith201_AC_008_1() throws Exception {
        mvc.perform(post(MARK)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"OTHER\",\"text\":\"Already tried.\"}"))
                .andExpect(status().isCreated());
        verify(wrongMarks).mark(ACCOUNT_ID, "ITSUP-1", new WrongMarkRequest("OTHER", "Already tried."));
    }

    @Test
    void refusesACallerWithoutASession() throws Exception {
        mvc.perform(post(MARK)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"OTHER\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(wrongMarks);
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.PROJECT_MANAGER)
    void answersANonResolverWith403Msg08_AC_008_6_E13() throws Exception {
        doThrow(new FieldMessageCodeException(HttpStatus.FORBIDDEN, "MSG08", Map.of(), null))
                .when(wrongMarks)
                .mark(eq(ACCOUNT_ID), eq("ITSUP-1"), any());
        mvc.perform(post(MARK)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"INCORRECT\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.TICKET_RESOLVER)
    void answersASecondMarkWith409Msg06_AC_008_4() throws Exception {
        doThrow(new BusinessRuleException("MSG06", Map.of()))
                .when(wrongMarks)
                .mark(eq(ACCOUNT_ID), eq("ITSUP-1"), any());
        mvc.perform(post(MARK)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"INCORRECT\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    @WithTSolveUser(id = ACCOUNT_ID, roles = Role.TICKET_RESOLVER)
    void answersABadReasonWith400Msg01_AC_008_5() throws Exception {
        doThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG01", Map.of(), "reason"))
                .when(wrongMarks)
                .mark(eq(ACCOUNT_ID), eq("ITSUP-1"), any());
        mvc.perform(post(MARK)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"WRONG\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
    }
}
