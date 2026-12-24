package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.Placement;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.ticket.service.impl.TicketOpenAccessImpl;

/** Who may open a Ticket: its Solution scope when Published or Needs update, else writer / PM / new-version writer. */
class TicketOpenAccessTest {

    private static final UUID TICKET = new UUID(39, 1);
    private static final UUID PROJECT = new UUID(39, 2);
    private static final UUID DEPARTMENT = new UUID(39, 3);
    private static final UUID CALLER = new UUID(39, 4);

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final ScopeAccessService scopeAccess = mock(ScopeAccessService.class);
    private final ProjectRoles projectRoles = mock(ProjectRoles.class);
    private final TicketOpenAccess access = new TicketOpenAccessImpl(tickets, scopeAccess, projectRoles);

    @ParameterizedTest(name = "AC-008.1 DEPARTMENT {0}: allowed by the Department check")
    @EnumSource(
            value = TicketStatus.class,
            names = {"PUBLISHED", "NEEDS_UPDATE"})
    void departmentScopeAllowedByTheDepartmentCheck_AC_008_1(TicketStatus status) {
        Ticket ticket = ticket(status, SolutionScope.DEPARTMENT, null);
        when(scopeAccess.canAccessDepartment(CALLER, DEPARTMENT)).thenReturn(true);

        assertThat(access.mayOpen(CALLER, ticket)).isTrue();
    }

    @Test
    void departmentScopeRefusedOutsideTheDepartmentEvenToTheWriter_AC_008_1() {
        Ticket ticket = ticket(TicketStatus.PUBLISHED, SolutionScope.DEPARTMENT, CALLER);
        when(scopeAccess.canAccessDepartment(CALLER, DEPARTMENT)).thenReturn(false);

        assertThat(access.mayOpen(CALLER, ticket)).isFalse();
    }

    @Test
    void departmentScopeReadsTheProjectsCurrentDepartment_AC_008_1_D54() {
        UUID movedTo = new UUID(39, 9);
        Ticket ticket = ticket(TicketStatus.PUBLISHED, SolutionScope.DEPARTMENT, null);
        when(tickets.findPlacement(PROJECT)).thenReturn(Optional.of(placement(movedTo, true)));
        when(scopeAccess.canAccessDepartment(CALLER, DEPARTMENT)).thenReturn(true);
        when(scopeAccess.canAccessDepartment(CALLER, movedTo)).thenReturn(false);

        assertThat(access.mayOpen(CALLER, ticket)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"PUBLISHED, true", "NEEDS_UPDATE, false"})
    void companyScopeFollowsTheResolverOrManagerRoleFromAnyDepartment_AC_008_1_AC_008_4(
            TicketStatus status, boolean hasRole) {
        Ticket ticket = ticket(status, SolutionScope.COMPANY, null);
        when(tickets.isActiveResolverOrManager(CALLER)).thenReturn(hasRole);

        assertThat(access.mayOpen(CALLER, ticket)).isEqualTo(hasRole);
        verifyNoInteractions(scopeAccess, projectRoles);
    }

    /** Department access alone opens no Project-scope Ticket. */
    @ParameterizedTest
    @CsvSource({"true, false, true", "false, true, true", "false, false, false"})
    void projectScopeOpensOnlyForAResolverOrManagerOfTheProject_AC_008_1(
            boolean resolver, boolean manager, boolean opens) {
        Ticket ticket = ticket(TicketStatus.PUBLISHED, SolutionScope.PROJECT, null);
        when(projectRoles.isResolver(CALLER, PROJECT)).thenReturn(resolver);
        when(projectRoles.isProjectManager(CALLER, PROJECT)).thenReturn(manager);
        when(scopeAccess.canAccessDepartment(CALLER, DEPARTMENT)).thenReturn(true);

        assertThat(access.mayOpen(CALLER, ticket)).isEqualTo(opens);
        verifyNoInteractions(scopeAccess);
    }

    @ParameterizedTest(name = "AC-008.2 {0}: the writer may open it")
    @EnumSource(
            value = TicketStatus.class,
            names = {"PUBLISHED", "NEEDS_UPDATE"},
            mode = EnumSource.Mode.EXCLUDE)
    void nonPublishedOpensForItsWriter_AC_008_2(TicketStatus status) {
        Ticket ticket = ticket(status, SolutionScope.COMPANY, CALLER);

        assertThat(access.mayOpen(CALLER, ticket)).isTrue();
        verifyNoInteractions(scopeAccess, projectRoles);
    }

    /** The Department and role checks that open a Published Ticket open no other one. */
    @ParameterizedTest
    @CsvSource({"true, false, true", "false, true, true", "false, false, false"})
    void nonPublishedOpensOnlyForItsProjectManagerOrNewVersionWriter_AC_008_2_AC_008_4(
            boolean manager, boolean versionWriter, boolean opens) {
        Ticket ticket = ticket(TicketStatus.UNPUBLISHED, SolutionScope.COMPANY, null);
        when(tickets.isProjectManager(PROJECT, CALLER)).thenReturn(manager);
        when(tickets.isOpenVersionWriter(TICKET, CALLER)).thenReturn(versionWriter);
        when(scopeAccess.canAccessDepartment(CALLER, DEPARTMENT)).thenReturn(true);
        when(tickets.isActiveResolverOrManager(CALLER)).thenReturn(true);

        assertThat(access.mayOpen(CALLER, ticket)).isEqualTo(opens);
    }

    @Test
    void deniesNullAccountOrNullTicketWithoutQuerying_AC_008_4() {
        Ticket ticket = ticket(TicketStatus.PUBLISHED, SolutionScope.COMPANY, CALLER);
        org.mockito.Mockito.clearInvocations(tickets);

        assertThat(access.mayOpen(null, ticket)).isFalse();
        assertThat(access.mayOpen(CALLER, null)).isFalse();
        verifyNoInteractions(tickets, scopeAccess, projectRoles);
    }

    static Stream<Arguments> unusablePlacements() {
        return Stream.of(
                Arguments.of(TicketStatus.DRAFT, Optional.of(placement(DEPARTMENT, false))),
                Arguments.of(TicketStatus.PUBLISHED, Optional.of(placement(DEPARTMENT, false))),
                Arguments.of(TicketStatus.PUBLISHED, Optional.empty()));
    }

    @ParameterizedTest
    @MethodSource("unusablePlacements")
    void anInactiveOrMissingDepartmentOpensForNobody_AC_008_3(TicketStatus status, Optional<Placement> placement) {
        Ticket ticket = ticket(status, SolutionScope.COMPANY, CALLER);
        when(tickets.findPlacement(PROJECT)).thenReturn(placement);
        when(tickets.isActiveResolverOrManager(CALLER)).thenReturn(true);

        assertThat(access.mayOpen(CALLER, ticket)).isFalse();
    }

    private Ticket ticket(TicketStatus status, SolutionScope scope, UUID writerId) {
        Ticket ticket = Ticket.imported(
                "OPEN-39",
                PROJECT,
                TicketSource.SOLUTION_FORM,
                null,
                "Login restored",
                "Description",
                "Writer",
                LocalDate.of(2026, 12, 9),
                new Ticket.Solution("Login failed", "Token", "Refresh token", null, "Users"));
        ReflectionTestUtils.setField(ticket, "id", TICKET);
        ReflectionTestUtils.setField(ticket, "status", status);
        ReflectionTestUtils.setField(ticket, "writerId", writerId);
        ReflectionTestUtils.setField(ticket, "solutionScope", scope);
        when(tickets.findPlacement(PROJECT)).thenReturn(Optional.of(placement(DEPARTMENT, true)));
        return ticket;
    }

    private static Placement placement(UUID departmentId, boolean active) {
        return new SpelAwareProxyProjectionFactory()
                .createProjection(
                        Placement.class,
                        Map.of(
                                "departmentActive",
                                active,
                                "projectPublicId",
                                PROJECT,
                                "projectKey",
                                "OPEN",
                                "departmentId",
                                departmentId,
                                "departmentName",
                                "Support"));
    }
}
