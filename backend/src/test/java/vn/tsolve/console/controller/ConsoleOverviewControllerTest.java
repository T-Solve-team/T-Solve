package vn.tsolve.console.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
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
import vn.tsolve.console.dto.ConsoleOverview;
import vn.tsolve.console.service.ConsoleOverviewService;
import vn.tsolve.identity.session.OperatorPrincipal;

@WebMvcTest(
        controllers = ConsoleOverviewController.class,
        properties = "tsolve.registry.url=jdbc:postgresql://unused/db")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ConsoleOverviewControllerTest {

    private static final String PATH = "/api/v1/console/overview";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ConsoleOverviewService service;

    @Test
    @WithTSolveUser
    void servesOnlyAnOperatorSession_AC_011_1() throws Exception {
        mvc.perform(get(PATH).with(anonymous())).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);

        when(service.overview())
                .thenReturn(new ConsoleOverview(3, 1, 2L, 4, 2, "https://g.test/d/tsolve-platform", null, 3));

        mvc.perform(get(PATH).with(operator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(3))
                .andExpect(jsonPath("$.suspended").value(1))
                .andExpect(jsonPath("$.failing").value(2))
                .andExpect(jsonPath("$.pendingSignups").value(4))
                .andExpect(jsonPath("$.signupsNeedAction").value(2))
                .andExpect(jsonPath("$.platformStatusUrl").value("https://g.test/d/tsolve-platform"))
                .andExpect(jsonPath("$.alertsUrl").hasJsonPath())
                .andExpect(jsonPath("$.alertsUrl").value(nullValue()));
    }

    @Test
    void writesFailingAsNullNotOmitted_AC_006_2() throws Exception {
        when(service.overview()).thenReturn(new ConsoleOverview(3, 1, null, 4, 0, null, null, 3));

        mvc.perform(get(PATH).with(operator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failing").hasJsonPath())
                .andExpect(jsonPath("$.failing").value(nullValue()))
                .andExpect(jsonPath("$.active").value(3))
                .andExpect(jsonPath("$.suspended").value(1))
                .andExpect(jsonPath("$.pendingSignups").value(4))
                .andExpect(jsonPath("$.platformStatusUrl").hasJsonPath())
                .andExpect(jsonPath("$.platformStatusUrl").value(nullValue()));
    }

    private static RequestPostProcessor operator() {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new OperatorPrincipal("operator@tsolve.io.vn"), null, List.of()));
    }
}
