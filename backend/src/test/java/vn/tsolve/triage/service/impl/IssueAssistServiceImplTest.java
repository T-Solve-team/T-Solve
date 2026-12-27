package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.IssueTimelineEntry;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.service.IssueAssistActions;
import vn.tsolve.tracker.service.IssueOutcomes;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistQuery;
import vn.tsolve.triage.dto.ManagedProject;
import vn.tsolve.triage.dto.OpenableTicket;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.ProjectKey;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.WrongMarkRow;
import vn.tsolve.triage.service.IssueAssistPanel;
import vn.tsolve.triage.service.IssueAssistService;
import vn.tsolve.triage.service.JiraSite;
import vn.tsolve.triage.service.ManagedProjects;
import vn.tsolve.triage.service.ReportedIssues;
import vn.tsolve.triage.service.SourceTicketAccess;
import vn.tsolve.triage.service.WikiDocumentAccess;

@ExtendWith(MockitoExtension.class)
class IssueAssistServiceImplTest {

    private static final UUID ACCOUNT = new UUID(0, 1);
    private static final UUID RESOLVER = new UUID(0, 2);
    private static final UUID PROJECT = new UUID(0, 3);
    private static final UUID OTHER_PROJECT = new UUID(0, 4);
    private static final UUID OPEN_TICKET = new UUID(0, 5);
    private static final UUID RESTRICTED_TICKET = new UUID(0, 6);
    private static final String KEY = "ITSUP-5";
    private static final String DUPLICATE = "ITSUP-2";
    private static final String EMAIL = "viewer@example.test";
    private static final String SITE = "https://example.atlassian.net/";
    private static final Instant CREATED = Instant.parse("2026-12-09T14:00:00Z");
    private static final TSolveUser EMPLOYEE = caller();
    private static final TSolveUser ACTING_RESOLVER = caller(Role.TICKET_RESOLVER);
    private static final IssueAssistQuery DEFAULT_QUERY =
            new IssueAssistQuery(null, null, null, null, null, null, null);

    @Mock
    private SuggestionResultRecordRepository repository;

    @Mock
    private ManagedProjects managed;

    @Mock
    private ProjectMembershipLookup memberships;

    @Mock
    private ProjectRoles roles;

    @Mock
    private AccountDirectory accounts;

    @Mock
    private JiraSite jiraSite;

    @Mock
    private WikiDocumentAccess wiki;

    @Mock
    private SourceTicketAccess tickets;

    @Mock
    private IssueOutcomes outcomes;

    @Mock
    private IssueAssistActions actions;

    @Test
    void employeeListUsesTheAccountEmailAndDefaultPaging_AC_009_1() {
        SuggestionResultRecord row = summaryRow();
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenAnswer(invocation -> {
            Pageable page = invocation.getArgument(1);
            assertThat(page.getPageNumber()).isZero();
            assertThat(page.getPageSize()).isEqualTo(20);
            assertThat(page.getSort().toString()).isEqualTo("createdAt: DESC,jiraIssueKey: ASC");
            return new PageImpl<>(List.of(row), page, 1);
        });
        ReportedIssues reported = email -> {
            assertThat(email).isEqualTo(EMAIL);
            return Set.of(KEY);
        };

        assertThat(service(reported).list(EMPLOYEE, DEFAULT_QUERY).getContent())
                .singleElement()
                .satisfies(summary -> assertThat(summary.issueKey()).isEqualTo(KEY));
        verifyNoInteractions(managed, memberships, roles);
    }

    @Test
    void includesStoredFieldsAndResolvesTheResolverName_AC_009_2() {
        SuggestionResultRecord row = summaryRow();
        when(row.getDuplicateIssueKey()).thenReturn(DUPLICATE);
        when(row.getClassification()).thenReturn("COMPLEX");
        when(row.getComplexReason()).thenReturn("POSSIBLE_DUPLICATE");
        when(row.getConfidence()).thenReturn(new BigDecimal("0.875"));
        when(row.getOutcome()).thenReturn(IssueOutcome.HANDED_TO_PERSON);
        when(row.getResolverId()).thenReturn(RESOLVER);
        when(accounts.findByIds(Set.of(RESOLVER)))
                .thenReturn(Map.of(
                        RESOLVER, new DirectoryAccount(RESOLVER, "resolver@example.test", "Test Resolver", true)));
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));

        var summary = service(email -> Set.of(KEY))
                .list(EMPLOYEE, DEFAULT_QUERY)
                .getContent()
                .getFirst();

        assertThat(summary.issueKey()).isEqualTo(KEY);
        assertThat(summary.jiraIssueUrl()).isEqualTo(SITE + "browse/" + KEY);
        assertThat(summary.project().key()).isEqualTo("IT-HELP");
        assertThat(summary.project().projectId()).isEqualTo(PROJECT.toString());
        assertThat(summary.createdAt()).isEqualTo(CREATED);
        assertThat(summary.classification()).isEqualTo("COMPLEX");
        assertThat(summary.complexReason()).isEqualTo("POSSIBLE_DUPLICATE");
        assertThat(summary.confidence()).isEqualByComparingTo("0.875");
        assertThat(summary.possibleDuplicateKey()).isEqualTo(DUPLICATE);
        assertThat(summary.outcome()).isEqualTo(IssueOutcome.HANDED_TO_PERSON);
        assertThat(summary.resolverName()).isEqualTo("Test Resolver");
    }

    @Test
    void employeeDetailIncludesVisibleSourcesWrongMarksAndTrackerTimeline_AC_009_4_AC_009_5() {
        SuggestionResultRecord row = detailRow();
        when(row.getDuplicateIssueKey()).thenReturn(DUPLICATE);
        when(row.getDuplicateSimilarity()).thenReturn(new BigDecimal("0.940"));
        when(tickets.openable(ACCOUNT, Set.of(OPEN_TICKET, RESTRICTED_TICKET)))
                .thenReturn(List.of(new OpenableTicket(OPEN_TICKET, "VPN ticket")));
        when(wiki.available(ACCOUNT.toString(), List.of("wiki-open", "wiki-restricted")))
                .thenReturn(Set.of("wiki-open"));
        var entry = new IssueTimelineEntry("COMMENTED", CREATED, "T-Solve", null, null, null, null);
        when(outcomes.timeline(KEY)).thenReturn(List.of(entry));
        WrongMarkRow wrongMark = mock(WrongMarkRow.class);
        when(wrongMark.getResolverName()).thenReturn("Test Resolver");
        when(wrongMark.getReason()).thenReturn("OTHER");
        when(wrongMark.getText()).thenReturn("Already tried.");
        when(wrongMark.getMarkedAt()).thenReturn(CREATED);
        when(repository.wrongMarks(KEY)).thenReturn(List.of(wrongMark));

        var detail = service(email -> Set.of(KEY)).detail(EMPLOYEE, KEY);

        assertThat(detail.suggestedSolution()).isEqualTo("Restart the VPN.");
        assertThat(detail.sources())
                .containsExactly(
                        new IssueAssistDetail.Source(
                                "TICKET", OPEN_TICKET.toString(), "VPN ticket", new BigDecimal("0.91")),
                        new IssueAssistDetail.Source("WIKI", "wiki-open", "VPN wiki", new BigDecimal("0.82")));
        assertThat(detail.restrictedSourceCount()).isEqualTo(2);
        assertThat(detail.possibleDuplicate())
                .isEqualTo(new IssueAssistDetail.Duplicate(
                        DUPLICATE, new BigDecimal("0.940"), SITE + "browse/" + DUPLICATE));
        assertThat(detail.wrongMarks())
                .containsExactly(new IssueAssistDetail.WrongMark("Test Resolver", "OTHER", "Already tried.", CREATED));
        assertThat(detail.timeline())
                .containsExactly(new IssueAssistDetail.TimelineEntry("COMMENTED", CREATED, "T-Solve", null));
        assertThat(detail.actions()).isEqualTo(new IssueAssistDetail.Permissions(false, false));
    }

    @Test
    void showsBothResolversOnlyForReassignments_AC_021_3_BUG_677() {
        detailRow("[]");
        when(outcomes.timeline(KEY))
                .thenReturn(List.of(
                        new IssueTimelineEntry("HANDED_OVER", CREATED, "T-Solve", null, "Alice", null, null),
                        new IssueTimelineEntry("REASSIGNED", CREATED, "Minh", null, "Bob", "Alice", null)));

        var detail = service(email -> Set.of(KEY)).detail(EMPLOYEE, KEY);

        assertThat(detail.timeline())
                .extracting("actorName", "previousResolverName", "resolverName")
                .containsExactly(tuple("T-Solve", null, null), tuple("Minh", "Alice", "Bob"));
    }

    @Test
    void hidesTheSolutionBuiltFromARestrictedTicketFromTheReporter_AC_009_12_BUG_486() {
        detailRow();
        when(repository.hasProjectScopeTicket(Set.of(OPEN_TICKET, RESTRICTED_TICKET)))
                .thenReturn(true);

        var detail = service(email -> Set.of(KEY)).detail(EMPLOYEE, KEY);

        assertThat(detail.suggestedSolution()).isNull();
        assertThat(detail.restrictedSourceCount()).isEqualTo(4);
    }

    @Test
    void showsTheRestrictedSolutionToAResolverAndAProjectManagerOfTheProject_AC_009_12() {
        detailRow();
        when(repository.hasProjectScopeTicket(Set.of(OPEN_TICKET, RESTRICTED_TICKET)))
                .thenReturn(true);
        var service = service(email -> Set.of(KEY));

        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);
        assertThat(service.detail(ACTING_RESOLVER, KEY).suggestedSolution()).isEqualTo("Restart the VPN.");

        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(false);
        when(roles.isProjectManager(ACCOUNT, PROJECT)).thenReturn(true);
        assertThat(service.detail(EMPLOYEE, KEY).suggestedSolution()).isEqualTo("Restart the VPN.");
    }

    @Test
    void otherReportersIssueAndMissingResultHaveTheSame404_AC_009_5_E18() {
        assertThatExceptionOfType(NotFoundException.class)
                .isThrownBy(() -> service(email -> Set.of("ITSUP-7")).detail(EMPLOYEE, KEY))
                .matches(error -> "MSG04".equals(error.getCode()));
        assertThatExceptionOfType(NotFoundException.class)
                .isThrownBy(() -> service(email -> Set.of(KEY)).detail(EMPLOYEE, KEY))
                .matches(error -> "MSG04".equals(error.getCode()));
        verifyNoInteractions(outcomes, tickets, wiki);
    }

    @Test
    void AC_012_2_panelUsesTheVisibleRowWithoutASecondLookup_BUG_473() {
        var row = detailRow();
        when(row.getJiraCommentId()).thenReturn("10042");
        var service = service(email -> Set.of(KEY));
        var panel = new IssueAssistPanelImpl(service, service);

        assertThat(panel.detail(KEY, EMPLOYEE).orElseThrow().commentId()).isEqualTo("10042");
        verify(repository, never()).findByJiraIssueKey(KEY);
    }

    @EnableTransactionManagement(proxyTargetClass = true)
    static class Transactions {}

    @ParameterizedTest
    @ValueSource(strings = {"ITSUP-5", "ITSUP-7"})
    void AC_012_2_hiddenOrMissingPanelLookupCommits_BUG_473(String key) throws SQLException {
        var connection = mock(Connection.class);
        var dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        // Only ITSUP-7 is in the reporter's scope. Neither key yields a visible row.
        issueAssistContext()
                .withUserConfiguration(Transactions.class, IssueAssistPanelImpl.class)
                .withBean(SourceTicketAccess.class, () -> tickets)
                .withBean(ReportedIssues.class, () -> email -> Set.of("ITSUP-7"))
                .withBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(dataSource))
                .run(context -> {
                    var panel = context.getBean(IssueAssistPanel.class);
                    assertThat(panel.detail(key, EMPLOYEE)).isEmpty();
                    verify(connection).commit();
                    verifyNoInteractions(outcomes, tickets, wiki);
                });
    }

    @Test
    void noReportedIssuesBeanYieldsNoEmployeeResults_AC_009_1() {
        issueAssistContext().withBean(SourceTicketAccess.class, () -> tickets).run(context -> {
            assertThat(context).doesNotHaveBean(ReportedIssues.class);
            assertThat(context.getBean(IssueAssistService.class).list(EMPLOYEE, DEFAULT_QUERY))
                    .isEmpty();
            verifyNoInteractions(repository);
        });
    }

    @Test
    void usesRegisteredReporterAndTicketAccessBeans_AC_009_1_E20() {
        SuggestionResultRecord row = detailRow();
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row)));
        ReportedIssues reported = email -> Set.of(KEY);
        SourceTicketAccess openable = (accountId, ids) -> List.of(new OpenableTicket(OPEN_TICKET, "VPN ticket"));
        issueAssistContext()
                .withBean(ReportedIssues.class, () -> reported)
                .withBean(SourceTicketAccess.class, () -> openable)
                .run(context -> {
                    var service = context.getBean(IssueAssistService.class);
                    assertThat(service.list(EMPLOYEE, DEFAULT_QUERY)).hasSize(1);
                    assertThat(service.detail(EMPLOYEE, KEY).sources())
                            .extracting(IssueAssistDetail.Source::title)
                            .containsExactly("VPN ticket");
                });
    }

    @Test
    void AC_009_4_AC_012_1_showsOpenableTicketAndCountsRestrictedTicket_BUG_475() {
        var row = detailRow("""
            [{"type":"TICKET","id":"%s","similarity":0.91},
             {"type":"TICKET","id":"%s","title":"Restricted ticket","similarity":0.85}]
            """.formatted(OPEN_TICKET, RESTRICTED_TICKET));
        when(row.getBestTicketId()).thenReturn(OPEN_TICKET);
        var ticketRepository = mock(TicketRepository.class);
        var access = mock(TicketOpenAccess.class);
        var open = mock(Ticket.class);
        var restricted = mock(Ticket.class);
        when(ticketRepository.findForReviewDetail(OPEN_TICKET)).thenReturn(Optional.of(open));
        when(ticketRepository.findForReviewDetail(RESTRICTED_TICKET)).thenReturn(Optional.of(restricted));
        when(access.mayOpen(ACCOUNT, open)).thenReturn(true);
        when(access.mayOpen(ACCOUNT, restricted)).thenReturn(false);
        when(open.getTitle()).thenReturn("VPN ticket");

        issueAssistContext()
                .withUserConfiguration(TicketSources.class, IssueAssistPanelImpl.class)
                .withBean(ReportedIssues.class, () -> email -> Set.of(KEY))
                .withBean(TicketRepository.class, () -> ticketRepository)
                .withBean(TicketOpenAccess.class, () -> access)
                .run(context -> {
                    var detail = context.getBean(IssueAssistService.class).detail(EMPLOYEE, KEY);
                    assertThat(detail.sources())
                            .containsExactly(new IssueAssistDetail.Source(
                                    "TICKET", OPEN_TICKET.toString(), "VPN ticket", new BigDecimal("0.91")));
                    assertThat(detail.restrictedSourceCount()).isOne();
                    assertThat(context.getBean(IssueAssistPanel.class).detail(KEY, EMPLOYEE))
                            .hasValueSatisfying(
                                    panel -> assertThat(panel.bestTicketId()).isEqualTo(OPEN_TICKET));
                });
    }

    @ComponentScan(basePackageClasses = IssueAssistServiceImpl.class, resourcePattern = "SourceTicketAccess*.class")
    static class TicketSources {}

    @Test
    void hidesDeniedTicketsEvenWithAStoredTitle_AC_009_4_E20() {
        detailRow();
        when(wiki.available(ACCOUNT.toString(), List.of("wiki-open", "wiki-restricted")))
                .thenReturn(Set.of("wiki-open"));
        when(tickets.openable(ACCOUNT, Set.of(OPEN_TICKET, RESTRICTED_TICKET))).thenReturn(List.of());

        var detail = service(email -> Set.of(KEY)).detail(EMPLOYEE, KEY);

        assertThat(detail.sources()).extracting(IssueAssistDetail.Source::id).containsExactly("wiki-open");
        assertThat(detail.restrictedSourceCount()).isEqualTo(3);
    }

    @Test
    void resolverActionsReflectTheStoredMarkAndDuplicateDecision_AC_009_4() {
        SuggestionResultRecord row = detailRow();
        when(row.getDuplicateIssueKey()).thenReturn(DUPLICATE);
        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);
        var service = service(email -> Set.of(KEY));

        assertThat(service.detail(ACTING_RESOLVER, KEY).actions())
                .isEqualTo(new IssueAssistDetail.Permissions(true, true));

        WrongMarkRow ownMark = mock(WrongMarkRow.class);
        when(ownMark.getAccountId()).thenReturn(ACCOUNT);
        when(repository.wrongMarks(KEY)).thenReturn(List.of(ownMark));
        when(row.getDuplicateDecision()).thenReturn("CONFIRMED");
        assertThat(service.detail(ACTING_RESOLVER, KEY).actions())
                .isEqualTo(new IssueAssistDetail.Permissions(false, false));
    }

    @Test
    void rejectsMalformedFiltersWithTheirMessageCodes_AC_009_6() {
        var service = service(email -> Set.of());
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG06",
                () -> service.list(EMPLOYEE, new IssueAssistQuery("unknown", null, null, null, null, null, null)));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG06",
                () -> service.list(
                        EMPLOYEE, new IssueAssistQuery("CLOSED_IN_JIRA", null, null, null, null, null, null)));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG06",
                () -> service.list(EMPLOYEE, new IssueAssistQuery(null, "unknown", null, null, null, null, null)));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG06",
                () -> service.list(EMPLOYEE, new IssueAssistQuery(null, null, "0-0-0-0-1", null, null, null, null)));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG06",
                () -> service.list(EMPLOYEE, new IssueAssistQuery(null, null, null, null, null, "oops", "20")));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG06",
                () -> service.list(EMPLOYEE, new IssueAssistQuery(null, null, null, null, null, "0", "101")));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG39",
                () -> service.list(EMPLOYEE, new IssueAssistQuery(null, null, null, "2026-12-09", null, null, null)));
        assertMessage(
                HttpStatus.BAD_REQUEST,
                "MSG39",
                () -> service.list(
                        EMPLOYEE, new IssueAssistQuery(null, null, null, "2026-12-10", "2026-12-09", null, null)));
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsProjectFilterOutsideManagedAndResolverMemberships_AC_009_6_E19() {
        TSolveUser both = caller(Role.PROJECT_MANAGER, Role.TICKET_RESOLVER);
        when(managed.of(ACCOUNT.toString())).thenReturn(List.of(new ManagedProject(1L, PROJECT.toString(), "ITSUP")));
        when(memberships.findProjects(ACCOUNT))
                .thenReturn(List.of(new ProjectMembership(OTHER_PROJECT, "OTHER", PROJECT, "IT", ProjectRole.MEMBER)));

        assertMessage(HttpStatus.FORBIDDEN, "MSG08", () -> service(email -> Set.of("OTHER-1"))
                .list(both, new IssueAssistQuery(null, null, OTHER_PROJECT.toString(), null, null, null, null)));
        verify(roles).isResolver(ACCOUNT, OTHER_PROJECT);
        verifyNoInteractions(repository);
    }

    @Test
    void combinesManagedProjectsResolverMembershipsAndReportedKeys_AC_009_1() {
        TSolveUser both = caller(Role.PROJECT_MANAGER, Role.TICKET_RESOLVER);
        when(managed.of(ACCOUNT.toString())).thenReturn(List.of(new ManagedProject(1L, PROJECT.toString(), "ITSUP")));
        when(memberships.findProjects(ACCOUNT))
                .thenReturn(List.of(new ProjectMembership(OTHER_PROJECT, "OTHER", PROJECT, "IT", ProjectRole.MEMBER)));
        when(roles.isResolver(ACCOUNT, OTHER_PROJECT)).thenReturn(true);
        when(repository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        assertThat(service(email -> Set.of("OTHER-1"))
                        .list(both, new IssueAssistQuery(null, null, OTHER_PROJECT.toString(), null, null, null, null)))
                .isEmpty();
        verify(repository).findAll(any(Specification.class), any(Pageable.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRM", "DISMISS"})
    void delegatesTheDecisionToTheTracker_AC_009_7(String decision) {
        actionRow(DUPLICATE);
        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);

        service(email -> Set.of()).decideDuplicate(ACTING_RESOLVER, KEY, new IssueAssistDecision(decision));

        if ("CONFIRM".equals(decision)) {
            verify(actions).confirmDuplicate(KEY, DUPLICATE);
        } else {
            verify(actions).dismissDuplicate(KEY);
        }
    }

    @Test
    void deniesTheActionForAManagerWhoIsNotAResolver_AC_009_8() {
        actionRow(null);

        assertMessage(HttpStatus.FORBIDDEN, "MSG08", () -> service(email -> Set.of())
                .decideDuplicate(caller(Role.PROJECT_MANAGER), KEY, new IssueAssistDecision("CONFIRM")));
        verifyNoInteractions(actions);
    }

    @Test
    void deniesTheActionWithoutADuplicate_AC_009_8() {
        actionRow(null);
        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);

        assertThatExceptionOfType(BusinessRuleException.class)
                .isThrownBy(() -> service(email -> Set.of())
                        .decideDuplicate(ACTING_RESOLVER, KEY, new IssueAssistDecision("DISMISS")))
                .matches(error -> "MSG06".equals(error.getCode()));
        verifyNoInteractions(actions);
    }

    @Test
    void answers404ForADecisionOnAnIssueWithoutAResult_AC_009_8_AC_015_24() {
        when(repository.findByJiraIssueKey(KEY)).thenReturn(Optional.empty());

        assertThatExceptionOfType(NotFoundException.class)
                .isThrownBy(() -> service(email -> Set.of())
                        .decideDuplicate(ACTING_RESOLVER, KEY, new IssueAssistDecision("CONFIRM")))
                .matches(error -> "MSG04".equals(error.getCode()));
        verifyNoInteractions(roles, actions);
    }

    @Test
    void invalidDecisionIsRejectedBeforeRepositoryAccess_AC_009_6() {
        assertMessage(HttpStatus.BAD_REQUEST, "MSG06", () -> service(email -> Set.of())
                .decideDuplicate(ACTING_RESOLVER, KEY, new IssueAssistDecision("LINK")));
        verifyNoInteractions(repository, actions);
    }

    @Test
    void mapsTheTrackerRefusalTo502AndPreservesItsFailureTimeline_E21() {
        actionRow(DUPLICATE);
        detailRow();
        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);
        doThrow(new IssueAssistActionException(IssueAssistActionException.Failure.JIRA_REFUSED, KEY))
                .when(actions)
                .confirmDuplicate(KEY, DUPLICATE);
        when(outcomes.timeline(KEY))
                .thenReturn(List.of(
                        new IssueTimelineEntry("ACTION_FAILED", CREATED, "T-Solve", "JIRA_REFUSED", null, null, null)));
        var service = service(email -> Set.of(KEY));

        assertMessage(
                HttpStatus.BAD_GATEWAY,
                "MSG06",
                () -> service.decideDuplicate(ACTING_RESOLVER, KEY, new IssueAssistDecision("CONFIRM")));
        assertThat(service.detail(EMPLOYEE, KEY).timeline())
                .extracting(IssueAssistDetail.TimelineEntry::reason)
                .containsExactly("JIRA_REFUSED");
    }

    @Test
    void answersAConflictWhenAColleagueDecidesAtTheSameMoment_BUG_582() {
        actionRow(DUPLICATE);
        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);
        doThrow(new IssueAssistActionException(IssueAssistActionException.Failure.ALREADY_DECIDED, KEY))
                .when(actions)
                .dismissDuplicate(KEY);

        assertThatThrownBy(() -> service(email -> Set.of())
                        .decideDuplicate(ACTING_RESOLVER, KEY, new IssueAssistDecision("DISMISS")))
                .isInstanceOfSatisfying(
                        vn.tsolve.common.exception.BusinessRuleException.class,
                        refusal -> assertThat(refusal.getCode()).isEqualTo("MSG06"));
    }

    private ApplicationContextRunner issueAssistContext() {
        return new ApplicationContextRunner()
                .withUserConfiguration(IssueAssistServiceImpl.class)
                .withBean(SuggestionResultRecordRepository.class, () -> repository)
                .withBean(ManagedProjects.class, () -> managed)
                .withBean(ProjectMembershipLookup.class, () -> memberships)
                .withBean(ProjectRoles.class, () -> roles)
                .withBean(AccountDirectory.class, () -> accounts)
                .withBean(JiraSite.class, () -> jiraSite)
                .withBean(WikiDocumentAccess.class, () -> wiki)
                .withBean(IssueOutcomes.class, () -> outcomes)
                .withBean(IssueAssistActions.class, () -> actions)
                .withBean(ObjectMapper.class, ObjectMapper::new);
    }

    private IssueAssistServiceImpl service(ReportedIssues reported) {
        var beans = new StaticListableBeanFactory(Map.of("reportedIssues", reported));
        return new IssueAssistServiceImpl(
                repository,
                managed,
                memberships,
                roles,
                beans.getBeanProvider(ReportedIssues.class),
                accounts,
                jiraSite,
                tickets,
                wiki,
                outcomes,
                actions,
                new ObjectMapper());
    }

    @ParameterizedTest
    @CsvSource({
        "CONFIRMED, CONFIRM, false",
        "CONFIRMED, DISMISS, false",
        "DISMISSED, CONFIRM, false",
        "DISMISSED, DISMISS, true",
    })
    void AC_009_7_refusesADecidedDuplicateExceptARepeatedDismissal(String decided, String decision, boolean passed) {
        var row = actionRow(DUPLICATE);
        when(row.getDuplicateDecision()).thenReturn(decided);
        when(roles.isResolver(ACCOUNT, PROJECT)).thenReturn(true);
        var service = service(email -> Set.of());
        var request = new IssueAssistDecision(decision);

        if (passed) {
            service.decideDuplicate(ACTING_RESOLVER, KEY, request);
            verify(actions).dismissDuplicate(KEY);
        } else {
            assertThatThrownBy(() -> service.decideDuplicate(ACTING_RESOLVER, KEY, request))
                    .isInstanceOfSatisfying(
                            vn.tsolve.common.exception.BusinessRuleException.class,
                            refusal -> assertThat(refusal.getCode()).isEqualTo("MSG06"));
            org.mockito.Mockito.verifyNoInteractions(actions);
        }
    }

    private SuggestionResultRecord summaryRow() {
        var row = mock(SuggestionResultRecord.class);
        when(row.getProjectId()).thenReturn(PROJECT);
        when(row.getJiraIssueKey()).thenReturn(KEY);
        when(row.getCreatedAt()).thenReturn(CREATED);
        var project = mock(ProjectKey.class);
        when(project.getId()).thenReturn(PROJECT);
        when(project.getKey()).thenReturn("IT-HELP");
        when(repository.projectKeys(Set.of(PROJECT))).thenReturn(List.of(project));
        when(jiraSite.url()).thenReturn(Optional.of(SITE));
        return row;
    }

    private SuggestionResultRecord detailRow() {
        return detailRow("""
            [{"type":"TICKET","id":"%s","similarity":0.91},
             {"type":"TICKET","id":"%s","title":"Restricted ticket","similarity":0.85},
             {"type":"WIKI","id":"wiki-open","title":"VPN wiki","similarity":0.82},
             {"type":"WIKI","id":"wiki-restricted","title":"Restricted wiki","similarity":0.83}]
            """.formatted(OPEN_TICKET, RESTRICTED_TICKET));
    }

    private SuggestionResultRecord detailRow(String sources) {
        var row = summaryRow();
        when(row.getSuggestedSolution()).thenReturn("Restart the VPN.");
        when(row.getSourcesUsed()).thenReturn(sources);
        when(repository.findOne(any(Specification.class))).thenReturn(Optional.of(row));
        return row;
    }

    private SuggestionResultRecord actionRow(String duplicateKey) {
        SuggestionResultRecord row = mock(SuggestionResultRecord.class);
        when(row.getProjectId()).thenReturn(PROJECT);
        if (duplicateKey != null) {
            when(row.getDuplicateIssueKey()).thenReturn(duplicateKey);
        }
        when(repository.findByJiraIssueKey(KEY)).thenReturn(Optional.of(row));
        return row;
    }

    private static TSolveUser caller(Role... roles) {
        return new TSolveUser(ACCOUNT, EMAIL, "Test User", Set.of(roles));
    }

    private static void assertMessage(
            HttpStatus status, String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatExceptionOfType(MessageCodeException.class).isThrownBy(action).satisfies(error -> {
            assertThat(error.getStatus()).isEqualTo(status);
            assertThat(error.getCode()).isEqualTo(code);
        });
    }
}
