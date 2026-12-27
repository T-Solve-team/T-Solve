package vn.tsolve.tracker.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.tracker.dto.ChangedMyTicketStatus;
import vn.tsolve.tracker.dto.MyTicketFilters;
import vn.tsolve.tracker.dto.MyTicketStatus;
import vn.tsolve.tracker.dto.MyTicketsResponse;
import vn.tsolve.tracker.exception.MyTicketsException;
import vn.tsolve.tracker.exception.MyTicketsException.Failure;
import vn.tsolve.tracker.service.MyTicketsService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = MyTicketsController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class MyTicketsControllerTest {

    private static final String LIST = "/api/v1/my-tickets";
    private static final String TRANSITIONS = LIST + "/SUP-7/transitions";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private MyTicketsService service;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void listsForATicketResolver_AC_024_1_AC_024_15(boolean hasOpenDraft) throws Exception {
        given(service.list(any(), eq(false), eq(null), eq(List.of()), eq(null)))
                .willReturn(new MyTicketsResponse(
                        true,
                        null,
                        List.of(new MyTicketsResponse.MyTicket(
                                "SUP-7",
                                "https://x.atlassian.net/browse/SUP-7",
                                "VPN",
                                new UUID(24, 2),
                                "Support",
                                null,
                                new MyTicketStatus("Closed", "done"),
                                Instant.EPOCH,
                                hasOpenDraft))));

        mvc.perform(get(LIST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.issues[0].hasOpenDraft").value(hasOpenDraft));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void changesTheStatusForAProjectManager_AC_024_6_AC_024_16(boolean hasOpenDraft) throws Exception {
        given(service.changeStatus(any(), eq("SUP-7"), eq("31")))
                .willReturn(new ChangedMyTicketStatus(new MyTicketStatus("Closed", "done"), hasOpenDraft));

        mvc.perform(change("{\"transitionId\":\"31\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.name").value("Closed"))
                .andExpect(jsonPath("$.hasOpenDraft").value(hasOpenDraft));
    }

    @Test
    @WithTSolveUser(roles = {Role.EMPLOYEE, Role.KNOWLEDGE_MANAGER, Role.ADMIN})
    void refusesEveryOtherRole_AC_024_4() throws Exception {
        mvc.perform(get(LIST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(TRANSITIONS)).andExpect(status().isForbidden());
        mvc.perform(get(LIST + "/filters")).andExpect(status().isForbidden());
        mvc.perform(change("{\"transitionId\":\"31\"}")).andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({
        "NOT_OWN_PROJECT, 403, MSG08",
        "NEEDS_INPUT, 409, MSG_NEW_MT_3",
        "NOT_ASSIGNEE, 409, MSG_NEW_MT_4",
        "REFUSED, 409, MSG_NEW_MT_5",
        "UNAVAILABLE, 503, MSG06"
    })
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void rendersEachFailureWithItsMessage_AC_024_7_AC_024_8_AC_024_9_AC_024_10(
            Failure failure, int httpStatus, String code) throws Exception {
        given(service.changeStatus(any(), any(), any())).willThrow(new MyTicketsException(failure, "SUP-7"));

        mvc.perform(change("{\"transitionId\":\"31\"}"))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void refusesAMalformedKeyOrBody_E134() throws Exception {
        mvc.perform(get(LIST + "/sup 7/transitions")).andExpect(status().isBadRequest());
        mvc.perform(change("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));

        verifyNoInteractions(service);
    }

    private static MockHttpServletRequestBuilder change(String body) {
        return post(TRANSITIONS)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void passesProjectStatusIdsAndTokenToTheService_AC_024_20() throws Exception {
        UUID project = new UUID(24, 2);
        given(service.list(any(), eq(true), eq(project), eq(List.of("1", "2")), eq("next!")))
                .willReturn(new MyTicketsResponse(true, "last", List.of()));

        mvc.perform(get(LIST)
                        .param("includeDone", "true")
                        .param("projectId", project.toString())
                        .param("statusId", "1", "2")
                        .param("pageToken", "next!"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextPageToken").value("last"))
                .andExpect(jsonPath("$.truncated").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource({
        "statusId, abc",
        "statusId, 1'",
        "statusId, -1",
        "statusId, ''",
        "statusId, 12345678901234567890",
        "projectId, unknown"
    })
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void rejectsMalformedFiltersWithoutCallingTheService_E145_AC_024_21(String name, String value) throws Exception {
        mvc.perform(get(LIST).param(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "has space", "line\nbreak", "é"})
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void rejectsMalformedTokens_E145_AC_024_21(String token) throws Exception {
        mvc.perform(get(LIST).param("pageToken", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void rejectsOversizedTokenAndTooManyStatuses_E145_AC_024_21() throws Exception {
        mvc.perform(get(LIST).param("pageToken", "x".repeat(2001)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        mvc.perform(get(LIST)
                        .param(
                                "statusId",
                                java.util.Collections.nCopies(201, "1").toArray(String[]::new)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void acceptsTheParameterLimits_AC_024_21() throws Exception {
        List<String> ids = java.util.Collections.nCopies(200, "1234567890123456789");
        given(service.list(any(), eq(false), eq(null), eq(ids), eq("~".repeat(2000))))
                .willReturn(new MyTicketsResponse(true, null, List.of()));
        mvc.perform(get(LIST).param("statusId", ids.toArray(String[]::new)).param("pageToken", "~".repeat(2000)))
                .andExpect(status().isOk());
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void routesFiltersAsAResource_AC_024_19() throws Exception {
        given(service.filters(any()))
                .willReturn(new MyTicketFilters(List.of(new MyTicketFilters.Project(
                        new UUID(24, 2), "SUP", List.of(new MyTicketFilters.Status("1", "Open"))))));

        mvc.perform(get(LIST + "/filters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projects[0].key").value("SUP"))
                .andExpect(jsonPath("$.projects[0].statuses[0].id").value("1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/my-tickets", "/api/v1/my-tickets/filters"})
    void requiresAuthentication_AC_024_4(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void mapsFilterAndListFailures_AC_024_19_AC_024_21() throws Exception {
        given(service.filters(any())).willThrow(new MyTicketsException(Failure.UNAVAILABLE, null));
        given(service.list(any(), eq(false), any(), eq(List.of()), eq(null)))
                .willThrow(new MyTicketsException(Failure.NOT_OWN_PROJECT, null));
        mvc.perform(get(LIST + "/filters"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MSG06"));
        mvc.perform(get(LIST).param("projectId", new UUID(24, 9).toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }
}
