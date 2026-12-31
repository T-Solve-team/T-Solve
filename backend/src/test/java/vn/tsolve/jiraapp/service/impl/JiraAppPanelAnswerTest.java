package vn.tsolve.jiraapp.service.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.JiraAppSecurityConfig;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.controller.JiraAppPanelController;
import vn.tsolve.jiraapp.service.JiraAskerLookup;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.jiraapp.service.SolutionFormAi;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.ticket.service.IssueSecurityLevels;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.exception.IssueAnswerException;
import vn.tsolve.tracker.service.IssueAnswerService;
import vn.tsolve.tracker.service.IssueOutcomes;

@WebMvcTest(JiraAppPanelController.class)
@Import({JiraAppSecurityConfig.class, SecurityConfig.class, JiraAppSolutionServiceImpl.class, JiraIssueAccessImpl.class
})
class JiraAppPanelAnswerTest {
    private static final String ISSUE = "/api/v1/jira-app/issues/ITSUP-12";
    private static final String ANSWER = ISSUE + "/suggestion-answer";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JwtDecoder fitJwtDecoder;

    @MockBean
    private JiraWorkspaceLookup workspaces;

    @MockBean
    private TenantScope tenants;

    @MockBean
    private JiraAskerLookup users;

    @MockBean
    private ProjectService projects;

    @MockBean
    private ScopeAccessService scopes;

    @MockBean
    private SolutionFormTicketService tickets;

    @MockBean
    private SolutionDraftService drafts;

    @MockBean
    private SolutionFormAi ai;

    @MockBean
    private RedisAskJobStore jobs;

    @MockBean
    private IssueAssistPanelReader assist;

    @MockBean
    private IssueAnswerService answers;

    @MockBean
    private IssueSecurityLevels securityLevels;

    @MockBean
    private IssueOutcomes outcomes;

    @Test
    void AC_010_3_requiresFitAndJiraUser() throws Exception {
        mvc.perform(post(ANSWER).contentType(MediaType.APPLICATION_JSON).content("{\"answer\":\"SOLVED\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(ANSWER)
                        .with(authentication(fit(null)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"SOLVED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(answers);
    }

    @Test
    void AC_010_3_AC_010_4_returnsReporterAndConflictProblemCodes() throws Exception {
        unlinked();
        doThrow(IssueAnswerException.notReporter(), IssueAnswerException.conflict())
                .when(answers)
                .answerFromPanel("ITSUP-12", "reporter", AnswerKind.SOLVED);
        var request = post(ANSWER)
                .with(authentication(fit("reporter")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answer\":\"SOLVED\"}");
        mvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void AC_010_5_unlinkedReporterGetsQuestionWithoutMemberData() throws Exception {
        unlinked();
        when(answers.canAnswerFromPanel("ITSUP-12", "reporter")).thenReturn(true);
        mvc.perform(get(ISSUE + "/panel").with(authentication(fit("reporter"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linked").value(false))
                .andExpect(jsonPath("$.suggestionQuestion.code").value("MSG81"))
                .andExpect(jsonPath("$.suggestionQuestion.answers[0]").value("SOLVED"))
                .andExpect(jsonPath("$.suggestionQuestion.answers[1]").value("NOT_SOLVED"));
        verifyNoInteractions(tickets, drafts, assist);
    }

    @ParameterizedTest
    @CsvSource({"SOLVED,MSG82", "NOT_SOLVED,MSG83"})
    void AC_010_6_AC_010_7_unlinkedReporterReceivesConfirmation(String answer, String code) throws Exception {
        unlinked();
        mvc.perform(post(ANSWER)
                        .with(authentication(fit("reporter")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"" + answer + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(code));
        verify(answers).answerFromPanel("ITSUP-12", "reporter", AnswerKind.valueOf(answer));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"answer\":\"YES\"}", "{\"answer\":0}"})
    void AC_010_6_AC_010_7_onlyAcceptsTheTwoNamedAnswers(String body) throws Exception {
        mvc.perform(post(ANSWER)
                        .with(authentication(fit("reporter")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(answers);
    }

    private void unlinked() {
        UUID id = UUID.randomUUID();
        when(workspaces.workspaceOf("cloud")).thenReturn(Optional.of(id));
        when(tenants.runIn(eq(id), any()))
                .thenAnswer(call -> call.<Supplier<?>>getArgument(1).get());
    }

    private static JiraAppAuthentication fit(String accountId) {
        return new JiraAppAuthentication(
                new JiraAppPrincipal("cloud", accountId, null),
                List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));
    }
}
