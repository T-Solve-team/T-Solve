package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.ticket.dto.TicketReviewView.DepartmentRef;
import vn.tsolve.ticket.dto.TicketReviewView.Detail;
import vn.tsolve.ticket.dto.TicketReviewView.Evidence;
import vn.tsolve.ticket.dto.TicketReviewView.ExpiredItem;
import vn.tsolve.ticket.dto.TicketReviewView.ExpiredRow;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.dto.TicketReviewView.HistoryFilter;
import vn.tsolve.ticket.dto.TicketReviewView.HistoryItem;
import vn.tsolve.ticket.dto.TicketReviewView.NeedsUpdateAssignee;
import vn.tsolve.ticket.dto.TicketReviewView.NeedsUpdateItem;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;
import vn.tsolve.ticket.dto.TicketReviewView.QueueItem;
import vn.tsolve.ticket.dto.TicketReviewView.QueueRow;
import vn.tsolve.ticket.dto.TicketReviewView.Report;
import vn.tsolve.ticket.dto.TicketReviewView.VersionSummary;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketEvidence;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.InvalidReviewHistoryFilterException;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.mapper.TicketReviewMapper;
import vn.tsolve.ticket.repository.SolutionUseRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository.HistoryRow;
import vn.tsolve.ticket.repository.TicketEvidenceRepository;
import vn.tsolve.ticket.repository.TicketReportRepository;
import vn.tsolve.ticket.repository.TicketReportRepository.ReportRow;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.AssigneeAccountRow;
import vn.tsolve.ticket.repository.TicketRepository.NeedsUpdateRow;
import vn.tsolve.ticket.repository.TicketRepository.Placement;
import vn.tsolve.ticket.service.TicketOpenAccess;

class TicketReviewReadServiceImplTest {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final UUID DEPT_A = new UUID(1, 1);
    private static final UUID DEPT_B = new UUID(1, 2);
    private static final UUID PROJ_A = new UUID(2, 1);
    private static final UUID PROJ_B = new UUID(2, 2);
    private static final UUID PROJ_UNMANAGED = new UUID(2, 3);
    private static final UUID CALLER = new UUID(3, 1);

    private static final Map<UUID, ProjectAccess> PROJECTS = Map.of(
            PROJ_A, new ProjectAccess(new Project(PROJ_A, "ALPHA"), DEPT_A, true),
            PROJ_B, new ProjectAccess(new Project(PROJ_B, "BETA"), DEPT_B, true),
            PROJ_UNMANAGED, new ProjectAccess(new Project(PROJ_UNMANAGED, "GAMMA"), DEPT_A, false));

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketEvidenceRepository evidence = mock(TicketEvidenceRepository.class);
    private final TicketDecisionRepository decisions = mock(TicketDecisionRepository.class);
    private final TicketReportRepository reports = mock(TicketReportRepository.class);
    private final SolutionUseRepository uses = mock(SolutionUseRepository.class);
    private final TicketOpenAccess openAccess = mock(TicketOpenAccess.class);
    private final TicketReviewReadServiceImpl service = new TicketReviewReadServiceImpl(
            tickets,
            evidence,
            decisions,
            reports,
            uses,
            Mappers.getMapper(TicketReviewMapper.class),
            openAccess,
            Optional.of(Clock.fixed(NOW, ZoneOffset.UTC)));

    @ParameterizedTest
    @MethodSource("invalidHistoryFilters")
    void historyRejectsInvalidFiltersWithoutQuerying(HistoryFilter filter, String code) {
        assertThatThrownBy(() -> service.history(PROJECTS, filter))
                .isInstanceOf(InvalidReviewHistoryFilterException.class)
                .extracting("code")
                .isEqualTo(code);
        verifyNoInteractions(decisions);
    }

    static Stream<Arguments> invalidHistoryFilters() {
        return Stream.of(
                Arguments.of(new HistoryFilter(null, null, "2026-11-01", null, 0, 20, null), "MSG39"),
                Arguments.of(new HistoryFilter(null, null, null, "2026-11-01", 0, 20, null), "MSG39"),
                Arguments.of(new HistoryFilter(null, null, "2026/11/01", "2026-11-02", 0, 20, null), "MSG39"),
                Arguments.of(new HistoryFilter(null, null, "2026-11-01", "2026/11/02", 0, 20, null), "MSG39"),
                Arguments.of(new HistoryFilter(null, null, "2026-02-30", "2026-03-01", 0, 20, null), "MSG39"),
                Arguments.of(new HistoryFilter(null, null, "2026-11-10", "2026-11-01", 0, 20, null), "MSG39"),
                Arguments.of(new HistoryFilter(null, null, null, null, -1, 20, null), "MSG06"),
                Arguments.of(new HistoryFilter(null, null, null, null, 0, 0, null), "MSG06"),
                Arguments.of(new HistoryFilter(null, null, null, null, 0, 101, null), "MSG06"),
                Arguments.of(new HistoryFilter(null, null, null, null, 0, 20, List.of("title,asc")), "MSG06"),
                Arguments.of(
                        new HistoryFilter(null, null, null, null, 0, 20, List.of("timestamp,asc", "timestamp,desc")),
                        "MSG06"),
                Arguments.of(new HistoryFilter(null, "BOGUS", null, null, 0, 20, null), "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("emptyHistoryFilters")
    void historyReturnsEmptyPageWithoutQueryingWhenNothingCanMatch(Map<UUID, ProjectAccess> access, HistoryFilter f) {
        Page<HistoryItem> page = service.history(access, f);

        assertThat(page.getContent()).isEmpty();
        verifyNoInteractions(decisions);
    }

    static Stream<Arguments> emptyHistoryFilters() {
        return Stream.of(
                Arguments.of(Map.of(), new HistoryFilter(null, null, null, null, 0, 20, List.of())),
                Arguments.of(PROJECTS, new HistoryFilter(new UUID(9, 9), null, null, null, 0, 20, null)),
                Arguments.of(PROJECTS, new HistoryFilter(null, "UNPUBLISH", null, null, 0, 20, null)),
                Arguments.of(PROJECTS, new HistoryFilter(null, "REPUBLISH", null, null, 0, 20, null)));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                "APPROVE,APPROVED,NULL,NULL",
                "REJECT,REJECTED,Some text,NULL",
                "REQUEST_CHANGES,CHANGES_REQUESTED,NULL,Some text",
                "SEND_BACK,SEND_BACK,NULL,NULL",
                "NEEDS_UPDATE,NEEDS_UPDATE,Some text,NULL",
                "STILL_RIGHT,STILL_RIGHT,Some text,NULL"
            })
    void historyMapsStoredDecisionsAndVietnamDateBounds(
            String contractDecision, String storedDecision, String expectedReason, String expectedComment) {
        UUID decisionId = new UUID(4, 1);
        UUID ticketId = new UUID(4, 2);
        HistoryRow row = historyRow(decisionId, ticketId, PROJ_A, storedDecision, "Some text");
        Instant from = LocalDate.of(2026, 11, 1).atStartOfDay(VIETNAM).toInstant();
        Instant to = LocalDate.of(2026, 11, 6).atStartOfDay(VIETNAM).toInstant();
        when(decisions.findHistoryNewestFirst(
                        List.of(PROJ_A), List.of(storedDecision), from, to, PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(row)));

        Page<HistoryItem> page = service.history(
                PROJECTS,
                new HistoryFilter(
                        DEPT_A, contractDecision, "2026-11-01", "2026-11-05", 0, 10, List.of("timestamp,desc")));

        HistoryItem item = page.getContent().getFirst();
        assertThat(item.decision()).isEqualTo(contractDecision);
        assertThat(item.project()).isEqualTo(new Project(PROJ_A, "ALPHA"));
        assertThat(item.reason()).isEqualTo(expectedReason);
        assertThat(item.comment()).isEqualTo(expectedComment);
    }

    @ParameterizedTest
    @ValueSource(strings = {"timestamp", "timestamp,asc"})
    void historyQueriesOldestFirstAndAllDecisionsWhenDecisionFilterIsNull(String sort) {
        when(decisions.findHistoryOldestFirst(
                        any(),
                        any(),
                        eq(Instant.parse("1970-01-01T00:00:00Z")),
                        eq(Instant.parse("9999-01-01T00:00:00Z")),
                        eq(PageRequest.of(0, 20))))
                .thenReturn(Page.empty());

        Page<HistoryItem> page =
                service.history(PROJECTS, new HistoryFilter(null, null, null, null, 0, 20, List.of(sort)));

        assertThat(page.getContent()).isEmpty();
        verify(decisions)
                .findHistoryOldestFirst(
                        any(),
                        any(),
                        eq(Instant.parse("1970-01-01T00:00:00Z")),
                        eq(Instant.parse("9999-01-01T00:00:00Z")),
                        eq(PageRequest.of(0, 20)));
    }

    @Test
    void historyThrowsOnUnknownStoredDecision() {
        HistoryRow broken = historyRow(new UUID(4, 1), new UUID(4, 2), PROJ_A, "UNKNOWN", null);
        when(decisions.findHistoryNewestFirst(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(broken)));

        assertThatThrownBy(() -> service.history(PROJECTS, new HistoryFilter(DEPT_A, null, null, null, 0, 10, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @MethodSource("queueSortCases")
    void queueSortsPagesAndFiltersManagedProjects(Pageable paging, List<String> sort, List<String> expectedOrder) {
        QueueRow r1 = new QueueRow(
                new UUID(5, 1),
                "B-1",
                PROJ_B,
                TicketSource.SOLUTION_FORM,
                "Beta title",
                "Zed",
                Instant.parse("2026-11-02T00:00:00Z"),
                LocalDate.of(2026, 11, 5),
                SolutionScope.DEPARTMENT,
                1,
                null,
                null);
        QueueRow r2 = new QueueRow(
                new UUID(5, 2),
                "A-1",
                PROJ_A,
                TicketSource.UPDATE,
                "Alpha title",
                "An",
                Instant.parse("2026-11-01T00:00:00Z"),
                LocalDate.of(2026, 11, 9),
                SolutionScope.PROJECT,
                2,
                new UUID(5, 99),
                1);
        QueueRow noDueDate = new QueueRow(
                new UUID(5, 3),
                "C-1",
                PROJ_B,
                TicketSource.SOLUTION_FORM,
                "Gamma title",
                "Zoe",
                Instant.parse("2026-11-03T00:00:00Z"),
                null,
                SolutionScope.DEPARTMENT,
                1,
                null,
                null);
        when(tickets.findReviewQueue(any())).thenReturn(List.of(r1, r2, noDueDate));

        Page<QueueItem> page = service.queue(PROJECTS, null, paging, sort);

        assertThat(page.getContent()).extracting(QueueItem::sourceTicketId).containsExactlyElementsOf(expectedOrder);
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    static Stream<Arguments> queueSortCases() {
        Pageable all = PageRequest.of(0, 10);
        return Stream.of(
                Arguments.of(all, List.of(), List.of("B-1", "A-1", "C-1")),
                Arguments.of(all, List.of("sourceTicketId,asc"), List.of("A-1", "B-1", "C-1")),
                Arguments.of(all, List.of("sourceTicketId,desc"), List.of("C-1", "B-1", "A-1")),
                Arguments.of(all, List.of("title"), List.of("A-1", "B-1", "C-1")),
                Arguments.of(all, List.of("project,desc"), List.of("B-1", "C-1", "A-1")),
                Arguments.of(all, List.of("authorName,asc"), List.of("A-1", "B-1", "C-1")),
                Arguments.of(all, List.of("enteredQueueAt,asc"), List.of("A-1", "B-1", "C-1")),
                Arguments.of(all, List.of("reviewDueDate,desc"), List.of("A-1", "B-1", "C-1")),
                Arguments.of(PageRequest.of(1, 1), List.of("sourceTicketId,asc"), List.of("B-1")));
    }

    @Test
    void queueRejectsInvalidSortAndEligibleIdsReturnsSortedIds() {
        for (String bad : List.of("title,sideways", "unknown,asc")) {
            assertThatThrownBy(() -> service.queue(PROJECTS, null, PageRequest.of(0, 10), List.of(bad)))
                    .isInstanceOf(ResponseStatusException.class)
                    .extracting("statusCode.value")
                    .isEqualTo(400);
        }
        assertThat(service.eligibleIds(Map.of(), null)).isEmpty();
        verifyNoInteractions(tickets);

        UUID id2 = new UUID(5, 2);
        UUID id1 = new UUID(5, 1);
        when(tickets.findReviewQueue(List.of(PROJ_A)))
                .thenReturn(List.of(
                        new QueueRow(
                                id2,
                                "A-2",
                                PROJ_A,
                                TicketSource.SOLUTION_FORM,
                                "T2",
                                "An",
                                NOW,
                                null,
                                SolutionScope.DEPARTMENT,
                                1,
                                null,
                                null),
                        new QueueRow(
                                id1,
                                "A-1",
                                PROJ_A,
                                TicketSource.SOLUTION_FORM,
                                "T1",
                                "An",
                                NOW,
                                null,
                                SolutionScope.DEPARTMENT,
                                1,
                                null,
                                null)));
        assertThat(service.eligibleIds(PROJECTS, DEPT_A)).containsExactly(id1, id2);
    }

    @Test
    void listsTheQueueIdsByReviewDueDateLikeTheQueueItself_AC_006_7() {
        UUID late = new UUID(5, 1);
        UUID early = new UUID(5, 2);
        UUID undated = new UUID(5, 0);
        when(tickets.findReviewQueue(List.of(PROJ_A)))
                .thenReturn(List.of(
                        queued(undated, null),
                        queued(late, LocalDate.of(2026, 12, 30)),
                        queued(early, LocalDate.of(2026, 12, 28))));

        assertThat(service.eligibleIds(PROJECTS, DEPT_A)).containsExactly(early, late, undated);
    }

    private static QueueRow queued(UUID id, LocalDate due) {
        return new QueueRow(
                id,
                "A-" + id.getLeastSignificantBits(),
                PROJ_A,
                TicketSource.SOLUTION_FORM,
                "T",
                "An",
                NOW,
                due,
                SolutionScope.DEPARTMENT,
                1,
                null,
                null);
    }

    @ParameterizedTest
    @MethodSource("expiredSortCases")
    void expiredComputesFallbacksAndSorts(List<String> sort, List<String> expectedOrder) {
        ExpiredRow explicit = new ExpiredRow(
                new UUID(6, 1),
                "A-1",
                PROJ_A,
                TicketSource.SOLUTION_FORM,
                "Alpha",
                "An",
                NOW,
                LocalDate.of(2026, 11, 1),
                NOW,
                Instant.parse("2026-11-05T00:00:00Z"),
                TicketStatus.CHANGES_REQUESTED);
        ExpiredRow fromDue = new ExpiredRow(
                new UUID(6, 2),
                "B-1",
                PROJ_B,
                TicketSource.UPDATE,
                "Beta",
                "Binh",
                NOW,
                LocalDate.of(2026, 11, 2),
                NOW,
                null,
                null);
        ExpiredRow fromUpdated = new ExpiredRow(
                new UUID(6, 3),
                "C-1",
                PROJ_A,
                TicketSource.SOLUTION_FORM,
                "Gamma",
                "Chi",
                NOW,
                null,
                Instant.parse("2026-11-01T00:00:00Z"),
                null,
                null);
        when(tickets.findExpiredTickets(any())).thenReturn(List.of(explicit, fromDue, fromUpdated));

        Page<ExpiredItem> page = service.expired(PROJECTS, null, 0, 10, sort);

        assertThat(page.getContent()).extracting(ExpiredItem::sourceTicketId).containsExactlyElementsOf(expectedOrder);
        ExpiredItem dueItem = page.getContent().stream()
                .filter(i -> i.sourceTicketId().equals("B-1"))
                .findFirst()
                .orElseThrow();
        assertThat(dueItem.expiredAt())
                .isEqualTo(LocalDate.of(2026, 11, 3).atStartOfDay(VIETNAM).toOffsetDateTime());
        assertThat(dueItem.previousStatus()).isEqualTo("PENDING_REVIEW");
        ExpiredItem updatedItem = page.getContent().stream()
                .filter(i -> i.sourceTicketId().equals("C-1"))
                .findFirst()
                .orElseThrow();
        assertThat(updatedItem.expiredAt())
                .isEqualTo(Instant.parse("2026-11-01T00:00:00Z").atZone(VIETNAM).toOffsetDateTime());
        assertThat(service.expiredIds(PROJECTS, null)).containsExactly(new UUID(6, 1), new UUID(6, 2), new UUID(6, 3));
    }

    static Stream<Arguments> expiredSortCases() {
        return Stream.of(
                Arguments.of(null, List.of("A-1", "B-1", "C-1")),
                Arguments.of(List.of(), List.of("A-1", "B-1", "C-1")),
                Arguments.of(List.of("expiredAt,asc"), List.of("C-1", "B-1", "A-1")),
                Arguments.of(List.of("sourceTicketId"), List.of("A-1", "B-1", "C-1")),
                Arguments.of(List.of("title,desc"), List.of("C-1", "B-1", "A-1")),
                Arguments.of(List.of("project,asc"), List.of("A-1", "C-1", "B-1")));
    }

    @ParameterizedTest
    @MethodSource("invalidExpiredAndNeedsUpdateParams")
    void expiredAndNeedsUpdateRejectInvalidPagingOrSort(int page, int size, List<String> sort) {
        assertThatThrownBy(() -> service.expired(PROJECTS, null, page, size, sort))
                .isInstanceOf(InvalidReviewHistoryFilterException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        assertThatThrownBy(() -> service.needsUpdate(PROJECTS, null, page, size, sort, id -> 7, (id, since) -> 0))
                .isInstanceOf(InvalidReviewHistoryFilterException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verifyNoInteractions(tickets);
    }

    static Stream<Arguments> invalidExpiredAndNeedsUpdateParams() {
        return Stream.of(
                Arguments.of(-1, 20, null),
                Arguments.of(0, 0, null),
                Arguments.of(0, 101, null),
                Arguments.of(0, 20, List.of("title,asc,extra")),
                Arguments.of(0, 20, List.of("title,sideways")),
                Arguments.of(0, 20, List.of("unknown")));
    }

    @ParameterizedTest
    @MethodSource("needsUpdateSortCases")
    void needsUpdateMapsSignalsRatesWrongMarksAndSorts(List<String> sort, List<String> expectedOrder) {
        Instant recentStillRight = NOW.minusSeconds(3600);
        NeedsUpdateRow r1 = needsUpdateRow(
                new UUID(7, 1),
                "A-1",
                "Alpha",
                PROJ_A,
                DEPT_A,
                "IT",
                Instant.parse("2026-12-09T00:00:00Z"),
                recentStillRight,
                2,
                4,
                3);
        NeedsUpdateRow r2 = needsUpdateRow(
                new UUID(7, 2),
                "B-1",
                "Beta",
                PROJ_B,
                null,
                null,
                Instant.parse("2026-12-08T00:00:00Z"),
                null,
                0,
                0,
                0);
        when(tickets.findNeedsUpdateTickets(any())).thenReturn(List.of(r1, r2));

        Page<NeedsUpdateItem> page = service.needsUpdate(PROJECTS, null, 0, 10, sort, id -> 7, (ticketId, since) -> {
            if (ticketId.equals(new UUID(7, 1))) {
                assertThat(since).isEqualTo(recentStillRight);
                return 5;
            }
            assertThat(since).isEqualTo(NOW.minusSeconds(7 * 86400L));
            return 1;
        });

        assertThat(page.getContent())
                .extracting(NeedsUpdateItem::sourceTicketId)
                .containsExactlyElementsOf(expectedOrder);
        NeedsUpdateItem first = page.getContent().stream()
                .filter(i -> i.sourceTicketId().equals("A-1"))
                .findFirst()
                .orElseThrow();
        assertThat(first.helpfulRate()).isEqualTo(0.75);
        assertThat(first.wrongMarkCount()).isEqualTo(5);
        assertThat(first.department()).isEqualTo(new DepartmentRef(DEPT_A, "IT"));
        NeedsUpdateItem second = page.getContent().stream()
                .filter(i -> i.sourceTicketId().equals("B-1"))
                .findFirst()
                .orElseThrow();
        assertThat(second.helpfulRate()).isNull();
        assertThat(second.department()).isEqualTo(new DepartmentRef(DEPT_B, ""));
    }

    static Stream<Arguments> needsUpdateSortCases() {
        return Stream.of(
                Arguments.of(null, List.of("B-1", "A-1")),
                Arguments.of(List.of(), List.of("B-1", "A-1")),
                Arguments.of(List.of("enteredAt,desc"), List.of("A-1", "B-1")),
                Arguments.of(List.of("sourceTicketId"), List.of("A-1", "B-1")),
                Arguments.of(List.of("title,desc"), List.of("B-1", "A-1")),
                Arguments.of(List.of("project,asc"), List.of("A-1", "B-1")));
    }

    @Test
    void expiredAndNeedsUpdateReturnEmptyWithoutQueryingWhenNoManagedProjects() {
        assertThat(service.expired(Map.of(), null, 0, 20, null).getContent()).isEmpty();
        assertThat(service.needsUpdate(Map.of(), null, 0, 20, null, id -> 7, (id, s) -> 0)
                        .getContent())
                .isEmpty();
        verifyNoInteractions(tickets);
    }

    @Test
    void needsUpdateAssigneesFiltersByTicketOpenAccessAndValidatesTicket() {
        UUID ticketId = new UUID(8, 1);
        assertThatThrownBy(() -> service.needsUpdateAssignees(Set.of(PROJ_A), ticketId))
                .isInstanceOf(NotFoundException.class)
                .extracting("code")
                .isEqualTo("MSG04");

        Ticket ticket = ticket(ticketId, PROJ_A, TicketSource.SOLUTION_FORM, TicketStatus.PUBLISHED, 1, null);
        when(tickets.findForReviewDetail(ticketId)).thenReturn(Optional.of(ticket));
        assertThatThrownBy(() -> service.needsUpdateAssignees(Set.of(PROJ_B), ticketId))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThatThrownBy(() -> service.needsUpdateAssignees(Set.of(PROJ_A), ticketId))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");

        ReflectionTestUtils.setField(ticket, "status", TicketStatus.NEEDS_UPDATE);
        UUID allowedId = new UUID(8, 10);
        UUID deniedId = new UUID(8, 11);
        AssigneeAccountRow allowed = assigneeRow(allowedId, "An", "an@example.test");
        AssigneeAccountRow denied = assigneeRow(deniedId, "Binh", "binh@example.test");
        when(tickets.findEligibleUpdateAssigneeAccounts()).thenReturn(List.of(allowed, denied));
        when(openAccess.mayOpen(allowedId, ticket)).thenReturn(true);
        when(openAccess.mayOpen(deniedId, ticket)).thenReturn(false);

        assertThat(service.needsUpdateAssignees(Set.of(PROJ_A), ticketId))
                .containsExactly(new NeedsUpdateAssignee(allowedId, "An", "an@example.test"));
    }

    @Test
    void AC_008_11_BUG_625_detailMapsEvidenceUrlReportsVersionsReplacementAndReviewer() {
        UUID v1Id = new UUID(9, 1);
        UUID v2DraftId = new UUID(9, 2);
        UUID v2UnpubId = new UUID(9, 3);
        UUID v3PubId = new UUID(9, 4);
        UUID v4NeedsId = new UUID(9, 5);
        UUID hiddenId = new UUID(9, 6);
        Ticket v1 = ticket(v1Id, PROJ_A, TicketSource.SOLUTION_FORM, TicketStatus.REJECTED, 1, null);
        ReflectionTestUtils.setField(v1, "writerId", CALLER);
        ReflectionTestUtils.setField(v1, "rejectionReason", "Incomplete steps");
        ReflectionTestUtils.setField(v1, "reviewDueDate", LocalDate.of(2026, 12, 12));
        Ticket v2Draft = ticket(v2DraftId, PROJ_A, TicketSource.UPDATE, TicketStatus.DRAFT, 2, v1Id);
        Ticket v2Unpub = ticket(v2UnpubId, PROJ_A, TicketSource.UPDATE, TicketStatus.UNPUBLISHED, 2, v1Id);
        Ticket v3Pub = ticket(v3PubId, PROJ_A, TicketSource.UPDATE, TicketStatus.PUBLISHED, 3, v1Id);
        Ticket v4Needs = ticket(v4NeedsId, PROJ_A, TicketSource.UPDATE, TicketStatus.NEEDS_UPDATE, 4, v1Id);
        Ticket hidden = ticket(hiddenId, PROJ_A, TicketSource.UPDATE, TicketStatus.DRAFT, 5, v1Id);

        when(tickets.findForReviewDetail(v1Id)).thenReturn(Optional.of(v1));
        when(tickets.findPlacement(PROJ_A)).thenReturn(Optional.of(placement(PROJ_A, DEPT_A)));
        when(openAccess.mayOpen(CALLER, v1)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v2Draft)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v2Unpub)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v3Pub)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v4Needs)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, hidden)).thenReturn(false);

        TicketEvidence file = TicketEvidence.of(v1Id, "log.txt", "text/plain", 42L, "k/1");
        UUID fileId = new UUID(9, 50);
        ReflectionTestUtils.setField(file, "id", fileId);
        when(evidence.findByTicketIdOrderById(v1Id)).thenReturn(List.of(file));
        ReportRow reportRow = reportRow("Binh", NOW, "Outdated");
        when(reports.findReportsForTicket(v1Id)).thenReturn(List.of(reportRow));
        when(tickets.findVersions("T-1", PROJ_A)).thenReturn(List.of(v1, v2Draft, v2Unpub, v3Pub, v4Needs, hidden));
        when(decisions.findNewestDeciderName(v1Id, "REJECTED")).thenReturn(Optional.of("PM An"));

        Detail detail = service.detail(PROJECTS, CALLER, false, v1Id);

        String url = "/api/v1/tickets/" + v1Id + "/evidence/" + fileId + "/file";
        assertThat(detail.evidence()).containsExactly(new Evidence(fileId, "log.txt", 42L, url));
        assertThat(detail.reports()).containsExactly(new Report("Binh", NOW, "Outdated"));
        assertThat(detail.versions())
                .extracting(VersionSummary::ticketId)
                .containsExactly(v1Id, v2DraftId, v2UnpubId, v3PubId, v4NeedsId);
        assertThat(detail.replacedByTicketId()).isEqualTo(v4NeedsId);
        assertThat(detail.lastReviewComment()).isEqualTo("Incomplete steps");
        assertThat(detail.lastReviewerName()).isEqualTo("PM An");
        assertThat(detail.reviewDueDate())
                .isEqualTo(OffsetDateTime.of(2026, 12, 12, 0, 0, 0, 0, ZoneOffset.ofHours(7)));
    }

    @Test
    void detailFallsBackToLatestHigherPublishedOrNeedsUpdateVersionAndChangeRequestReviewer() {
        UUID v1Id = new UUID(9, 10);
        UUID v2UnpubId = new UUID(9, 11);
        UUID v3PubId = new UUID(9, 12);
        UUID v4NeedsId = new UUID(9, 13);
        Ticket v1 = ticket(v1Id, PROJ_A, TicketSource.CSV, TicketStatus.CHANGES_REQUESTED, 1, null);
        ReflectionTestUtils.setField(v1, "writerId", CALLER);
        ReflectionTestUtils.setField(v1, "changeRequestComment", "Clarify cause");
        // No direct replacesTicketId == v1Id; fallback picks latest higher PUBLISHED / NEEDS_UPDATE version.
        Ticket v2Unpub = ticket(v2UnpubId, PROJ_A, TicketSource.UPDATE, TicketStatus.UNPUBLISHED, 2, new UUID(9, 99));
        Ticket v3Pub = ticket(v3PubId, PROJ_A, TicketSource.UPDATE, TicketStatus.PUBLISHED, 3, new UUID(9, 99));
        Ticket v4Needs = ticket(v4NeedsId, PROJ_A, TicketSource.UPDATE, TicketStatus.NEEDS_UPDATE, 4, new UUID(9, 99));

        when(tickets.findForReviewDetail(v1Id)).thenReturn(Optional.of(v1));
        when(tickets.findPlacement(PROJ_A)).thenReturn(Optional.of(placement(PROJ_A, DEPT_A)));
        when(openAccess.mayOpen(CALLER, v1)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v2Unpub)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v3Pub)).thenReturn(true);
        when(openAccess.mayOpen(CALLER, v4Needs)).thenReturn(true);
        when(tickets.findVersions("T-1", PROJ_A)).thenReturn(List.of(v1, v2Unpub, v3Pub, v4Needs));
        when(decisions.findNewestDeciderName(v1Id, "CHANGES_REQUESTED")).thenReturn(Optional.of("PM Binh"));

        Detail detail = service.detail(PROJECTS, CALLER, true, v1Id);

        assertThat(detail.replacedByTicketId()).isEqualTo(v4NeedsId);
        assertThat(detail.lastReviewComment()).isEqualTo("Clarify cause");
        assertThat(detail.lastReviewerName()).isEqualTo("PM Binh");
        assertThat(detail.canDecide()).isFalse();
    }

    @Test
    void jiraFeedbackAndJiraRejectionReturnFirstResultOrEmpty() {
        Feedback fb = new Feedback(CALLER, "Fix steps");
        when(tickets.findJiraFeedback(PROJ_A, CALLER, "OPS-1", PageRequest.of(0, 1)))
                .thenReturn(List.of(fb));
        when(tickets.findJiraRejection(PROJ_A, CALLER, "OPS-1", PageRequest.of(0, 1)))
                .thenReturn(List.of(fb));
        when(tickets.findJiraFeedback(PROJ_A, CALLER, "OPS-2", PageRequest.of(0, 1)))
                .thenReturn(List.of());
        when(tickets.findJiraRejection(PROJ_A, CALLER, "OPS-2", PageRequest.of(0, 1)))
                .thenReturn(List.of());

        assertThat(service.jiraFeedback(PROJ_A, CALLER, "OPS-1")).contains(fb);
        assertThat(service.jiraRejection(PROJ_A, CALLER, "OPS-1")).contains(fb);
        assertThat(service.jiraFeedback(PROJ_A, CALLER, "OPS-2")).isEmpty();
        assertThat(service.jiraRejection(PROJ_A, CALLER, "OPS-2")).isEmpty();
    }

    private static Ticket ticket(
            UUID id, UUID projectId, TicketSource source, TicketStatus status, int version, UUID replaces) {
        Ticket ticket = Ticket.imported(
                "T-1",
                projectId,
                source,
                null,
                "Title",
                null,
                "Writer",
                null,
                new Ticket.Solution("s", "r", "steps", null, "scope"));
        ReflectionTestUtils.setField(ticket, "id", id);
        ReflectionTestUtils.setField(ticket, "status", status);
        ReflectionTestUtils.setField(ticket, "version", version);
        ReflectionTestUtils.setField(ticket, "replacesTicketId", replaces);
        return ticket;
    }

    private static Placement placement(UUID projectId, UUID departmentId) {
        return new SpelAwareProxyProjectionFactory()
                .createProjection(
                        Placement.class,
                        Map.of(
                                "departmentActive",
                                true,
                                "projectPublicId",
                                projectId,
                                "projectKey",
                                "ALPHA",
                                "departmentId",
                                departmentId,
                                "departmentName",
                                "IT"));
    }

    private static HistoryRow historyRow(
            UUID decisionId, UUID ticketId, UUID projectId, String decision, String feedback) {
        return new HistoryRow() {
            @Override
            public UUID getDecisionId() {
                return decisionId;
            }

            @Override
            public UUID getTicketId() {
                return ticketId;
            }

            @Override
            public String getSourceTicketId() {
                return "T-1";
            }

            @Override
            public String getTitle() {
                return "Title";
            }

            @Override
            public UUID getProjectId() {
                return projectId;
            }

            @Override
            public String getDecision() {
                return decision;
            }

            @Override
            public UUID getActorId() {
                return CALLER;
            }

            @Override
            public String getActorName() {
                return "An";
            }

            @Override
            public String getAuthorName() {
                return "Binh";
            }

            @Override
            public Instant getDecidedAt() {
                return NOW;
            }

            @Override
            public String getFeedback() {
                return feedback;
            }
        };
    }

    private static NeedsUpdateRow needsUpdateRow(
            UUID ticketId,
            String sourceKey,
            String title,
            UUID projectId,
            UUID deptId,
            String deptName,
            Instant enteredAt,
            Instant lastStillRightAt,
            long reportCount,
            long ratingCount,
            long helpfulCount) {
        return new NeedsUpdateRow() {
            @Override
            public UUID getTicketId() {
                return ticketId;
            }

            @Override
            public String getSourceTicketId() {
                return sourceKey;
            }

            @Override
            public int getVersion() {
                return 1;
            }

            @Override
            public String getTitle() {
                return title;
            }

            @Override
            public UUID getProjectId() {
                return projectId;
            }

            @Override
            public UUID getDepartmentId() {
                return deptId;
            }

            @Override
            public String getDepartmentName() {
                return deptName;
            }

            @Override
            public String getWriterName() {
                return "Writer";
            }

            @Override
            public Instant getEnteredNeedsUpdateAt() {
                return enteredAt;
            }

            @Override
            public Instant getLastStillRightAt() {
                return lastStillRightAt;
            }

            @Override
            public long getReportCount() {
                return reportCount;
            }

            @Override
            public long getRatingCount() {
                return ratingCount;
            }

            @Override
            public long getHelpfulCount() {
                return helpfulCount;
            }

            @Override
            public UUID getAssigneeId() {
                return null;
            }

            @Override
            public String getAssigneeName() {
                return null;
            }

            @Override
            public String getOpenVersionStatus() {
                return null;
            }
        };
    }

    private static AssigneeAccountRow assigneeRow(UUID id, String fullName, String email) {
        return new AssigneeAccountRow() {
            @Override
            public UUID getId() {
                return id;
            }

            @Override
            public String getFullName() {
                return fullName;
            }

            @Override
            public String getEmail() {
                return email;
            }
        };
    }

    private static ReportRow reportRow(String reporter, Instant at, String reason) {
        return new ReportRow() {
            @Override
            public String getReporter() {
                return reporter;
            }

            @Override
            public Instant getReportedAt() {
                return at;
            }

            @Override
            public String getReason() {
                return reason;
            }
        };
    }
}
