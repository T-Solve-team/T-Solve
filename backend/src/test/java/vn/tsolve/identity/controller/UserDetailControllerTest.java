package vn.tsolve.identity.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.dto.UserDetailResponse;
import vn.tsolve.identity.dto.UserHandoverOptionsResponse;
import vn.tsolve.identity.service.UserDetailService;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.identity.service.UserRoleUpdateService;
import vn.tsolve.identity.service.UserStatusUpdateService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(
                        type = FilterType.ASSIGNABLE_TYPE,
                        classes = {UserDetailController.class, UserListController.class}))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class UserDetailControllerTest {
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final String PATH = "/api/v1/users/" + USER;

    @Autowired
    private MockMvc mvc;

    @MockBean
    private UserDetailService detailService;

    @MockBean
    private UserRoleUpdateService updateService;

    @MockBean
    private UserStatusUpdateService statusService;

    @MockBean
    private UserListService listService;

    private static MockHttpServletRequestBuilder request(String method, String suffix) {
        return "PUT".equals(method)
                ? put(PATH + suffix)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                : get(PATH + suffix);
    }

    private static UserDetailResponse detailResponse(AccountStatus status, DeactivationReason reason) {
        return UserDetailResponse.from(
                new UserAccountResponse(
                        USER,
                        "Target",
                        "target@example.test",
                        List.of(Role.EMPLOYEE),
                        null,
                        status,
                        null,
                        AccountSource.T_SOLVE,
                        reason,
                        false,
                        false),
                false,
                List.of(),
                List.of(),
                List.of());
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @CsvSource({"GET, ''", "GET, /handover-options", "PUT, ''", "PUT, /status"})
    void rejectsAnonymous_AC_006_11_AC_007_11(String method, String suffix) throws Exception {
        mvc.perform(request(method, suffix))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(detailService, updateService, statusService);
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @CsvSource({"GET, ''", "GET, /handover-options", "PUT, ''", "PUT, /status"})
    @WithTSolveUser
    void rejectsNonAdmin_AC_006_11_AC_007_11(String method, String suffix) throws Exception {
        mvc.perform(request(method, suffix))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(detailService, updateService, statusService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "123", "creation-options", "00000000-0000-0000-0000-00000000001z"})
    @WithTSolveUser(roles = Role.ADMIN)
    void rejectsNonUuidBeforeService_AC_006_11_AC_007_11(String id) throws Exception {
        mvc.perform(get("/api/v1/users/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        mvc.perform(get("/api/v1/users/" + id + "/handover-options"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        mvc.perform(put("/api/v1/users/" + id)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        mvc.perform(put("/api/v1/users/" + id + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verifyNoInteractions(detailService, updateService, statusService);
    }

    static Stream<Arguments> delegations() {
        var mapper = new ObjectMapper();
        var roles = mapper.valueToTree(Map.of("roles", List.of()));
        var deactivated = mapper.valueToTree(Map.of("status", "DEACTIVATED"));
        return Stream.of(
                delegation(
                        "detail",
                        get(PATH),
                        "ACTIVE",
                        test -> when(test.detailService.getDetail(eq(USER), any()))
                                .thenReturn(detailResponse(AccountStatus.ACTIVE, null)),
                        test -> verify(test.detailService).getDetail(eq(USER), any())),
                delegation(
                        "update",
                        put(PATH)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"roles\":[]}"),
                        "ACTIVE",
                        test -> when(test.updateService.update(eq(USER), any(), any()))
                                .thenReturn(detailResponse(AccountStatus.ACTIVE, null)),
                        test -> verify(test.updateService).update(eq(USER), eq(roles), any())),
                delegation(
                        "status",
                        put(PATH + "/status")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"DEACTIVATED\"}"),
                        "DEACTIVATED",
                        test -> when(test.statusService.update(eq(USER), any(), any()))
                                .thenReturn(detailResponse(AccountStatus.DEACTIVATED, DeactivationReason.ADMIN)),
                        test -> verify(test.statusService).update(eq(USER), eq(deactivated), any())));
    }

    private static Arguments delegation(
            String name,
            MockHttpServletRequestBuilder request,
            String status,
            Consumer<UserDetailControllerTest> stub,
            Consumer<UserDetailControllerTest> verified) {
        return Arguments.of(name, request, status, stub, verified);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("delegations")
    @WithTSolveUser(roles = Role.ADMIN)
    void delegatesDetailUpdateAndStatus_AC_006_11_AC_007_11_AC_007_12(
            String name,
            MockHttpServletRequestBuilder request,
            String expectedStatus,
            Consumer<UserDetailControllerTest> stub,
            Consumer<UserDetailControllerTest> verified)
            throws Exception {
        stub.accept(this);
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(USER.toString()))
                .andExpect(jsonPath("$.status").value(expectedStatus));
        verified.accept(this);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void passesAnAbsentStatusBodyToTheServiceAsNull_AC_006_12() throws Exception {
        when(statusService.update(eq(USER), any(), any())).thenThrow(new NotFoundException("MSG04", Map.of()));
        mvc.perform(put(PATH + "/status").with(csrf()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verify(statusService).update(eq(USER), eq(null), any());
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void mapsUnknownAccount_AC_007_11() throws Exception {
        when(detailService.getDetail(eq(USER), any())).thenThrow(new NotFoundException("MSG04", Map.of()));
        mvc.perform(get(PATH))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void checksTargetBeforeNullOrMissingUpdateBody_AC_007_20() throws Exception {
        when(updateService.update(eq(USER), any(), any())).thenThrow(new NotFoundException("MSG04", Map.of()));
        mvc.perform(put(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("null"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        mvc.perform(put(PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        verify(updateService, times(2)).update(eq(USER), any(), any());
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void routesUuidHandoverOptionsUnambiguously_AC_007_9() throws Exception {
        when(detailService.getHandoverOptions(eq(USER), any()))
                .thenReturn(new UserHandoverOptionsResponse(List.of(), List.of()));
        mvc.perform(get(PATH + "/handover-options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projects").isEmpty())
                .andExpect(jsonPath("$.spaces").isEmpty());
        verify(detailService).getHandoverOptions(eq(USER), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "null", "42", "\"text\""})
    @WithTSolveUser(roles = Role.ADMIN)
    void passesLenientBodyForServiceShapeChecks_AC_007_12(String body) throws Exception {
        when(updateService.update(eq(USER), any(), any()))
                .thenThrow(new MessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of()) {});
        mvc.perform(put(PATH)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verify(updateService).update(eq(USER), any(), any());
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void keepsDepartmentsOnListController_AC_007_11() throws Exception {
        when(listService.departments()).thenReturn(List.of());
        mvc.perform(get("/api/v1/users/departments")).andExpect(status().isOk());
        verify(listService).departments();
        verifyNoInteractions(detailService, updateService);
    }
}
