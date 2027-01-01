package vn.tsolve.workspace.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.workspace.dto.WorkingHoursDto;
import vn.tsolve.workspace.dto.WorkspaceInfoResponse;
import vn.tsolve.workspace.service.WorkspaceService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = WorkspaceController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class WorkspaceControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockBean
    private WorkspaceService service;

    private static MockHttpServletRequestBuilder setupRequest(String body) {
        return post("/api/v1/workspace/setup")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder updateRequest(String body) {
        return put("/api/v1/workspace")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-007.1 Admin can PUT Workspace information")
    void updatesWorkspace() throws Exception {
        when(service.update(any()))
                .thenReturn(new WorkspaceInfoResponse(
                        "Renamed",
                        "https://fake.atlassian.net",
                        false,
                        null,
                        null,
                        false,
                        null,
                        WorkingHoursDto.of(WorkingHoursSettings.DEFAULT)));
        mvc.perform(updateRequest("{\"companyName\":\"Renamed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Renamed"))
                .andExpect(jsonPath("$.jiraSiteUrl").value("https://fake.atlassian.net"))
                .andExpect(jsonPath("$.serviceAccountEmail").doesNotExist())
                .andExpect(jsonPath("$.serviceAccountToken").doesNotExist());
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-005.1 setup returns 201 with Workspace information")
    void createsWorkspace() throws Exception {
        when(service.setup(any()))
                .thenReturn(new WorkspaceInfoResponse(
                        "Fake company",
                        "https://fake.atlassian.net",
                        false,
                        null,
                        null,
                        false,
                        null,
                        WorkingHoursDto.of(WorkingHoursSettings.DEFAULT)));
        mvc.perform(setupRequest("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.companyName").value("Fake company"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-006.2 AC-006.6 AC-016.1 GET returns the company, the site, the Jira App status and the hours only")
    void readsWorkspace() throws Exception {
        when(service.get())
                .thenReturn(new WorkspaceInfoResponse(
                        "Fake company",
                        "https://fake.atlassian.net",
                        false,
                        null,
                        null,
                        false,
                        null,
                        WorkingHoursDto.of(WorkingHoursSettings.DEFAULT)));
        String body = mvc.perform(get("/api/v1/workspace"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Fake company"))
                .andExpect(jsonPath("$.jiraSiteUrl").value("https://fake.atlassian.net"))
                .andExpect(jsonPath("$.jiraAppConnected").value(false))
                .andExpect(jsonPath("$.jiraAppTokenReceivedAt").doesNotExist())
                .andExpect(jsonPath("$.jiraAppUpdateAvailable").value(false))
                .andExpect(jsonPath("$.serviceAccountEmail").doesNotExist())
                .andExpect(jsonPath("$.workingHours.start").value("08:00"))
                .andExpect(jsonPath("$.workingHours.end").value("17:00"))
                .andExpect(jsonPath("$.workingHours.weekdays[0]").value("MONDAY"))
                .andExpect(jsonPath("$.workingHours.weekdays[4]").value("FRIDAY"))
                .andExpect(jsonPath("$.workingHours.timeZone").value("Asia/Ho_Chi_Minh"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(body)
                        .fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder(
                        "companyName",
                        "jiraSiteUrl",
                        "jiraAppConnected",
                        "jiraAppTokenReceivedAt",
                        "jiraAppVersion",
                        "jiraAppUpdateAvailable",
                        "jiraAppInstallUrl",
                        "workingHours");
    }

    static Stream<MockHttpServletRequestBuilder> malformedRequests() {
        List<String> bodies = List.of("", "null", "[]", "42", "{", "{} {}", "{} garbage");
        return Stream.concat(
                bodies.stream().map(WorkspaceControllerTest::setupRequest),
                bodies.stream().map(WorkspaceControllerTest::updateRequest));
    }

    @ParameterizedTest
    @MethodSource("malformedRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-005.2 AC-007.3 malformed setup and update bodies return safe MSG03 before calling service")
    void rejectsMalformedBody(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG03"));
        verifyNoInteractions(service);
    }

    static Stream<Arguments> fieldErrorRequests() {
        return Stream.of(
                Arguments.of(
                        (Consumer<WorkspaceService>) svc -> when(svc.setup(any()))
                                .thenThrow(new FieldMessageCodeException(
                                        HttpStatus.BAD_REQUEST,
                                        "MSG01",
                                        Map.of("field_name", "Company name"),
                                        "companyName")),
                        setupRequest("{}"),
                        "MSG01",
                        "companyName",
                        "field_name",
                        "Company name"),
                Arguments.of(
                        (Consumer<WorkspaceService>) svc -> when(svc.update(any()))
                                .thenThrow(new FieldMessageCodeException(
                                        HttpStatus.BAD_REQUEST,
                                        "MSG156",
                                        Map.of("tracker_name", "Jira"),
                                        "serviceAccountToken")),
                        updateRequest("{}"),
                        "MSG156",
                        "serviceAccountToken",
                        "tracker_name",
                        "Jira"));
    }

    @ParameterizedTest
    @MethodSource("fieldErrorRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-005.2 AC-007.5 renders field errors and their parameters as Problem Details")
    void rendersFieldError(
            Consumer<WorkspaceService> stub,
            MockHttpServletRequestBuilder request,
            String code,
            String field,
            String paramKey,
            String paramValue)
            throws Exception {
        stub.accept(service);
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.params." + paramKey).value(paramValue))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].params." + paramKey).value(paramValue));
    }

    static Stream<Arguments> missingWorkspaceRequests() {
        return Stream.of(
                Arguments.of(
                        (Consumer<WorkspaceService>)
                                svc -> when(svc.get()).thenThrow(new NotFoundException("MSG60", Map.of())),
                        get("/api/v1/workspace")),
                Arguments.of(
                        (Consumer<WorkspaceService>)
                                svc -> when(svc.update(any())).thenThrow(new NotFoundException("MSG60", Map.of())),
                        updateRequest("{}")));
    }

    @ParameterizedTest
    @MethodSource("missingWorkspaceRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-006.3 AC-007.9 missing Workspace on GET or PUT renders 404 MSG60")
    void rendersMissingWorkspace(Consumer<WorkspaceService> stub, MockHttpServletRequestBuilder request)
            throws Exception {
        stub.accept(service);
        mvc.perform(request)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG60"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    @DisplayName("AC-005.11 duplicate setup renders 409 WORKSPACE_ALREADY_SET_UP")
    void rendersConflict() throws Exception {
        when(service.setup(any())).thenThrow(new BusinessRuleException("WORKSPACE_ALREADY_SET_UP", Map.of()));
        mvc.perform(setupRequest("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORKSPACE_ALREADY_SET_UP"));
    }

    static Stream<MockHttpServletRequestBuilder> protectedRequests() {
        return Stream.of(setupRequest("{}"), get("/api/v1/workspace"), updateRequest("{}"));
    }

    @ParameterizedTest
    @MethodSource("protectedRequests")
    @WithTSolveUser
    @DisplayName("AC-005.13 AC-006.4 AC-007.10 non-Admin cannot set up, read or update Workspace information")
    void rejectsNonAdmin(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }
}
