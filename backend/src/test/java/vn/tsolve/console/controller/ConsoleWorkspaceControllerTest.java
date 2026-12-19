package vn.tsolve.console.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.service.WorkspaceActionService;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.identity.session.OperatorPrincipal;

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
    void servesOnlyAnOperatorSession_AC_011_1() throws Exception {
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
    }

    static List<String> badQueries() {
        return List.of(
                "status=DELETED",
                "health=BUSY",
                "sort=flags,asc",
                "sort=grafanaUrl,desc",
                "sort=nosuch,asc",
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

    private static RequestPostProcessor operator() {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new OperatorPrincipal("operator@tsolve.io.vn"), null, List.of()));
    }
}
