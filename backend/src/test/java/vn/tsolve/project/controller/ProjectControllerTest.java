package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Arrays;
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
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.MyProjectRow;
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

    @Test
    void declaresListMyProjectsProjectManagerAccess_AC_017_2() {
        Method method = Arrays.stream(ProjectController.class.getMethods())
                .filter(candidate -> candidate.getName().equals("listMyProjects") && candidate.getParameterCount() == 0)
                .findFirst()
                .orElse(null);
        assertThat(method).as("public listMyProjects() handler").isNotNull();
        PreAuthorize access = method.getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).contains(Roles.PROJECT_MANAGER).isEqualTo("hasRole('PROJECT_MANAGER')");
    }

    @Test
    void refusesAnonymousListMyProjects_AC_017_2() throws Exception {
        assertNoFieldProblem(listRequest(), 401, "MSG07");
        verifyNoInteractions(memberService);
    }

    @Test
    @WithTSolveUser
    void refusesEmployeeListMyProjects_AC_017_2() throws Exception {
        assertNoFieldProblem(listRequest(), 403, "MSG08");
        verifyNoInteractions(memberService);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesAdminOnlyListMyProjects_AC_017_2() throws Exception {
        assertNoFieldProblem(listRequest(), 403, "MSG08");
        verifyNoInteractions(memberService);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersIneligibleListMyProjectsCaller_AC_017_2() throws Exception {
        when(memberService.listMyProjects()).thenThrow(new ProjectAccessDeniedException());
        assertNoFieldProblem(listRequest(), 403, "MSG08");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersUnboundListMyProjectsWorkspace_AC_017_1() throws Exception {
        when(memberService.listMyProjects()).thenThrow(new IllegalStateException("no Workspace is bound"));
        assertNoFieldProblem(listRequest(), 500, "MSG06");
    }

    private ResultActions listRequest() throws Exception {
        return mvc.perform(get("/api/v1/projects"));
    }

    @Test
    void declaresProjectManagerOrAdminAccessOnSettingsEndpoints_AC_018_10() throws Exception {
        PreAuthorize getAccess = ProjectController.class
                .getMethod("getProjectSettings", UUID.class)
                .getAnnotation(PreAuthorize.class);
        PreAuthorize putAccess = ProjectController.class
                .getMethod("updateProjectSettings", UUID.class, ProjectSettingsRequest.class)
                .getAnnotation(PreAuthorize.class);
        String expected = "hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')";
        assertThat(getAccess).isNotNull();
        assertThat(getAccess.value()).isEqualTo(expected);
        assertThat(putAccess).isNotNull();
        assertThat(putAccess.value()).isEqualTo(expected);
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
    void refusesAnonymousOnSettingsEndpoints_AC_018_10() throws Exception {
        assertNoFieldProblem(mvc.perform(get("/api/v1/projects/" + PROJECT + "/settings")), 401, "MSG07");
        assertNoFieldProblem(
                mvc.perform(put("/api/v1/projects/" + PROJECT + "/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                401,
                "MSG07");
        verifyNoInteractions(settingsService);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void refusesNonManagerNonAdminOnSettingsEndpoints_AC_018_10() throws Exception {
        assertNoFieldProblem(mvc.perform(get("/api/v1/projects/" + PROJECT + "/settings")), 403, "MSG08");
        assertNoFieldProblem(
                mvc.perform(put("/api/v1/projects/" + PROJECT + "/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                403,
                "MSG08");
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

    private ProjectSettingsResponse sampleSettings() {
        return new ProjectSettingsResponse(
                true,
                new BigDecimal("0.75"),
                new ProjectSettingsResponse.AutoClose(false, 8, 16),
                null,
                new ProjectSettingsResponse.NeedsUpdate(null, null, null, null),
                3,
                new ProjectSettingsResponse.Defaults(new BigDecimal("0.7"), new BigDecimal("0.5"), 5, 2, 30));
    }
}
