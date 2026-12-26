package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.MembersSource;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.service.ProjectMemberChangeService;
import vn.tsolve.project.service.ProjectMemberService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProjectMemberController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ProjectMemberControllerTest {
    private static final UUID PROJECT = new UUID(574, 201);
    private static final UUID USER = new UUID(574, 202);
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProjectMemberService service;

    @MockBean
    private ProjectMemberChangeService changes;

    @Test
    void allowsProjectManagerOrAdminOnDetailAndMembers_AC_001_1_AC_001_2_AC_001_3() throws Exception {
        for (String name : List.of("getProject", "listProjectMembers")) {
            Method method = ProjectMemberController.class.getMethod(name, UUID.class);
            PreAuthorize access = method.getAnnotation(PreAuthorize.class);
            assertThat(access).isNotNull();
            assertThat(access.value()).isEqualTo("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')");
        }
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsProjectDetailWithMultipleManagersStateAndWaitingReason_AC_001_1() throws Exception {
        when(service.getProject(PROJECT))
                .thenReturn(new ProjectSummaryResponse(
                        PROJECT,
                        "OPS",
                        null,
                        null,
                        List.of("Alice Nguyen", "Bob Le"),
                        ProjectStatus.ACTIVE,
                        ProjectState.WAITING_TO_COMPLETE,
                        new WaitingReasonResponse(
                                WaitingReasonCode.PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS,
                                List.of(
                                        new WaitingReasonResponse.Person("Alice Nguyen", "Operations"),
                                        new WaitingReasonResponse.Person("Bob Le", "Support"))),
                        MembersSource.JIRA));

        mvc.perform(get("/api/v1/projects/" + PROJECT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PROJECT.toString()))
                .andExpect(jsonPath("$.jiraProjectKey").value("OPS"))
                .andExpect(jsonPath("$.jiraProjectName").isEmpty())
                .andExpect(jsonPath("$.departmentName").isEmpty())
                .andExpect(jsonPath("$.projectManagers[0]").value("Alice Nguyen"))
                .andExpect(jsonPath("$.projectManagers[1]").value("Bob Le"))
                .andExpect(jsonPath("$.membersSource").value("JIRA"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.state").value("WAITING_TO_COMPLETE"))
                .andExpect(jsonPath("$.waitingReason.code").value("PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsProjectMembersForAdmin_AC_001_2() throws Exception {
        when(service.listMembers(PROJECT))
                .thenReturn(List.of(new ProjectMemberResponse(
                        USER,
                        "Alice Nguyen",
                        "alice@example.test",
                        ProjectMemberResponse.Role.PROJECT_MANAGER,
                        Instant.parse("2026-12-01T00:00:00Z"))));

        mvc.perform(get("/api/v1/projects/" + PROJECT + "/members"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(USER.toString()))
                .andExpect(jsonPath("$[0].role").value("PROJECT_MANAGER"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("disallowedRequests")
    void refusesUnauthorizedAndDisallowedRolesOnDetailAndMembers_AC_001_3(
            String scenario, String path, RequestPostProcessor auth, int expectedStatus, String expectedCode)
            throws Exception {
        assertProblem(mvc.perform(get(path).with(auth)), expectedStatus, expectedCode);
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> disallowedRequests() {
        String detail = "/api/v1/projects/" + PROJECT;
        String members = "/api/v1/projects/" + PROJECT + "/members";
        return Stream.of(
                Arguments.of("anonymous detail", detail, anonymousRequest(), 401, "MSG07"),
                Arguments.of("anonymous members", members, anonymousRequest(), 401, "MSG07"),
                Arguments.of("resolver detail", detail, asUser(Role.TICKET_RESOLVER), 403, "MSG08"),
                Arguments.of("resolver members", members, asUser(Role.TICKET_RESOLVER), 403, "MSG08"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("serviceErrors")
    void rendersServiceErrorsWithoutProjectData_AC_001_3_AC_001_4(
            String scenario,
            Consumer<ProjectMemberService> stubService,
            String path,
            RequestPostProcessor auth,
            int expectedStatus,
            String expectedCode)
            throws Exception {
        stubService.accept(service);
        assertProblem(mvc.perform(get(path).with(auth)), expectedStatus, expectedCode);
    }

    private static Stream<Arguments> serviceErrors() {
        String detail = "/api/v1/projects/" + PROJECT;
        String members = "/api/v1/projects/" + PROJECT + "/members";
        return Stream.of(
                Arguments.of(
                        "forbidden detail",
                        (Consumer<ProjectMemberService>)
                                s -> when(s.getProject(PROJECT)).thenThrow(new AccessDeniedException("denied")),
                        detail,
                        asUser(Role.PROJECT_MANAGER),
                        403,
                        "MSG08"),
                Arguments.of(
                        "unknown project detail",
                        (Consumer<ProjectMemberService>)
                                s -> when(s.getProject(PROJECT)).thenThrow(new NotFoundException("MSG04", Map.of())),
                        detail,
                        asUser(Role.ADMIN),
                        404,
                        "MSG04"),
                Arguments.of(
                        "unknown project members",
                        (Consumer<ProjectMemberService>)
                                s -> when(s.listMembers(PROJECT)).thenThrow(new NotFoundException("MSG04", Map.of())),
                        members,
                        asUser(Role.ADMIN),
                        404,
                        "MSG04"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"userIds\":[\"00000000-0000-0000-0000-000000000001\"]}",
                "{\"role\":\"ADMIN\",\"userIds\":[\"00000000-0000-0000-0000-000000000001\"]}",
                "{\"role\":\"MEMBER\"}",
                "{\"role\":\"MEMBER\",\"userIds\":[]}",
                "{\"role\":\"MEMBER\",\"userIds\":[null]}",
                "{\"role\":\"MEMBER\",\"userIds\":[\"00000000-0000-0000-0000-000000000001\","
                        + "\"00000000-0000-0000-0000-000000000001\"]}"
            })
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesMalformedAdd_AC_023_5(String body) throws Exception {
        mvc.perform(post("/api/v1/projects/" + PROJECT + "/members")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(changes);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesMissingOrUnknownRoleOfTheCandidates_AC_023_3() throws Exception {
        String path = "/api/v1/projects/" + PROJECT + "/member-candidates";
        mvc.perform(get(path)).andExpect(status().isBadRequest());
        mvc.perform(get(path).param("role", "ADMIN")).andExpect(status().isBadRequest());
        verifyNoInteractions(changes);
    }

    @Test
    void refusesOtherRolesOnEveryMemberChange_AC_023_10() throws Exception {
        String project = "/api/v1/projects/" + PROJECT;
        RequestPostProcessor resolver = asUser(Role.TICKET_RESOLVER);
        assertProblem(
                mvc.perform(get(project + "/member-candidates")
                        .param("role", "MEMBER")
                        .with(resolver)),
                403,
                "MSG08");
        assertProblem(
                mvc.perform(post(project + "/members")
                        .with(resolver)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\",\"userIds\":[\"" + USER + "\"]}")),
                403,
                "MSG08");
        assertProblem(
                mvc.perform(delete(project + "/members/" + USER).with(resolver).with(csrf())), 403, "MSG08");
        verifyNoInteractions(changes);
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
                .andExpect(jsonPath("$.jiraProjectKey").doesNotExist());
    }
}
