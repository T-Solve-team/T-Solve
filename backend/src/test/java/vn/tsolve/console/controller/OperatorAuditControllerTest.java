package vn.tsolve.console.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.identity.session.OperatorPrincipal;

@WebMvcTest(controllers = OperatorAuditController.class, properties = "tsolve.registry.url=jdbc:postgresql://unused/db")
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class OperatorAuditControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RequestMappingHandlerMapping mappings;

    @MockBean
    private OperatorAuditService service;

    @Test
    void listsTheAuditToAnOperatorWithPagesOf50_AC_010_4() throws Exception {
        when(service.list(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), eq(0), eq(50)))
                .thenReturn(Page.empty());

        mvc.perform(get("/api/v1/console/audit").with(operator()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void refusesAnonymous_AC_011_1() throws Exception {
        mvc.perform(get("/api/v1/console/audit")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void refusesAWorkspaceSession_AC_011_1() throws Exception {
        mvc.perform(get("/api/v1/console/audit"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @Test
    void answers400OnTheField_AC_010_7() throws Exception {
        when(service.list(any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), "size"));

        mvc.perform(get("/api/v1/console/audit").param("size", "51").with(operator()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void offersNoActionThatDeletesOrEditsAWorkspace_AC_011_4() {
        var methods = mappings.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPatternValues().stream().anyMatch(path -> path.startsWith("/api/v1/console")))
                .flatMap(info -> info.getMethodsCondition().getMethods().stream())
                .toList();

        assertThat(methods).isNotEmpty().doesNotContain(RequestMethod.DELETE, RequestMethod.PUT, RequestMethod.PATCH);
    }

    private static RequestPostProcessor operator() {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new OperatorPrincipal("operator@tsolve.io.vn"), null, List.of()));
    }
}
