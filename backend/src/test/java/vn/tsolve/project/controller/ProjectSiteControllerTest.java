package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.ActivateProjectRequest;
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

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ProjectSiteService service;

    @Test
    void declaresAdminAccessOnSiteProjects_AC_013_5() throws Exception {
        Method method = ProjectSiteController.class.getMethod("listSiteProjects");
        PreAuthorize access = method.getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).isEqualTo("hasRole('" + Roles.ADMIN + "')");
    }

    @Test
    void refusesAnonymousSiteProjects_AC_013_5() throws Exception {
        assertProblem(mvc.perform(get("/api/v1/projects/site")), 401, "MSG07");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesNonAdminSiteProjects_AC_013_5() throws Exception {
        assertProblem(mvc.perform(get("/api/v1/projects/site")), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersInactiveAdminForbidden_AC_013_5() throws Exception {
        when(service.listSiteProjects()).thenThrow(new ProjectAccessDeniedException());
        assertProblem(mvc.perform(get("/api/v1/projects/site")), 403, "MSG08");
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersTrackerUnavailableForSiteProjects_AC_013_4() throws Exception {
        when(service.listSiteProjects()).thenThrow(new ProjectTrackerUnavailableException());
        assertProblem(mvc.perform(get("/api/v1/projects/site")), 503, "MSG06");
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsSiteProjectsWithStateAndWaitingReason_AC_013_1_AC_013_2_AC_013_3() throws Exception {
        when(service.listSiteProjects())
                .thenReturn(new SiteProjectList(List.of(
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
                                "OPS", "Operations", null, State.NOT_IN_TSOLVE, false, null, null, List.of(), null))));

        mvc.perform(get("/api/v1/projects/site"))
                .andExpect(status().isOk())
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
    void declaresAdminAccessOnActivateAndDeactivate_AC_014_9_AC_016_2() throws Exception {
        PreAuthorize activate = ProjectSiteController.class
                .getMethod("activateProject", ActivateProjectRequest.class)
                .getAnnotation(PreAuthorize.class);
        PreAuthorize deactivate = ProjectSiteController.class
                .getMethod("deactivateProject", UUID.class)
                .getAnnotation(PreAuthorize.class);
        assertThat(activate).isNotNull();
        assertThat(activate.value()).isEqualTo("hasRole('" + Roles.ADMIN + "')");
        assertThat(deactivate).isNotNull();
        assertThat(deactivate.value()).isEqualTo("hasRole('" + Roles.ADMIN + "')");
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

    @ParameterizedTest
    @ValueSource(
            strings = {"{}", "{\"jiraProjectKey\":null}", "{\"jiraProjectKey\":\"\"}", "{\"jiraProjectKey\":\"   \"}"})
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesBlankActivationKeyWithMsg01_AC_014_6(String body) throws Exception {
        mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesOverlongActivationKeyWithMsg02_AC_014_6() throws Exception {
        mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jiraProjectKey\":\"AAAAAAAAAAAAAAAAAAAAA\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @Test
    void refusesAnonymousAndNonAdminOnActivateAndDeactivate_AC_014_9_AC_016_2() throws Exception {
        assertProblem(
                mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jiraProjectKey\":\"OPS\"}")),
                401,
                "MSG07");
        assertProblem(
                mvc.perform(
                        post("/api/v1/projects/" + PROJECT_ID + "/deactivation").with(csrf())),
                401,
                "MSG07");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesNonAdminOnActivateAndDeactivate_AC_014_9_AC_016_2() throws Exception {
        assertProblem(
                mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jiraProjectKey\":\"OPS\"}")),
                403,
                "MSG08");
        assertProblem(
                mvc.perform(
                        post("/api/v1/projects/" + PROJECT_ID + "/deactivation").with(csrf())),
                403,
                "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersActivationConflictAndDeactivationResponses_AC_014_6_AC_016_1_AC_016_2() throws Exception {
        when(service.activateProject(any())).thenThrow(new BusinessRuleException("MSG_NEW_PI_7", Map.of()));
        assertProblem(
                mvc.perform(post("/api/v1/projects/activations")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jiraProjectKey\":\"OPS\"}")),
                409,
                "MSG_NEW_PI_7");

        SiteProjectRow removed = new SiteProjectRow(
                "OPS", null, null, State.REMOVED, false, PROJECT_ID, "Operations", List.of("Alice"), null);
        when(service.deactivateProject(PROJECT_ID)).thenReturn(removed);
        mvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/deactivation").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("REMOVED"))
                .andExpect(jsonPath("$.projectId").value(PROJECT_ID.toString()));

        UUID unknown = new UUID(574, 999);
        when(service.deactivateProject(unknown)).thenThrow(new NotFoundException("MSG04", Map.of()));
        assertProblem(
                mvc.perform(
                        post("/api/v1/projects/" + unknown + "/deactivation").with(csrf())),
                404,
                "MSG04");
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
