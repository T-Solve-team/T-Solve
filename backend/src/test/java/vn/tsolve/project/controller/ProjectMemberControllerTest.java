package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.service.ProjectMemberService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProjectMemberController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ProjectMemberControllerTest {
    private static final UUID PROJECT = new UUID(574, 201);
    private static final UUID USER = new UUID(574, 202);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProjectMemberService service;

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
                                        new WaitingReasonResponse.Person("Bob Le", "Support")))));

        mvc.perform(get("/api/v1/projects/" + PROJECT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PROJECT.toString()))
                .andExpect(jsonPath("$.jiraProjectKey").value("OPS"))
                .andExpect(jsonPath("$.jiraProjectName").isEmpty())
                .andExpect(jsonPath("$.departmentName").isEmpty())
                .andExpect(jsonPath("$.projectManagers[0]").value("Alice Nguyen"))
                .andExpect(jsonPath("$.projectManagers[1]").value("Bob Le"))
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

    @Test
    void refusesAnonymousDetailAndMembers_AC_001_3() throws Exception {
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT)), 401, "MSG07");
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT + "/members")), 401, "MSG07");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void refusesNonManagerNonAdminDetailAndMembers_AC_001_3() throws Exception {
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT)), 403, "MSG08");
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT + "/members")), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersForbiddenFromServiceWithoutProjectData_AC_001_3() throws Exception {
        when(service.getProject(PROJECT)).thenThrow(new AccessDeniedException("denied"));
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT)), 403, "MSG08");
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersNotFoundForUnknownProject_AC_001_4() throws Exception {
        when(service.getProject(PROJECT)).thenThrow(new NotFoundException("MSG04", Map.of()));
        when(service.listMembers(PROJECT)).thenThrow(new NotFoundException("MSG04", Map.of()));
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT)), 404, "MSG04");
        assertProblem(mvc.perform(get("/api/v1/projects/" + PROJECT + "/members")), 404, "MSG04");
    }

    private void assertProblem(ResultActions result, int statusCode, String code) throws Exception {
        result.andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.status").value(statusCode))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.jiraProjectKey").doesNotExist());
    }
}
