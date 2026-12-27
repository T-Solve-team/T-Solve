package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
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
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.ActivateProjectRequest;
import vn.tsolve.project.dto.MembersSource;
import vn.tsolve.project.dto.ProjectActivationResult;
import vn.tsolve.project.dto.SiteProjectList;
import vn.tsolve.project.dto.SiteProjectRow;
import vn.tsolve.project.dto.SiteProjectRow.State;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.service.ProjectSiteService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProjectSiteController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ProjectSiteControllerTest {
    private static final UUID PROJECT_ID = new UUID(574, 100);
    private static final UUID UNKNOWN_ID = new UUID(574, 999);
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProjectSiteService service;

    @ParameterizedTest(name = "{0}")
    @MethodSource("adminEndpoints")
    void declaresAdminAccessOnSiteEndpoints_AC_013_5_AC_014_9_AC_016_2(String methodName, Class<?>[] parameterTypes)
            throws Exception {
        Method method = ProjectSiteController.class.getMethod(methodName, parameterTypes);
        PreAuthorize access = method.getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).isEqualTo("hasRole('" + Roles.ADMIN + "')");
    }

    private static Stream<Arguments> adminEndpoints() {
        return Stream.of(
                Arguments.of("listSiteProjects", new Class<?>[0]),
                Arguments.of("activateProject", new Class<?>[] {ActivateProjectRequest.class}),
                Arguments.of("deactivateProject", new Class<?>[] {UUID.class}));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("disallowedSiteRequests")
    void refusesUnauthorizedAndNonAdminAccess_AC_013_5_AC_014_9_AC_016_2(
            String scenario,
            Supplier<MockHttpServletRequestBuilder> request,
            RequestPostProcessor auth,
            int expectedStatus,
            String expectedCode)
            throws Exception {
        assertProblem(mvc.perform(request.get().with(auth)), expectedStatus, expectedCode);
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> disallowedSiteRequests() {
        Supplier<MockHttpServletRequestBuilder> listSite = () -> get("/api/v1/projects/site");
        Supplier<MockHttpServletRequestBuilder> activate = () -> post("/api/v1/projects/activations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"jiraProjectKey\":\"OPS\"}");
        Supplier<MockHttpServletRequestBuilder> deactivate =
                () -> post("/api/v1/projects/" + PROJECT_ID + "/deactivation").with(csrf());
        return Stream.of(
                Arguments.of("anonymous listSiteProjects", listSite, anonymousRequest(), 401, "MSG07"),
                Arguments.of("non-admin listSiteProjects", listSite, asUser(Role.PROJECT_MANAGER), 403, "MSG08"),
                Arguments.of("anonymous activateProject", activate, anonymousRequest(), 401, "MSG07"),
                Arguments.of("non-admin activateProject", activate, asUser(Role.PROJECT_MANAGER), 403, "MSG08"),
                Arguments.of("anonymous deactivateProject", deactivate, anonymousRequest(), 401, "MSG07"),
                Arguments.of("non-admin deactivateProject", deactivate, asUser(Role.PROJECT_MANAGER), 403, "MSG08"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("serviceErrorCases")
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersServiceErrorsAsProblem_AC_013_4_AC_013_5_AC_014_6_AC_016_2(
            String scenario,
            Consumer<ProjectSiteService> stubService,
            Supplier<MockHttpServletRequestBuilder> request,
            int expectedStatus,
            String expectedCode)
            throws Exception {
        stubService.accept(service);
        assertProblem(mvc.perform(request.get()), expectedStatus, expectedCode);
    }

    private static Stream<Arguments> serviceErrorCases() {
        return Stream.of(
                Arguments.of(
                        "inactive admin forbidden on site list",
                        (Consumer<ProjectSiteService>)
                                s -> when(s.listSiteProjects()).thenThrow(new ProjectAccessDeniedException()),
                        (Supplier<MockHttpServletRequestBuilder>) () -> get("/api/v1/projects/site"),
                        403,
                        "MSG08"),
                Arguments.of(
                        "tracker unavailable on site list",
                        (Consumer<ProjectSiteService>)
                                s -> when(s.listSiteProjects()).thenThrow(new ProjectTrackerUnavailableException()),
                        (Supplier<MockHttpServletRequestBuilder>) () -> get("/api/v1/projects/site"),
                        503,
                        "MSG06"),
                Arguments.of(
                        "already active conflict on activation",
                        (Consumer<ProjectSiteService>) s -> when(s.activateProject(any()))
                                .thenThrow(new BusinessRuleException("MSG_NEW_PI_7", Map.of())),
                        (Supplier<MockHttpServletRequestBuilder>) () -> post("/api/v1/projects/activations")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"jiraProjectKey\":\"OPS\"}"),
                        409,
                        "MSG_NEW_PI_7"),
                Arguments.of(
                        "unknown project on deactivation",
                        (Consumer<ProjectSiteService>) s -> when(s.deactivateProject(UNKNOWN_ID))
                                .thenThrow(new NotFoundException("MSG04", Map.of())),
                        (Supplier<MockHttpServletRequestBuilder>)
                                () -> post("/api/v1/projects/" + UNKNOWN_ID + "/deactivation")
                                        .with(csrf()),
                        404,
                        "MSG04"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsSiteProjectsWithStateAndWaitingReason_AC_013_1_AC_013_2_AC_013_3() throws Exception {
        when(service.listSiteProjects())
                .thenReturn(new SiteProjectList(
                        List.of(
                                new SiteProjectRow(
                                        "ARC",
                                        null,
                                        null,
                                        State.WAITING_TO_COMPLETE,
                                        true,
                                        PROJECT_ID,
                                        null,
                                        List.of("Alice Nguyen"),
                                        new WaitingReasonResponse(
                                                WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT,
                                                List.of(new WaitingReasonResponse.Person("Alice Nguyen", null)))),
                                new SiteProjectRow(
                                        "OPS",
                                        "Operations",
                                        null,
                                        State.NOT_IN_TSOLVE,
                                        false,
                                        null,
                                        null,
                                        List.of(),
                                        null)),
                        MembersSource.T_SOLVE));

        mvc.perform(get("/api/v1/projects/site"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membersSource").value("T_SOLVE"))
                .andExpect(jsonPath("$.projects.length()").value(2))
                .andExpect(jsonPath("$.projects[0].jiraProjectKey").value("ARC"))
                .andExpect(jsonPath("$.projects[0].notInJira").value(true))
                .andExpect(jsonPath("$.projects[0].state").value("WAITING_TO_COMPLETE"))
                .andExpect(jsonPath("$.projects[0].projectId").value(PROJECT_ID.toString()))
                .andExpect(jsonPath("$.projects[0].waitingReason.code").value("PROJECT_MANAGER_WITHOUT_DEPARTMENT"))
                .andExpect(jsonPath("$.projects[0].waitingReason.people[0].fullName")
                        .value("Alice Nguyen"))
                .andExpect(jsonPath("$.projects[1].jiraProjectKey").value("OPS"))
                .andExpect(jsonPath("$.projects[1].name").value("Operations"))
                .andExpect(jsonPath("$.projects[1].state").value("NOT_IN_TSOLVE"))
                .andExpect(jsonPath("$.projects[1].notInJira").value(false));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void answers201ForNewActivationAnd200ForReactivation_AC_014_1_AC_014_2() throws Exception {
        SiteProjectRow row = new SiteProjectRow(
                "OPS",
                null,
                null,
                State.WAITING_TO_COMPLETE,
                false,
                PROJECT_ID,
                null,
                List.of(),
                new WaitingReasonResponse(WaitingReasonCode.NO_PROJECT_MANAGER, List.of()));
        when(service.activateProject(new ActivateProjectRequest("OPS")))
                .thenReturn(new ProjectActivationResult(row, true), new ProjectActivationResult(row, false));

        mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jiraProjectKey\":\"OPS\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projectId").value(PROJECT_ID.toString()))
                .andExpect(jsonPath("$.state").value("WAITING_TO_COMPLETE"));

        mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jiraProjectKey\":\"OPS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(PROJECT_ID.toString()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidActivationKeyBodies")
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesInvalidActivationKeyWithValidationError_AC_014_6(String body, String expectedCode) throws Exception {
        mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("jiraProjectKey"));
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> invalidActivationKeyBodies() {
        return Stream.of(
                Arguments.of("{}", "MSG01"),
                Arguments.of("{\"jiraProjectKey\":null}", "MSG01"),
                Arguments.of("{\"jiraProjectKey\":\"\"}", "MSG01"),
                Arguments.of("{\"jiraProjectKey\":\"   \"}", "MSG01"),
                Arguments.of("{\"jiraProjectKey\":\"AAAAAAAAAAAAAAAAAAAAA\"}", "MSG02"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void deactivatesProjectAndReturnsRemovedRow_AC_016_1() throws Exception {
        SiteProjectRow removed = new SiteProjectRow(
                "OPS", null, null, State.REMOVED, false, PROJECT_ID, "Operations", List.of("Alice"), null);
        when(service.deactivateProject(PROJECT_ID)).thenReturn(removed);

        mvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/deactivation").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("REMOVED"))
                .andExpect(jsonPath("$.projectId").value(PROJECT_ID.toString()));
    }

    private static RequestPostProcessor anonymousRequest() {
        return request -> request;
    }

    private static RequestPostProcessor asUser(Role... roles) {
        TSolveUser user = new TSolveUser(TEST_USER_ID, "user@example.test", "Test User", Set.of(roles));
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    private void assertProblem(ResultActions result, int statusCode, String code) throws Exception {
        result.andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.status").value(statusCode))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.params").isMap())
                .andExpect(jsonPath("$.params").isEmpty())
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }
}
