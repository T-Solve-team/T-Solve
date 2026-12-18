package vn.tsolve.search.list.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.search.list.dto.SolutionFilterOptionsResponse;
import vn.tsolve.search.list.dto.TicketListQuery;
import vn.tsolve.search.list.dto.TicketSummaryResponse;
import vn.tsolve.search.list.exception.InvalidListQueryException;
import vn.tsolve.search.list.service.TicketListService;
import vn.tsolve.search.scope.dto.TicketDepartmentRef;
import vn.tsolve.search.scope.dto.TicketProjectRef;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.search.list.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class TicketListControllerTest {
    private static final String PATH = "/api/v1/tickets";
    private static final String FILTER_OPTIONS_PATH = PATH + "/filter-options";
    private static final UUID TICKET = UUID.fromString("70000000-0000-0000-0000-000000000001");
    private static final UUID PROJECT = UUID.fromString("70000000-0000-0000-0000-000000000002");
    private static final UUID DEPARTMENT = UUID.fromString("70000000-0000-0000-0000-000000000003");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TicketListService tickets;

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void returnsPagedPublicIdsAndNullDueDate_AC_006_3_AC_006_5_AC_006_6_AC_006_7() throws Exception {
        TicketSummaryResponse row = new TicketSummaryResponse(
                TICKET,
                "ITSUP-1",
                "VPN problem",
                new TicketProjectRef(PROJECT, "ITSUP"),
                new TicketDepartmentRef(DEPARTMENT, "IT"),
                "CSV",
                "PUBLISHED",
                "DEPARTMENT",
                null,
                0,
                null,
                Instant.parse("2026-11-01T10:00:00Z"));
        when(tickets.list(any(), any())).thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));
        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].ticketId").value(TICKET.toString()))
                .andExpect(jsonPath("$.content[0].project.projectId").value(PROJECT.toString()))
                .andExpect(jsonPath("$.content[0].project.name").value("ITSUP"))
                .andExpect(jsonPath("$.content[0].department.departmentId").value(DEPARTMENT.toString()))
                .andExpect(jsonPath("$.content[0].reviewDueDate").isEmpty())
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    @WithTSolveUser
    void answers401WithoutSessionAnd403ForEmployeeOnBothEndpoints_AC_006_8_AC_013_2() throws Exception {
        for (String path : List.of(PATH, FILTER_OPTIONS_PATH)) {
            mvc.perform(get(path).with(anonymous()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("MSG07"));
            mvc.perform(get(path))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("MSG08"));
        }
        verifyNoInteractions(tickets);
    }

    @Test
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void returnsFilterOptionsWithPublicIdsOrTwoEmptyArrays_AC_013_1_AC_013_3() throws Exception {
        when(tickets.filterOptions(any()))
                .thenReturn(
                        new SolutionFilterOptionsResponse(
                                List.of(new TicketProjectRef(PROJECT, "ITSUP")),
                                List.of(new TicketDepartmentRef(DEPARTMENT, "IT"))),
                        new SolutionFilterOptionsResponse(List.of(), List.of()));

        mvc.perform(get(FILTER_OPTIONS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projects[0].projectId").value(PROJECT.toString()))
                .andExpect(jsonPath("$.projects[0].name").value("ITSUP"))
                .andExpect(jsonPath("$.departments[0].departmentId").value(DEPARTMENT.toString()))
                .andExpect(jsonPath("$.departments[0].name").value("IT"));
        mvc.perform(get(FILTER_OPTIONS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projects").isArray())
                .andExpect(jsonPath("$.projects").isEmpty())
                .andExpect(jsonPath("$.departments").isArray())
                .andExpect(jsonPath("$.departments").isEmpty());

        verify(tickets, times(2))
                .filterOptions(new TSolveUser(
                        UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        "user@example.test",
                        "Test User",
                        Set.of(Role.TICKET_RESOLVER)));
    }

    @ParameterizedTest
    @MethodSource("rejectedRequests")
    @WithTSolveUser(roles = Role.TICKET_RESOLVER)
    void answers400WithTheCodeAndTheFieldError_AC_006_9(
            String parameter, String value, String code, String field, boolean reachesService) throws Exception {
        doThrow(new InvalidListQueryException()).when(tickets).list(any(), any());

        var result = mvc.perform(get(PATH).param(parameter, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
        if (field != null) {
            result.andExpect(jsonPath("$.fieldErrors[0].field").value(field));
        }
        if (reachesService) {
            verify(tickets).list(any(), any());
        } else {
            verify(tickets, never()).list(any(), any());
        }
    }

    private static Stream<Arguments> rejectedRequests() {
        return Stream.of(
                // rejected by the controller, before the service
                Arguments.of("keyword", "x".repeat(101), "MSG02", "keyword", false),
                Arguments.of("page", "ten", "MSG06", null, false),
                // rejected by the service
                Arguments.of("projectId", "invalid", "MSG06", null, true));
    }

    @Test
    @WithTSolveUser(roles = Role.PROJECT_MANAGER)
    void passesOnlyContractFiltersAndSignedInUserAndJoinsRepeatedSort_AC_006_10_BUG_149() throws Exception {
        when(tickets.list(any(), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        mvc.perform(get(PATH)
                        .param("workspaceId", "other-workspace")
                        .param("projectId", PROJECT.toString())
                        .param("source", "CSV")
                        .param("scope", "COMPANY")
                        .param("mine", "false")
                        .param("sort", "title,asc", "updatedAt,desc"))
                .andExpect(status().isOk());
        ArgumentCaptor<TSolveUser> caller = ArgumentCaptor.forClass(TSolveUser.class);
        ArgumentCaptor<TicketListQuery> query = ArgumentCaptor.forClass(TicketListQuery.class);
        verify(tickets).list(caller.capture(), query.capture());
        assertThat(caller.getValue().getName()).isEqualTo("00000000-0000-0000-0000-000000000001");
        assertThat(query.getValue())
                .isEqualTo(new TicketListQuery(
                        null,
                        null,
                        PROJECT.toString(),
                        "CSV",
                        null,
                        "COMPANY",
                        "false",
                        null,
                        null,
                        "title,asc,updatedAt,desc"));
    }
}
