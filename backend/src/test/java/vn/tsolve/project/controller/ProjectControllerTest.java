package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectIssueTypeResponse;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.service.ProjectMemberService;
import vn.tsolve.project.service.ProjectSettingsService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProjectController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ProjectControllerTest {
    private static final UUID PROJECT = new UUID(127, 10);
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProjectMemberService memberService;

    @MockBean
    private ProjectSettingsService settingsService;

    private void assertNoFieldProblem(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.params").isMap())
                .andExpect(jsonPath("$.params").isEmpty())
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsMyProjectsListWithStateAndWaitingReason_AC_017_1() throws Exception {
        UUID old = UUID.fromString("8d1b5d72-6c12-4b95-83e4-c9a6b1181001");
        UUID ops = UUID.fromString("8d1b5d72-6c12-4b95-83e4-c9a6b1181002");
        when(memberService.listMyProjects())
                .thenReturn(List.of(
                        new MyProjectRow(
                                old,
                                "OLD",
                                null,
                                List.of("Alex Nguyen"),
                                2,
                                ProjectStatus.ACTIVE,
                                ProjectState.WAITING_TO_COMPLETE,
                                new WaitingReasonResponse(
                                        WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT,
                                        List.of(new WaitingReasonResponse.Person("Alex Nguyen", null)))),
                        new MyProjectRow(
                                ops,
                                "OPS",
                                "IT Operations",
                                List.of("Alex Nguyen", "Binh Tran"),
                                1,
                                ProjectStatus.ACTIVE,
                                ProjectState.ACTIVE,
                                null)));
        listRequest()
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].projectId").value(old.toString()))
                .andExpect(jsonPath("$[0].jiraProjectKey").value("OLD"))
                .andExpect(jsonPath("$[0].departmentName").isEmpty())
                .andExpect(jsonPath("$[0].resolverCount").value(2))
                .andExpect(jsonPath("$[0].state").value("WAITING_TO_COMPLETE"))
                .andExpect(jsonPath("$[0].waitingReason.code").value("PROJECT_MANAGER_WITHOUT_DEPARTMENT"))
                .andExpect(jsonPath("$[1].projectId").value(ops.toString()))
                .andExpect(jsonPath("$[1].departmentName").value("IT Operations"))
                .andExpect(jsonPath("$[1].projectManagers[0]").value("Alex Nguyen"))
                .andExpect(jsonPath("$[1].projectManagers[1]").value("Binh Tran"))
                .andExpect(jsonPath("$[1].resolverCount").value(1))
                .andExpect(jsonPath("$[1].status").value("ACTIVE"))
                .andExpect(jsonPath("$[1].state").value("ACTIVE"));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsEmptyArrayWhenManagingNoProjects_AC_017_1() throws Exception {
        when(memberService.listMyProjects()).thenReturn(List.of());
        listRequest().andExpect(status().isOk()).andExpect(content().json("[]", true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpointRoleAnnotations")
    void declaresEndpointRoleAccess_AC_017_2_AC_018_10(
            String methodName, Class<?>[] parameterTypes, String expectedExpression) throws Exception {
        Method method = ProjectController.class.getMethod(methodName, parameterTypes);
        PreAuthorize access = method.getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).isEqualTo(expectedExpression);
    }

    private static Stream<Arguments> endpointRoleAnnotations() {
        String pmOrAdmin = "hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')";
        return Stream.of(
                Arguments.of("listMyProjects", new Class<?>[0], "hasRole('" + Roles.PROJECT_MANAGER + "')"),
                Arguments.of("getProjectSettings", new Class<?>[] {UUID.class}, pmOrAdmin),
                Arguments.of(
                        "updateProjectSettings", new Class<?>[] {UUID.class, ProjectSettingsRequest.class}, pmOrAdmin));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("disallowedRequests")
    void refusesUnauthorizedAndDisallowedRoleRequests_AC_017_2_AC_018_10(
            String scenario,
            Supplier<MockHttpServletRequestBuilder> request,
            RequestPostProcessor auth,
            int expectedStatus,
            String expectedCode)
            throws Exception {
        assertNoFieldProblem(mvc.perform(request.get().with(auth)), expectedStatus, expectedCode);
        verifyNoInteractions(memberService, settingsService);
    }

    private static Stream<Arguments> disallowedRequests() {
        Supplier<MockHttpServletRequestBuilder> listMy = () -> get("/api/v1/projects");
        Supplier<MockHttpServletRequestBuilder> getSettings = () -> get("/api/v1/projects/" + PROJECT + "/settings");
        Supplier<MockHttpServletRequestBuilder> putSettings = () -> put("/api/v1/projects/" + PROJECT + "/settings")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}");
        Supplier<MockHttpServletRequestBuilder> issueTypes = () -> get("/api/v1/projects/" + PROJECT + "/issue-types");
        return Stream.of(
                Arguments.of("anonymous listProjectIssueTypes", issueTypes, anonymousRequest(), 401, "MSG07"),
                Arguments.of("resolver listProjectIssueTypes", issueTypes, asUser(Role.TICKET_RESOLVER), 403, "MSG08"),
                Arguments.of("anonymous listMyProjects", listMy, anonymousRequest(), 401, "MSG07"),
                Arguments.of("employee listMyProjects", listMy, asUser(), 403, "MSG08"),
                Arguments.of("admin-only listMyProjects", listMy, asUser(Role.ADMIN), 403, "MSG08"),
                Arguments.of("anonymous getProjectSettings", getSettings, anonymousRequest(), 401, "MSG07"),
                Arguments.of("anonymous updateProjectSettings", putSettings, anonymousRequest(), 401, "MSG07"),
                Arguments.of("resolver getProjectSettings", getSettings, asUser(Role.TICKET_RESOLVER), 403, "MSG08"),
                Arguments.of(
                        "resolver updateProjectSettings", putSettings, asUser(Role.TICKET_RESOLVER), 403, "MSG08"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listMyProjectsServiceErrors")
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersListMyProjectsServiceError_AC_017_1_AC_017_2(
            String scenario, RuntimeException failure, int expectedStatus, String expectedCode) throws Exception {
        when(memberService.listMyProjects()).thenThrow(failure);
        assertNoFieldProblem(listRequest(), expectedStatus, expectedCode);
    }

    private static Stream<Arguments> listMyProjectsServiceErrors() {
        return Stream.of(
                Arguments.of("ineligible caller", new ProjectAccessDeniedException(), 403, "MSG08"),
                Arguments.of("unbound workspace", new IllegalStateException("no Workspace is bound"), 500, "MSG06"));
    }

    private ResultActions listRequest() throws Exception {
        return mvc.perform(get("/api/v1/projects"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsProjectSettingsWithDefaults_AC_018_1() throws Exception {
        when(settingsService.getSettings(PROJECT)).thenReturn(sampleSettings());

        mvc.perform(get("/api/v1/projects/" + PROJECT + "/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assistEnabled").value(true))
                .andExpect(jsonPath("$.confidenceThreshold").value(0.75))
                .andExpect(jsonPath("$.autoClose.enabled").value(false))
                .andExpect(jsonPath("$.autoClose.reminderHours").value(8))
                .andExpect(jsonPath("$.autoClose.closeHours").value(16))
                .andExpect(jsonPath("$.reviewRange").value(3))
                .andExpect(jsonPath("$.issueTypeIds[0]").value("10015"))
                .andExpect(jsonPath("$.defaults.confidenceThreshold").value(0.7))
                .andExpect(jsonPath("$.defaults.helpfulRate").value(0.5))
                .andExpect(jsonPath("$.defaults.minRatings").value(5))
                .andExpect(jsonPath("$.defaults.wrongMarks").value(2))
                .andExpect(jsonPath("$.defaults.wrongDays").value(30));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void updatesProjectSettingsAndIgnoresDefaultsInBody_AC_018_2() throws Exception {
        when(settingsService.updateSettings(any(), any())).thenReturn(sampleSettings());

        mvc.perform(put("/api/v1/projects/" + PROJECT + "/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                              "assistEnabled": true,
                              "confidenceThreshold": 0.75,
                              "autoClose": {"enabled": false, "reminderHours": 8, "closeHours": 16},
                              "defaultResolverId": null,
                              "needsUpdate": {"helpfulRate": null, "minRatings": null, "wrongMarks": null, "wrongDays": null},
                              "reviewRange": 3,
                              "defaults": {"confidenceThreshold": 0.99}
                            }
                            """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assistEnabled").value(true));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{",
                "{\"assistEnabled\":\"true\",\"autoClose\":{\"enabled\":false,\"reminderHours\":8,\"closeHours\":16},"
                        + "\"reviewRange\":3}",
                "{\"assistEnabled\":1,\"autoClose\":{\"enabled\":false,\"reminderHours\":8,\"closeHours\":16},"
                        + "\"reviewRange\":3}",
                "{\"assistEnabled\":true,\"autoClose\":{\"enabled\":\"false\",\"reminderHours\":8,\"closeHours\":16},"
                        + "\"reviewRange\":3}"
            })
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesUnreadableOrNonBooleanSettingsBodyWithMsg06_AC_018_5(String body) throws Exception {
        assertNoFieldProblem(
                mvc.perform(put("/api/v1/projects/" + PROJECT + "/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                400,
                "MSG06");
        verifyNoInteractions(settingsService);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersAutoCloseMissingDoneStatusConflict_AC_019_3() throws Exception {
        when(settingsService.updateSettings(any(), any()))
                .thenThrow(new BusinessRuleException("MSG_NEW_PI_5", Map.of("project_key", "OPS")));

        mvc.perform(put("/api/v1/projects/" + PROJECT + "/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assistEnabled\":true,\"autoClose\":{\"enabled\":true,\"reminderHours\":8,"
                                + "\"closeHours\":16},\"reviewRange\":3}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_PI_5"))
                .andExpect(jsonPath("$.params.project_key").value("OPS"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void listsTheIssueTypesOfAProject_AC_024_1() throws Exception {
        when(settingsService.listIssueTypes(PROJECT))
                .thenReturn(List.of(new ProjectIssueTypeResponse("10000", "Epic", false)));

        mvc.perform(get("/api/v1/projects/" + PROJECT + "/issue-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("10000"))
                .andExpect(jsonPath("$[0].name").value("Epic"))
                .andExpect(jsonPath("$[0].standard").value(false));
    }

    private static RequestPostProcessor anonymousRequest() {
        return request -> request;
    }

    private static RequestPostProcessor asUser(Role... roles) {
        TSolveUser user = new TSolveUser(TEST_USER_ID, "user@example.test", "Test User", Set.of(roles));
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    private ProjectSettingsResponse sampleSettings() {
        return new ProjectSettingsResponse(
                true,
                new BigDecimal("0.75"),
                new ProjectSettingsResponse.AutoClose(false, 8, 16),
                null,
                new ProjectSettingsResponse.NeedsUpdate(null, null, null, null),
                3,
                List.of("10015"),
                new ProjectSettingsResponse.Defaults(new BigDecimal("0.7"), new BigDecimal("0.5"), 5, 2, 30));
    }
}
