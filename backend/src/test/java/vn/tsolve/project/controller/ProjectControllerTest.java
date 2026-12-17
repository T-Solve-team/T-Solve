package vn.tsolve.project.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.project.dto.CreateProjectRequest;
import vn.tsolve.project.dto.JiraProjectLink;
import vn.tsolve.project.dto.JiraProjectListResponse;
import vn.tsolve.project.dto.JiraProjectResponse;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectConnectionTestRequest;
import vn.tsolve.project.dto.ProjectConnectionTestResponse;
import vn.tsolve.project.dto.ProjectResponse;
import vn.tsolve.project.dto.ProjectSaveResult;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.service.ProjectMemberService;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.project.service.ProjectSettingsService;
import vn.tsolve.tracker.dto.TrackerStatus;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = ProjectController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class ProjectControllerTest {
    private static final String PATH = "/api/v1/projects/connection-test";
    private static final String VALID = "{\"jiraProjectKey\":\"OPS\"}";
    private static final UUID PROJECT = new UUID(127, 10);
    private static final List<TrackerStatus> STATUSES =
            List.of(new TrackerStatus("10000", "To Do", false), new TrackerStatus("10002", "Done", true));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockBean
    private ProjectService service;

    @MockBean
    private ProjectMemberService memberService;

    @MockBean
    private ProjectSettingsService settingsService;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"jiraProjectKey\":null}",
                "{\"jiraProjectKey\":\"\"}",
                "{\"jiraProjectKey\":\"   \"}",
                "{\"jiraProjectKey\":\"                     \"}"
            })
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesBlankKey_AC_004_2(String body) throws Exception {
        assertKeyError(perform(body), "MSG01", Map.of("field_name", "jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AAAAAAAAAAAAAAAAAAAAA", "😀😀😀😀😀😀😀😀😀😀😀"})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesMoreThanTwentyUtf16Units_AC_004_3(String key) throws Exception {
        assertKeyError(perform(keyBody(key)), "MSG02", Map.of("field_name", "jiraProjectKey", "max_length", 20));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AAAAAAAAAAAAAAAAAAAA", "😀😀😀😀😀😀😀😀😀😀"})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void acceptsTwentyUtf16UnitsWithoutLengthError_AC_004_3(String key) throws Exception {
        when(service.testConnection(any())).thenReturn(newResponse());
        perform(keyBody(key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").doesNotExist());
        verify(service).testConnection(new ProjectConnectionTestRequest(key));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "{\"jiraProjectKey\":}", "["})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesUnreadableJson_AC_004_20(String body) throws Exception {
        assertNoFieldProblem(perform(body), 400, "MSG06");
        verifyNoInteractions(service);
    }

    @Test
    void declaresProjectManagerMethodAccess_AC_010_1() {
        Method method = Arrays.stream(ProjectController.class.getMethods())
                .filter(candidate -> candidate.getName().equals("testConnection")
                        && Arrays.equals(
                                candidate.getParameterTypes(), new Class<?>[] {ProjectConnectionTestRequest.class}))
                .findFirst()
                .orElse(null);
        assertThat(method)
                .as("public testConnection(ProjectConnectionTestRequest) handler")
                .isNotNull();
        PreAuthorize access = method.getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).contains(Roles.PROJECT_MANAGER).isEqualTo("hasRole('PROJECT_MANAGER')");
    }

    @Test
    void declaresProjectManagerAccessOnTheJiraProjectList_AC_010_1() throws Exception {
        PreAuthorize access =
                ProjectController.class.getMethod("listJiraProjects").getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).isEqualTo("hasRole('PROJECT_MANAGER')");
    }

    @Test
    @WithTSolveUser
    void refusesTheJiraProjectListToAnEmployee_AC_010_3() throws Exception {
        assertNoFieldProblem(mvc.perform(get("/api/v1/projects/jira-projects")), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void answersTheJiraProjectsWithTheirLinkState_AC_012_1() throws Exception {
        when(service.listJiraProjects())
                .thenReturn(new JiraProjectListResponse(List.of(
                        new JiraProjectResponse("HR", "People", JiraProjectLink.AVAILABLE),
                        new JiraProjectResponse("OPS", "Operations", JiraProjectLink.LINKED))));
        mvc.perform(get("/api/v1/projects/jira-projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projects[0].jiraProjectKey").value("HR"))
                .andExpect(jsonPath("$.projects[0].name").value("People"))
                .andExpect(jsonPath("$.projects[0].link").value("AVAILABLE"))
                .andExpect(jsonPath("$.projects[1].link").value("LINKED"));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersTheJiraProjectListUnavailable_AC_012_4() throws Exception {
        when(service.listJiraProjects()).thenThrow(new ProjectTrackerUnavailableException());
        assertNoFieldProblem(mvc.perform(get("/api/v1/projects/jira-projects")), 503, "MSG06");
    }

    @Test
    void refusesAnonymous_AC_010_2() throws Exception {
        assertNoFieldProblem(perform(VALID), 401, "MSG07");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void refusesEmployeeWithValidBody_AC_010_3() throws Exception {
        assertNoFieldProblem(perform(VALID), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesAdminWithValidBody_AC_010_3() throws Exception {
        assertNoFieldProblem(perform(VALID), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void validatesEmployeeBodyBeforeMethodAccess_AC_004_2() throws Exception {
        assertKeyError(perform("{}"), "MSG01", Map.of("field_name", "jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void validatesAdminBodyBeforeMethodAccess_AC_004_2() throws Exception {
        assertKeyError(perform("{}"), "MSG01", Map.of("field_name", "jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersUnreachableProjectConflict_AC_004_15() throws Exception {
        when(service.testConnection(any()))
                .thenThrow(new BusinessRuleException("MSG48", Map.of("tracker_name", "Jira")));
        perform(VALID)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("MSG48"))
                .andExpect(jsonPath("$.params").value(new LinkedHashMap<>(Map.of("tracker_name", "Jira"))))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersLinkedProjectConflictEnvelope_AC_004_5() throws Exception {
        Map<String, Object> params = Map.of("tracker_name", "Jira", "department_name", "IT Operations");
        when(service.testConnection(any())).thenThrow(new BusinessRuleException("MSG49", params, "jiraProjectKey"));
        perform(VALID)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("MSG49"))
                .andExpect(jsonPath("$.params").value(new LinkedHashMap<>(params)))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("jiraProjectKey"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG49"))
                .andExpect(jsonPath("$.fieldErrors[0].params").value(new LinkedHashMap<>(params)));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersTrackerUnavailable_AC_004_16() throws Exception {
        when(service.testConnection(any())).thenThrow(new ProjectTrackerUnavailableException());
        assertNoFieldProblem(perform(VALID), 503, "MSG06");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersIneligibleCaller_AC_010_4() throws Exception {
        when(service.testConnection(any())).thenThrow(new ProjectAccessDeniedException());
        assertNoFieldProblem(perform(VALID), 403, "MSG08");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersUnboundWorkspace_AC_010_5() throws Exception {
        when(service.testConnection(any())).thenThrow(new IllegalStateException("no Workspace is bound"));
        assertNoFieldProblem(perform(VALID), 500, "MSG06");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsNewProjectExampleWithoutProjectId_AC_004_9_AC_004_10() throws Exception {
        when(service.testConnection(any())).thenReturn(newResponse());
        perform(VALID)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"jiraProjectKey":"OPS","statuses":[
                          {"id":"10000","name":"To Do","done":false},
                          {"id":"10002","name":"Done","done":true}],
                         "reconnect":false,"doneStatusIds":["10002"],"reviewRange":3}
                        """, true))
                .andExpect(jsonPath("$.projectId").doesNotHaveJsonPath());
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsReconnectWithExistingId_AC_004_9_AC_004_11() throws Exception {
        var statuses =
                List.of(new TrackerStatus("10001", "In Review", false), new TrackerStatus("10002", "Done", true));
        when(service.testConnection(any()))
                .thenReturn(new ProjectConnectionTestResponse("OLD", statuses, true, PROJECT, List.of("10001"), 5));
        perform(keyBody("OLD"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .json(
                                mapper.writeValueAsString(Map.of(
                                        "jiraProjectKey",
                                        "OLD",
                                        "statuses",
                                        statuses,
                                        "reconnect",
                                        true,
                                        "projectId",
                                        PROJECT.toString(),
                                        "doneStatusIds",
                                        List.of("10001"),
                                        "reviewRange",
                                        5)),
                                true))
                .andExpect(jsonPath("$.reconnect").value(true))
                .andExpect(jsonPath("$.projectId").value(PROJECT.toString()));
    }

    private ResultActions perform(String body) throws Exception {
        return mvc.perform(
                post(PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String keyBody(String key) throws Exception {
        return mapper.writeValueAsString(Map.of("jiraProjectKey", key));
    }

    private void assertKeyError(ResultActions result, String code, Map<String, Object> params) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.params").value(new LinkedHashMap<>(params)))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("jiraProjectKey"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code))
                .andExpect(jsonPath("$.fieldErrors[0].params").value(new LinkedHashMap<>(params)));
    }

    private void assertNoFieldProblem(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.params").isMap())
                .andExpect(jsonPath("$.params").isEmpty())
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    private ProjectConnectionTestResponse newResponse() {
        return new ProjectConnectionTestResponse("OPS", STATUSES, false, null, List.of("10002"), 3);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"missing", "", "   ", "                     "})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesBlankCreateKey_AC_005_1(String key) throws Exception {
        var body = createBody();
        if ("missing".equals(key)) {
            body.remove("jiraProjectKey");
        } else {
            body.put("jiraProjectKey", key);
        }
        assertCreateField(
                createRequest(mapper.writeValueAsString(body)),
                400,
                "MSG01",
                "jiraProjectKey",
                Map.of("field_name", "jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "AAAAAAAAAAAAAAAAAAAAA",
                "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00"
            })
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesLongCreateKey_AC_005_1(String key) throws Exception {
        var body = createBody();
        body.put("jiraProjectKey", key);
        assertCreateField(
                createRequest(mapper.writeValueAsString(body)),
                400,
                "MSG02",
                "jiraProjectKey",
                Map.of("field_name", "jiraProjectKey", "max_length", 20));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "null", "empty"})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void requiresCreateDoneStatuses_AC_005_4(String variant) throws Exception {
        var body = createBody();
        switch (variant) {
            case "missing" -> body.remove("doneStatusIds");
            case "null" -> body.put("doneStatusIds", null);
            case "empty" -> body.put("doneStatusIds", List.of());
            default -> throw new AssertionError(variant);
        }
        assertCreateField(
                createRequest(mapper.writeValueAsString(body)),
                400,
                "MSG01",
                "doneStatusIds",
                Map.of("field_name", "doneStatusIds"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void requiresCreateReviewRange_AC_005_6(boolean missing) throws Exception {
        var body = createBody();
        if (missing) {
            body.remove("reviewRange");
        } else {
            body.put("reviewRange", null);
        }
        assertCreateField(
                createRequest(mapper.writeValueAsString(body)),
                400,
                "MSG01",
                "reviewRange",
                Map.of("field_name", "reviewRange"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{",
                "[",
                "{\"jiraProjectKey\":\"OPS\",\"doneStatusIds\":\"10002\",\"reviewRange\":3}",
                "{\"jiraProjectKey\":\"OPS\",\"doneStatusIds\":{},\"reviewRange\":3}",
                "{\"jiraProjectKey\":\"OPS\",\"doneStatusIds\":5,\"reviewRange\":3}",
                "{\"jiraProjectKey\":\"OPS\",\"doneStatusIds\":[\"10002\"],\"reviewRange\":\"abc\"}",
                "{\"jiraProjectKey\":\"OPS\",\"doneStatusIds\":[\"10002\"],\"reviewRange\":{}}"
            })
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void refusesUnreadableCreateBody_AC_005_16(String body) throws Exception {
        assertNoFieldProblem(createRequest(body), 400, "MSG06");
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.5", "2147483648", "0", "-1", "\"3\""})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void passesCreateNumbersWithoutTruncation_AC_005_7_AC_005_16(String number) throws Exception {
        when(service.create(any())).thenReturn(new ProjectSaveResult(savedProject(), true));
        createRequest("{\"jiraProjectKey\":\"OPS\",\"doneStatusIds\":[\"10002\"],\"reviewRange\":" + number + "}")
                .andExpect(status().isCreated());
        verify(service)
                .create(new CreateProjectRequest("OPS", List.of("10002"), new BigDecimal(number.replace("\"", ""))));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersCreateRangeFieldError_AC_005_7() throws Exception {
        when(service.create(any()))
                .thenThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG44", Map.of(), "reviewRange"));
        assertCreateField(createRequest(validCreate()), 400, "MSG44", "reviewRange", Map.of());
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersCreateSelectionFieldError_AC_005_5() throws Exception {
        Map<String, Object> params = Map.of("field_name", "doneStatusIds");
        when(service.create(any()))
                .thenThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG01", params, "doneStatusIds"));
        assertCreateField(createRequest(validCreate()), 400, "MSG01", "doneStatusIds", params);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersCreateTrackerConflict_AC_005_3() throws Exception {
        when(service.create(any())).thenThrow(new BusinessRuleException("MSG48", Map.of("tracker_name", "Jira")));
        createRequest(validCreate())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("MSG48"))
                .andExpect(jsonPath("$.params").value(new LinkedHashMap<>(Map.of("tracker_name", "Jira"))))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersCreateTrackerUnavailable_AC_005_3() throws Exception {
        when(service.create(any())).thenThrow(new ProjectTrackerUnavailableException());
        assertNoFieldProblem(createRequest(validCreate()), 503, "MSG06");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersCreateLostInsertEnvelope_AC_005_11_AC_006_7_AC_006_8() throws Exception {
        Map<String, Object> params = Map.of("tracker_name", "Jira", "department_name", "IT Operations");
        when(service.create(any())).thenThrow(new BusinessRuleException("MSG49", params, "jiraProjectKey"));
        assertCreateField(createRequest(validCreate()), 409, "MSG49", "jiraProjectKey", params)
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersCreateWriteFailure_AC_005_12_AC_006_9(boolean integrity) throws Exception {
        RuntimeException failure =
                integrity ? new DataIntegrityViolationException("membership") : new IllegalStateException("audit");
        when(service.create(any())).thenThrow(failure);
        assertNoFieldProblem(createRequest(validCreate()), 500, "MSG06");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void returnsOnlyCreatedProject_AC_005_13() throws Exception {
        when(service.create(any())).thenReturn(new ProjectSaveResult(savedProject(), true));
        assertSavedBody(createRequest(validCreate()).andExpect(status().isCreated()));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void answers200WithTheReconnectedProject_AC_006_6() throws Exception {
        when(service.create(any())).thenReturn(new ProjectSaveResult(savedProject(), false));
        assertSavedBody(createRequest(validCreate()).andExpect(status().isOk()));
    }

    @Test
    void declaresCreateProjectManagerAccess_AC_010_1() throws Exception {
        Method method = ProjectController.class.getMethod("create", CreateProjectRequest.class);
        PreAuthorize access = method.getAnnotation(PreAuthorize.class);
        assertThat(access).isNotNull();
        assertThat(access.value()).contains(Roles.PROJECT_MANAGER).isEqualTo("hasRole('PROJECT_MANAGER')");
    }

    @Test
    void refusesAnonymousCreate_AC_010_2() throws Exception {
        assertNoFieldProblem(createRequest(validCreate()), 401, "MSG07");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void refusesEmployeeCreate_AC_010_3() throws Exception {
        assertNoFieldProblem(createRequest(validCreate()), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void refusesAdminCreate_AC_010_3() throws Exception {
        assertNoFieldProblem(createRequest(validCreate()), 403, "MSG08");
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void validatesEmployeeCreateBeforeMethodSecurity_AC_005_1() throws Exception {
        var body = createBody();
        body.remove("jiraProjectKey");
        assertCreateField(
                createRequest(mapper.writeValueAsString(body)),
                400,
                "MSG01",
                "jiraProjectKey",
                Map.of("field_name", "jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void validatesAdminCreateBeforeMethodSecurity_AC_005_1() throws Exception {
        var body = createBody();
        body.remove("jiraProjectKey");
        assertCreateField(
                createRequest(mapper.writeValueAsString(body)),
                400,
                "MSG01",
                "jiraProjectKey",
                Map.of("field_name", "jiraProjectKey"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersIneligibleCreateCaller_AC_010_4() throws Exception {
        when(service.create(any())).thenThrow(new ProjectAccessDeniedException());
        assertNoFieldProblem(createRequest(validCreate()), 403, "MSG08");
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void rendersUnboundCreateWorkspace_AC_010_5() throws Exception {
        when(service.create(any())).thenThrow(new IllegalStateException("no Workspace is bound"));
        assertNoFieldProblem(createRequest(validCreate()), 500, "MSG06");
    }

    private ResultActions createRequest(String body) throws Exception {
        return mvc.perform(post("/api/v1/projects")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private LinkedHashMap<String, Object> createBody() {
        return new LinkedHashMap<>(
                Map.of("jiraProjectKey", "OPS", "doneStatusIds", List.of("10002"), "reviewRange", 3));
    }

    private String validCreate() throws Exception {
        return mapper.writeValueAsString(createBody());
    }

    private ProjectResponse savedProject() {
        return new ProjectResponse(PROJECT, new UUID(127, 1), "OPS", List.of("10002"), 3, "ACTIVE");
    }

    private void assertSavedBody(ResultActions result) throws Exception {
        result.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content()
                        .json(
                                mapper.writeValueAsString(Map.of(
                                        "projectId",
                                        PROJECT.toString(),
                                        "departmentId",
                                        new UUID(127, 1).toString(),
                                        "jiraProjectKey",
                                        "OPS",
                                        "doneStatusIds",
                                        List.of("10002"),
                                        "reviewRange",
                                        3,
                                        "status",
                                        "ACTIVE")),
                                true))
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    private ResultActions assertCreateField(
            ResultActions result, int httpStatus, String code, String field, Map<String, Object> params)
            throws Exception {
        result.andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.status").value(httpStatus))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code));
        if (params.isEmpty()) {
            result.andExpect(jsonPath("$.params").isMap())
                    .andExpect(jsonPath("$.params").isEmpty())
                    .andExpect(jsonPath("$.fieldErrors[0].params").isMap())
                    .andExpect(jsonPath("$.fieldErrors[0].params").isEmpty());
        } else {
            result.andExpect(jsonPath("$.params").value(new LinkedHashMap<>(params)))
                    .andExpect(jsonPath("$.fieldErrors[0].params").value(new LinkedHashMap<>(params)));
        }
        return result;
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
