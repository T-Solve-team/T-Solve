package vn.tsolve.tracker.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.exception.IssueAssistActionException.Failure;
import vn.tsolve.tracker.service.IssueAssistActions;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = IssueAssistResolverController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class IssueAssistResolverControllerTest {

    private static final String PM_ID_STR = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff";
    private static final UUID PM_ID = UUID.fromString(PM_ID_STR);
    private static final UUID RESOLVER_ID = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final String ISSUE_KEY = "ITSUP-12";
    private static final String VALID_BODY = "{\"resolverId\":\"" + RESOLVER_ID + "\"}";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private IssueAssistActions actions;

    @Test
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void reassignsResolverAndReturnsNoContent_AC_021_3() throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY)).andExpect(status().isNoContent());

        verify(actions).reassign(ISSUE_KEY, PM_ID, RESOLVER_ID);
    }

    @Test
    @WithTSolveUser(
            id = PM_ID_STR,
            roles = {Role.TICKET_RESOLVER, Role.PROJECT_MANAGER})
    void allowsCombinedRolesIncludingProjectManager_AC_021_3() throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY)).andExpect(status().isNoContent());

        verify(actions).reassign(ISSUE_KEY, PM_ID, RESOLVER_ID);
    }

    @Test
    @WithTSolveUser(id = PM_ID_STR, roles = Role.TICKET_RESOLVER)
    void refusesTicketResolverWithMsg08BeforeService_E74_AC_021_4() throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        verifyNoInteractions(actions);
    }

    @Test
    @WithTSolveUser(id = PM_ID_STR, roles = Role.ADMIN)
    void refusesAdminWithoutProjectManagerRoleWithMsg08BeforeService_E74_AC_021_4() throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));

        verifyNoInteractions(actions);
    }

    @Test
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void mapsRefusedActionToForbiddenMsg08_E74_AC_021_4() throws Exception {
        doThrow(new IssueAssistActionException(Failure.REFUSED, ISSUE_KEY))
                .when(actions)
                .reassign(ISSUE_KEY, PM_ID, RESOLVER_ID);

        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void mapsJiraUnavailableToServiceUnavailableMsg06_AC_021_5() throws Exception {
        doThrow(new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, ISSUE_KEY))
                .when(actions)
                .reassign(ISSUE_KEY, PM_ID, RESOLVER_ID);

        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void mapsUnknownIssueKeyToNotFoundMsg04_E75_AC_021_3() throws Exception {
        doThrow(new IssueAssistActionException(Failure.NOT_FOUND, "ITSUP-404"))
                .when(actions)
                .reassign("ITSUP-404", PM_ID, RESOLVER_ID);

        mvc.perform(reassign("ITSUP-404").content(VALID_BODY))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"itsup-12", "BAD", "A-1", "123-45", "ITSUP-abc", "ITSUP-"})
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void rejectsMalformedIssueKeyWithBadRequestMsg06_E75_AC_021_3(String badKey) throws Exception {
        mvc.perform(reassign(badKey).content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG06"));

        verifyNoInteractions(actions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"resolverId\":null}"})
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void rejectsMissingOrNullResolverIdWithBadRequestMsg01_E75_AC_021_3(String body) throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("resolverId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"));

        verifyNoInteractions(actions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"resolverId\":\"not-a-uuid\"}", "not json"})
    @WithTSolveUser(id = PM_ID_STR, roles = Role.PROJECT_MANAGER)
    void rejectsMalformedUuidOrInvalidJsonWithBadRequestMsg06_E75_AC_021_3(String body) throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG06"));

        verifyNoInteractions(actions);
    }

    @Test
    void rejectsCallerWithoutSessionWithUnauthorized_AC_021_4() throws Exception {
        mvc.perform(reassign(ISSUE_KEY).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG07"));

        verifyNoInteractions(actions);
    }

    private static MockHttpServletRequestBuilder reassign(String issueKey) {
        return put("/api/v1/issue-assist/{issueKey}/resolver", issueKey)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }
}
