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

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void listsForATicketResolver_AC_024_1() throws Exception {
        given(service.list(any(), eq(false))).willReturn(new MyTicketsResponse(true, false, List.of()));

        mvc.perform(get(LIST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linked").value(true));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void changesTheStatusForAProjectManager_AC_024_6() throws Exception {
        given(service.changeStatus(any(), eq("SUP-7"), eq("31")))
                .willReturn(new ChangedMyTicketStatus(new MyTicketStatus("Closed", "done")));

        mvc.perform(change("{\"transitionId\":\"31\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.name").value("Closed"));
    }

    @Test
    @WithTSolveUser(roles = {Role.EMPLOYEE, Role.KNOWLEDGE_MANAGER, Role.ADMIN})
    void refusesEveryOtherRole_AC_024_4() throws Exception {
        mvc.perform(get(LIST))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(get(TRANSITIONS)).andExpect(status().isForbidden());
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
}
