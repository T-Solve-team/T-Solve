package vn.tsolve.identity.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.exception.JiraDirectoryUnavailableException;
import vn.tsolve.identity.service.JiraMappingService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = JiraMappingController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class JiraMappingControllerTest {
    private static final String PATH = "/api/v1/identity/jira-mapping";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JiraMappingService service;

    @ParameterizedTest(name = "[{index}] {0} {1} anonymous={2}")
    @CsvSource({
        "GET, '', true, 401, MSG07",
        "GET, /options, true, 401, MSG07",
        "PUT, '', true, 401, MSG07",
        "GET, '', false, 403, MSG08",
        "GET, /options, false, 403, MSG08",
        "PUT, '', false, 403, MSG08"
    })
    @WithTSolveUser
    void rejectsAnonymousAndNonAdminReadsOptionsAndWrites_AC_012_6(
            String method, String suffix, boolean isAnonymous, int expectedStatus, String expectedCode)
            throws Exception {
        MockHttpServletRequestBuilder request = "PUT".equals(method)
                ? put(PATH + suffix).contentType(MediaType.APPLICATION_JSON).content("{}")
                : get(PATH + suffix);
        if (isAnonymous) {
            request.with(anonymous());
        } else if ("PUT".equals(method)) {
            request.with(csrf());
        }

        mvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersUnavailableOptionsAsProblemDetail_AC_012_3() throws Exception {
        when(service.getOptions()).thenThrow(new JiraDirectoryUnavailableException());

        mvc.perform(get(PATH + "/options"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void requiresCsrfForAdminWrites_AC_012_4() throws Exception {
        mvc.perform(put(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsStoredMappingForAdmin_AC_012_1() throws Exception {
        var mapping = new JiraMappingResponse(
                List.of(new ProjectRoleMapping("10001", "Managers", ProjectRole.PROJECT_MANAGER)),
                List.of(),
                List.of());
        when(service.getMapping()).thenReturn(mapping);

        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectRoles[0].jiraRoleId").value("10001"));
        verify(service).getMapping();
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsMappingOptionsForAdmin_AC_012_2() throws Exception {
        UUID departmentId = UUID.randomUUID();
        var options = new JiraMappingOptionsResponse(
                List.of(new JiraMappingOptionsResponse.Option("10001", "Managers")),
                List.of(new JiraMappingOptionsResponse.Option("g-1", "Support")),
                List.of(new JiraMappingOptionsResponse.Option("c-1", "Ops")),
                List.of(new DepartmentRefResponse(departmentId, "Support")));
        when(service.getOptions()).thenReturn(options);

        mvc.perform(get(PATH + "/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectRoles[0].id").value("10001"))
                .andExpect(jsonPath("$.departments[0].departmentId").value(departmentId.toString()));
        verify(service).getOptions();
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void updatesMappingForAdminWithCsrf_AC_012_4() throws Exception {
        var response = new JiraMappingResponse(List.of(), List.of(), List.of());
        when(service.replaceMapping(any())).thenReturn(response);

        mvc.perform(put(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectRoles\":[],\"groups\":[],\"categories\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectRoles").isEmpty());
        verify(service).replaceMapping(any());
    }
}
