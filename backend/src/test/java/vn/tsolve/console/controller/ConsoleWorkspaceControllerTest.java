package vn.tsolve.console.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.console.dto.InvitationResent;
import vn.tsolve.console.dto.WorkspaceActionRequest;
import vn.tsolve.console.dto.WorkspaceActionResult;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.service.WorkspaceActionService;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.identity.session.OperatorPrincipal;
import vn.tsolve.platform.dto.WorkspaceStatus;

@WebMvcTest(
        controllers = ConsoleWorkspaceController.class,
        properties = "tsolve.registry.url=jdbc:postgresql://unused/db")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ConsoleWorkspaceControllerTest {

    private static final String PATH = "/api/v1/console/workspaces";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private WorkspaceLoadService service;

    @MockBean
    private WorkspaceActionService actionService;

    @Test
    @WithTSolveUser
    void servesOnlyAnOperatorSessionAndAcceptsSorting_AC_011_1_AC_007_5() throws Exception {
        mvc.perform(get(PATH).with(anonymous())).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);

        when(service.list(List.of("ACTIVE"), List.of("FAILING", "NONE"), "acme", null))
                .thenReturn(new WorkspaceLoadList(true, Instant.parse("2026-12-17T03:30:00Z"), 30, List.of()));

        mvc.perform(get(PATH + "?status=ACTIVE&health=FAILING&health=NONE&q=acme")
                        .with(operator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loadAvailable").value(true))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-17T03:30:00Z"))
                .andExpect(jsonPath("$.refreshSeconds").value(30))
                .andExpect(jsonPath("$.rows").isArray());
        verify(service).list(List.of("ACTIVE"), List.of("FAILING", "NONE"), "acme", null);

        for (String sort : List.of("companyName", "companyName,desc")) {
            when(service.list(List.of(), List.of(), null, sort))
                    .thenReturn(new WorkspaceLoadList(true, Instant.parse("2026-12-17T03:30:00Z"), 30, List.of()));

            mvc.perform(get(PATH).param("sort", sort).with(operator())).andExpect(status().isOk());
            verify(service).list(List.of(), List.of(), null, sort);
        }
    }

    @Test
    void acceptsTheNewHealthValues_AC_007_6() throws Exception {
        List<String> health = List.of("UNKNOWN", "JIRA_NOT_CONNECTED");
        when(service.list(List.of(), health, null, null))
                .thenReturn(new WorkspaceLoadList(true, Instant.parse("2026-12-17T03:30:00Z"), 30, List.of()));

        mvc.perform(get(PATH + "?health=UNKNOWN&health=JIRA_NOT_CONNECTED").with(operator()))
                .andExpect(status().isOk());
        verify(service).list(List.of(), health, null, null);
    }

    static List<String> badQueries() {
        return List.of(
                "status=DELETED",
                "health=BUSY",
                "sort=flags,asc",
                "sort=grafanaUrl,desc",
                "sort=nosuch,asc",
                "sort=companyName,up",
                "sort=companyName,asc,extra",
                "q=" + "a".repeat(101));
    }

    @ParameterizedTest
    @MethodSource("badQueries")
    void rejectsAnUnknownStatusHealthOrSortColumn_AC_007_6(String query) throws Exception {
        mvc.perform(get(PATH + "?" + query).with(operator()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"suspend, SUSPENDED", "reactivate, ACTIVE"})
    void changesWorkspaceStatus_AC_008_1_AC_008_2(String action, WorkspaceStatus target) throws Exception {
        UUID id = UUID.randomUUID();
        var request = new WorkspaceActionRequest("LOAD", "High load", true, 1);
        when(actionService.changeStatus(id, target, request, "operator@tsolve.io.vn"))
                .thenReturn(new WorkspaceActionResult(target, 2, true));

        mvc.perform(post(PATH + "/{id}/" + action, id)
                        .with(operator())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reasonCode\":\"LOAD\",\"note\":\"High load\",\"shareReason\":true,\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(target.name()))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.emailQueued").value(true));
        verify(actionService).changeStatus(id, target, request, "operator@tsolve.io.vn");
    }

    @Test
    void resendsFirstAdminInvitation_AC_009_2() throws Exception {
        UUID id = UUID.randomUUID();
        when(actionService.resendFirstAdminInvitation(id, "operator@tsolve.io.vn"))
                .thenReturn(new InvitationResent("admin@acme.test"));

        mvc.perform(post(PATH + "/{id}/invitation", id).with(operator()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@acme.test"));
        verify(actionService).resendFirstAdminInvitation(id, "operator@tsolve.io.vn");
    }

    private static RequestPostProcessor operator() {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new OperatorPrincipal("operator@tsolve.io.vn"), null, List.of()));
    }
}
