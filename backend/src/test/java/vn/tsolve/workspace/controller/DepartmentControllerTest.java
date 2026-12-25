package vn.tsolve.workspace.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.workspace.dto.CreateDepartmentRequest;
import vn.tsolve.workspace.dto.DepartmentDetailResponse;
import vn.tsolve.workspace.dto.DepartmentProjectOptionResponse;
import vn.tsolve.workspace.dto.DepartmentSummaryResponse;
import vn.tsolve.workspace.dto.UpdateDepartmentRequest;
import vn.tsolve.workspace.service.DepartmentService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = DepartmentController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class DepartmentControllerTest {
    private static final String FIFTY_ONE_EM_SPACES = "{\"name\":\""
            + "\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003"
            + "\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003"
            + "\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003"
            + "\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003\\u2003"
            + "\"}";
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-0000000000d1");
    private static final String PATH = "/api/v1/departments/" + ID;
    private static final UUID OPS = UUID.fromString("00000000-0000-4000-8000-0000000000e1");
    private static final UUID SUP = UUID.fromString("00000000-0000-4000-8000-0000000000e2");
    private static final List<String> BLANK_NAME_BODIES = List.of(
            "{}",
            "{\"name\":null}",
            "{\"name\":\"\"}",
            "{\"name\":\"   \"}",
            "{\"name\":\"                                                   \"}",
            "{\"name\":\"\\u3000\"}",
            "{\"name\":\"\\u2003\"}",
            FIFTY_ONE_EM_SPACES);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private DepartmentService service;

    private static MockHttpServletRequestBuilder create(String body) {
        return post("/api/v1/departments")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder rename(String path, String body) {
        return put(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static DepartmentDetailResponse detail(String name) {
        return new DepartmentDetailResponse(ID, name, null, List.of(), 0);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void createsWithFiftyCharacterName_AC_001_1() throws Exception {
        String name = "a".repeat(50);
        UUID id = UUID.randomUUID();
        when(service.create(new CreateDepartmentRequest(name))).thenReturn(new DepartmentRefResponse(id, name));
        mvc.perform(create("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.departmentId").value(id.toString()))
                .andExpect(jsonPath("$.name").value(name));
        verify(service).create(new CreateDepartmentRequest(name));
    }

    static Stream<MockHttpServletRequestBuilder> blankNameRequests() {
        return Stream.concat(
                Stream.concat(
                        BLANK_NAME_BODIES.stream().map(DepartmentControllerTest::create),
                        BLANK_NAME_BODIES.stream().map(body -> rename(PATH, body))),
                Stream.of(rename(PATH, "{\"name\":\" \",\"defaultProjectId\":\"" + OPS + "\"}")));
    }

    @ParameterizedTest
    @MethodSource("blankNameRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    void rejectsMissingOrBlankName_AC_001_5_AC_001_6_AC_003_8_AC_012_14(MockHttpServletRequestBuilder request)
            throws Exception {
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"))
                .andExpect(jsonPath("$.params.field_name").value("name"));
        verifyNoInteractions(service);
    }

    static Stream<MockHttpServletRequestBuilder> tooLongNameRequests() {
        String body = "{\"name\":\"" + "a".repeat(51) + "\"}";
        return Stream.of(create(body), rename(PATH, body));
    }

    @ParameterizedTest
    @MethodSource("tooLongNameRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    void rejectsFiftyOneNonBlankCharacters_AC_001_6_AC_003_9(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"))
                .andExpect(jsonPath("$.params.max_length").value(50))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
        verifyNoInteractions(service);
    }

    static Stream<MockHttpServletRequestBuilder> protectedRequests() {
        return Stream.of(
                create("{\"name\":\"IT Support\"}"),
                get(PATH),
                rename(PATH, "{\"name\":\"IT Support\"}"),
                rename(PATH, "{\"name\":\"IT\",\"defaultProjectId\":\"" + OPS + "\"}"));
    }

    @ParameterizedTest
    @MethodSource("protectedRequests")
    @WithTSolveUser
    void rejectsNonAdmin_AC_001_12_AC_003_18_AC_012_14(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @MethodSource("protectedRequests")
    void rejectsAnonymous_AC_001_13_AC_003_19_AC_012_14(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(service);
    }

    static Stream<Arguments> unexpectedFailureRequests() {
        return Stream.of(
                Arguments.of(
                        (Consumer<DepartmentService>)
                                svc -> when(svc.create(any())).thenThrow(new RuntimeException()),
                        create("{\"name\":\"IT Support\"}")),
                Arguments.of(
                        (Consumer<DepartmentService>)
                                svc -> when(svc.update(any(), any())).thenThrow(new IllegalStateException("no Space")),
                        rename(PATH, "{\"name\":\"HR\"}")));
    }

    @ParameterizedTest
    @MethodSource("unexpectedFailureRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersUnexpectedFailure_AC_001_11_AC_003_17(
            Consumer<DepartmentService> stub, MockHttpServletRequestBuilder request) throws Exception {
        stub.accept(service);
        mvc.perform(request)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void readsDepartmentWithoutDefaultProject_AC_003_1_AC_012_1() throws Exception {
        when(service.get(ID)).thenReturn(detail("IT"));
        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentId").value(ID.toString()))
                .andExpect(jsonPath("$.name").value("IT"))
                .andExpect(jsonPath("$.defaultProject").isEmpty())
                .andExpect(jsonPath("$.projects").isEmpty());
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void readsDefaultProjectProjectsAndCount_AC_012_1_AC_019_1() throws Exception {
        var ops = new DepartmentProjectOptionResponse(OPS, "OPS");
        when(service.get(ID))
                .thenReturn(new DepartmentDetailResponse(
                        ID, "IT", ops, List.of(ops, new DepartmentProjectOptionResponse(SUP, "SUP")), 3));
        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentId").value(ID.toString()))
                .andExpect(jsonPath("$.name").value("IT"))
                .andExpect(jsonPath("$.defaultProject.projectId").value(OPS.toString()))
                .andExpect(jsonPath("$.defaultProject.jiraProjectKey").value("OPS"))
                .andExpect(jsonPath("$.projects[1].projectId").value(SUP.toString()))
                .andExpect(jsonPath("$.projects[1].jiraProjectKey").value("SUP"))
                .andExpect(jsonPath("$.projectCount").value(3));
    }

    static Stream<Arguments> validUpdateRequests() {
        String maxName = "a".repeat(50);
        return Stream.of(
                Arguments.of("{\"name\":\"" + maxName + "\"}", new UpdateDepartmentRequest(maxName, null)),
                Arguments.of(
                        "{\"name\":\"IT\",\"defaultProjectId\":\"" + OPS + "\"}",
                        new UpdateDepartmentRequest("IT", OPS)),
                Arguments.of("{\"name\":\"IT\",\"defaultProjectId\":null}", new UpdateDepartmentRequest("IT", null)),
                Arguments.of("{\"name\":\"IT\"}", new UpdateDepartmentRequest("IT", null)));
    }

    @ParameterizedTest
    @MethodSource("validUpdateRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    void updatesDepartment_AC_003_3_AC_012_4_AC_012_6(String body, UpdateDepartmentRequest expected) throws Exception {
        when(service.update(ID, expected)).thenReturn(detail(expected.name()));
        mvc.perform(rename(PATH, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentId").value(ID.toString()))
                .andExpect(jsonPath("$.name").value(expected.name()));
        verify(service).update(ID, expected);
    }

    static Stream<Arguments> projectErrors() {
        return Stream.of(
                Arguments.of(
                        "MSG04", Map.of(), jsonPath("$.fieldErrors[0].params").isEmpty()),
                Arguments.of(
                        "MSG156",
                        Map.of("tracker_name", "Jira"),
                        jsonPath("$.params.tracker_name").value("Jira")),
                Arguments.of(
                        "MSG157",
                        Map.of("project_name", "OPS"),
                        jsonPath("$.params.project_name").value("OPS")));
    }

    @ParameterizedTest
    @MethodSource("projectErrors")
    @WithTSolveUser(roles = Role.ADMIN)
    void rendersProjectErrorsOnTheField_AC_012_5_AC_012_8_AC_012_9(
            String code, Map<String, Object> params, ResultMatcher paramCheck) throws Exception {
        when(service.update(any(), any()))
                .thenThrow(new FieldMessageCodeException(HttpStatus.BAD_REQUEST, code, params, "defaultProjectId"));
        mvc.perform(rename(PATH, "{\"name\":\"IT\",\"defaultProjectId\":\"" + OPS + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("defaultProjectId"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code))
                .andExpect(paramCheck);
    }

    static Stream<MockHttpServletRequestBuilder> malformedIdRequests() {
        List<String> ids =
                List.of("abc", "12345678-1234-1234-1234-12345678901", "00000000-0000-4000-8000-0000000000d1x");
        return ids.stream()
                .flatMap(id -> Stream.of(
                        get("/api/v1/departments/" + id), rename("/api/v1/departments/" + id, "{\"name\":\"IT\"}")));
    }

    @ParameterizedTest
    @MethodSource("malformedIdRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    void answersNotFoundForMalformedId_AC_003_2(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verifyNoInteractions(service);
    }

    static Stream<Arguments> missingDepartmentRequests() {
        return Stream.of(
                Arguments.of(
                        (Consumer<DepartmentService>)
                                svc -> when(svc.get(ID)).thenThrow(new NotFoundException("MSG04", Map.of())),
                        get(PATH)),
                Arguments.of(
                        (Consumer<DepartmentService>) svc ->
                                when(svc.update(any(), any())).thenThrow(new NotFoundException("MSG04", Map.of())),
                        rename(PATH, "{\"name\":\"IT\"}")));
    }

    @ParameterizedTest
    @MethodSource("missingDepartmentRequests")
    @WithTSolveUser(roles = Role.ADMIN)
    void answersNotFoundWhenServiceFindsNone_AC_003_2(
            Consumer<DepartmentService> stub, MockHttpServletRequestBuilder request) throws Exception {
        stub.accept(service);
        mvc.perform(request)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void answersConflictOnTakenName_AC_003_10() throws Exception {
        when(service.update(any(), any())).thenThrow(new BusinessRuleException("MSG43", Map.of(), "name"));
        mvc.perform(rename(PATH, "{\"name\":\"HR\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG43"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void deletesWithNoContent_AC_019_2() throws Exception {
        mvc.perform(delete(PATH).with(csrf())).andExpect(status().isNoContent());
        verify(service).delete(ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678-1234-1234-1234-12345678901"})
    @WithTSolveUser(roles = Role.ADMIN)
    void answersNotFoundForMalformedDeleteId_AC_019_10(String id) throws Exception {
        mvc.perform(delete("/api/v1/departments/" + id).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void rejectsNonAdminDelete_AC_019_13() throws Exception {
        mvc.perform(delete(PATH).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsAnonymousDelete_AC_019_14() throws Exception {
        mvc.perform(delete(PATH).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void listsDepartmentsWithIncludeDeleted_AC_019_16() throws Exception {
        when(service.list(true)).thenReturn(List.of(new DepartmentSummaryResponse(ID, "IT", "DELETED")));
        when(service.list(false)).thenReturn(List.of());
        mvc.perform(get("/api/v1/departments").param("includeDeleted", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].departmentId").value(ID.toString()))
                .andExpect(jsonPath("$[0].status").value("DELETED"));
        mvc.perform(get("/api/v1/departments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(service).list(false);
    }

    @Test
    @WithTSolveUser
    void rejectsNonAdminList_AC_019_17() throws Exception {
        mvc.perform(get("/api/v1/departments"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsAnonymousList_AC_019_17() throws Exception {
        mvc.perform(get("/api/v1/departments"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void restoresWithDepartment_AC_021_1() throws Exception {
        when(service.restore(ID)).thenReturn(new DepartmentRefResponse(ID, "IT"));
        mvc.perform(post(PATH + "/restore").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentId").value(ID.toString()))
                .andExpect(jsonPath("$.name").value("IT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678-1234-1234-1234-12345678901"})
    @WithTSolveUser(roles = Role.ADMIN)
    void answersNotFoundForMalformedRestoreId_AC_021_6(String id) throws Exception {
        mvc.perform(post("/api/v1/departments/" + id + "/restore").with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser
    void rejectsNonAdminRestore_AC_021_9() throws Exception {
        mvc.perform(post(PATH + "/restore").with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsAnonymousRestore_AC_021_10() throws Exception {
        mvc.perform(post(PATH + "/restore").with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(service);
    }
}
