package vn.tsolve.analytics;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.analytics.controller.AuditLogController;
import vn.tsolve.analytics.exception.InvalidAuditFilterException;
import vn.tsolve.analytics.service.AuditLogService;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;

@WebMvcTest(AuditLogController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class AuditLogControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockBean
    private AuditLogService service;

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void servesAdminWithDefaultPaging_AC_003_1() throws Exception {
        when(service.findEntries(null, null, null, null, 0, 20, List.of())).thenReturn(Page.empty());
        mvc.perform(get("/api/v1/audit-events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @ParameterizedTest
    @MethodSource("unauthorizedCallers")
    void refusesNonAdminAndAnonymous_AC_003_8(RequestPostProcessor caller, HttpStatus expectedStatus, String code)
            throws Exception {
        mvc.perform(get("/api/v1/audit-events").with(caller))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(jsonPath("$.code").value(code));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MSG39", "MSG06"})
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersFilterProblem_AC_003_6_AC_003_7(String code) throws Exception {
        when(service.findEntries(any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenThrow(new InvalidAuditFilterException(code));
        mvc.perform(get("/api/v1/audit-events"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
    }

    private static Stream<Arguments> unauthorizedCallers() {
        var employee = new TSolveUser(
                UUID.fromString("00000000-0000-0000-0000-000000000001"), "user@example.test", "Test User", Set.of());
        var token = UsernamePasswordAuthenticationToken.authenticated(employee, null, employee.authorities());
        RequestPostProcessor authenticated = authentication(token);
        RequestPostProcessor anonymous = request -> request;
        return Stream.of(
                Arguments.of(authenticated, HttpStatus.FORBIDDEN, "MSG08"),
                Arguments.of(anonymous, HttpStatus.UNAUTHORIZED, "MSG07"));
    }
}
