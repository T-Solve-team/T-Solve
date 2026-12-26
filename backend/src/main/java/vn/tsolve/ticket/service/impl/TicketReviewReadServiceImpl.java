package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToIntBiFunction;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.util.DistantPages;
import vn.tsolve.ticket.dto.TicketReviewView.Department;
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
import vn.tsolve.ticket.dto.TicketReviewView.ReviewText;
import vn.tsolve.ticket.dto.TicketReviewView.StatusFeedback;
import vn.tsolve.ticket.dto.TicketReviewView.VersionSummary;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.InvalidReviewHistoryFilterException;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.mapper.TicketReviewMapper;
import vn.tsolve.ticket.repository.SolutionUseRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository.HistoryRow;
import vn.tsolve.ticket.repository.TicketEvidenceRepository;
import vn.tsolve.ticket.repository.TicketReportRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.NeedsUpdateRow;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.ticket.service.TicketReviewReadService;

@Service
@Transactional(readOnly = true)
public class TicketReviewReadServiceImpl implements TicketReviewReadService {

    private static final ZoneId REVIEW_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final String INVALID_DATE_RANGE = "MSG39";
    private static final String INVALID_FILTER = "MSG06";
    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern CALENDAR_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final DateTimeFormatter STRICT_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final Instant NO_LOWER_BOUND = Instant.parse("1970-01-01T00:00:00Z");
    private static final Instant NO_UPPER_BOUND = Instant.parse("9999-01-01T00:00:00Z");

    /** Contract decision value → stored ticket_decision.decision. Other contract values have no stored rows. */
    private static final Map<String, String> STORED_DECISION = Map.of(
            "APPROVE",
            "APPROVED",
            "REJECT",
            "REJECTED",
            "REQUEST_CHANGES",
            "CHANGES_REQUESTED",
            "SEND_BACK",
            "SEND_BACK",
            "NEEDS_UPDATE",
            "NEEDS_UPDATE",
            "STILL_RIGHT",
            "STILL_RIGHT");

    private static final List<String> HISTORY_ONLY_DECISIONS = List.of("UNPUBLISH", "REPUBLISH");

    private final TicketRepository tickets;
    private final TicketEvidenceRepository evidence;
    private final TicketDecisionRepository decisions;
    private final TicketReportRepository reports;
    private final SolutionUseRepository uses;
    private final TicketReviewMapper mapper;
    private final TicketOpenAccess openAccess;
    private final Clock clock;

    public TicketReviewReadServiceImpl(
            TicketRepository tickets,
            TicketEvidenceRepository evidence,
            TicketDecisionRepository decisions,
            TicketReportRepository reports,
            SolutionUseRepository uses,
            TicketReviewMapper mapper,
            TicketOpenAccess openAccess) {
        this(tickets, evidence, decisions, reports, uses, mapper, openAccess, Optional.empty());
    }

    @Autowired
    public TicketReviewReadServiceImpl(
            TicketRepository tickets,
            TicketEvidenceRepository evidence,
            TicketDecisionRepository decisions,
            TicketReportRepository reports,
            SolutionUseRepository uses,
            TicketReviewMapper mapper,
            TicketOpenAccess openAccess,
            Optional<Clock> clock) {
        this.tickets = tickets;
        this.evidence = evidence;
        this.decisions = decisions;
        this.reports = reports;
        this.uses = uses;
        this.mapper = mapper;
        this.openAccess = openAccess;
        this.clock = clock.orElseGet(Clock::systemUTC);
    }

    @Override
    public Page<HistoryItem> history(Map<UUID, ProjectAccess> projects, HistoryFilter filter) {
        Range range = historyRange(filter.dateFrom(), filter.dateTo());
        if (filter.page() < 0 || filter.size() < 1 || filter.size() > MAX_PAGE_SIZE) {
            throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        }
        boolean newestFirst = newestFirst(filter.sort());
        List<String> stored = storedDecisions(filter.decision());
        Pageable page = PageRequest.of(filter.page(), filter.size());
        List<UUID> managed = projects.entrySet().stream()
                .filter(project -> project.getValue().managed())
                .filter(project -> filter.departmentId() == null
                        || filter.departmentId().equals(project.getValue().departmentId()))
                .map(Map.Entry::getKey)
                .toList();
        if (managed.isEmpty() || stored.isEmpty()) {
            return Page.empty(page);
        }
        Page<HistoryRow> rows = DistantPages.find(
                page,
                p -> newestFirst
                        ? decisions.findHistoryNewestFirst(managed, stored, range.from(), range.to(), p)
                        : decisions.findHistoryOldestFirst(managed, stored, range.from(), range.to(), p));
        return rows.map(row -> historyItem(row, projects));
    }

    @Override
    public Page<QueueItem> queue(
            Map<UUID, ProjectAccess> projects, UUID departmentId, Pageable page, List<String> sort) {
        Comparator<QueueItem> order = queueOrder(sort);
        // ponytail: sorts the managed queue in memory; use database paging when queue volume requires it.
        List<QueueRow> rows = queueRows(projects, departmentId);
        List<QueueItem> items = rows.stream()
                .map(row -> new QueueItem(
                        row.ticketId(),
                        row.sourceTicketId(),
                        row.title(),
                        projects.get(row.projectId()).project(),
                        row.source().name(),
                        row.authorName(),
                        row.enteredQueueAt(),
                        dueAt(row.reviewDueDate()),
                        row.solutionScope().name(),
                        row.version(),
                        row.replacesTicketId(),
                        row.replacesVersion()))
                .sorted(order)
                .skip(page.getOffset())
                .limit(page.getPageSize())
                .toList();
        return new PageImpl<>(items, page, rows.size());
    }

    @Override
    public List<UUID> eligibleIds(Map<UUID, ProjectAccess> projects, UUID departmentId) {
        // The queue's own default order: Ticket Detail walks to the next waiting ticket by it (AC-006.7).
        Comparator<QueueRow> order = compare(QueueRow::reviewDueDate, false);
        return queueRows(projects, departmentId).stream()
                .sorted(order.thenComparing(QueueRow::ticketId))
                .map(QueueRow::ticketId)
                .toList();
    }

    @Override
    public Page<ExpiredItem> expired(
            Map<UUID, ProjectAccess> projects, UUID departmentId, int page, int size, List<String> sort) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        }
        Comparator<ExpiredItem> order = expiredOrder(sort);
        Pageable paging = PageRequest.of(page, size);
        List<ExpiredRow> rows = expiredRows(projects, departmentId);
        List<ExpiredItem> items = rows.stream()
                .map(row -> new ExpiredItem(
                        row.ticketId(),
                        row.sourceTicketId(),
                        row.title(),
                        projects.get(row.projectId()).project(),
                        row.source().name(),
                        row.authorName(),
                        row.enteredQueueAt(),
                        dueAt(row.reviewDueDate()),
                        row.expiredAt() != null
                                ? row.expiredAt().atZone(REVIEW_ZONE).toOffsetDateTime()
                                : row.reviewDueDate() == null
                                        ? row.updatedAt().atZone(REVIEW_ZONE).toOffsetDateTime()
                                        : dueAt(row.reviewDueDate().plusDays(1)),
                        row.statusBeforeExpiry() != null
                                ? row.statusBeforeExpiry().name()
                                : TicketStatus.PENDING_REVIEW.name()))
                .sorted(order)
                .skip(paging.getOffset())
                .limit(size)
                .toList();
        return new PageImpl<>(items, paging, rows.size());
    }

    @Override
    public List<UUID> expiredIds(Map<UUID, ProjectAccess> projects, UUID departmentId) {
        return expiredRows(projects, departmentId).stream()
                .map(ExpiredRow::ticketId)
                .sorted()
                .toList();
    }

    @Override
    public Page<NeedsUpdateItem> needsUpdate(
            Map<UUID, ProjectAccess> projects,
            UUID departmentId,
            int page,
            int size,
            List<String> sort,
            ToIntFunction<UUID> wrongDaysForProject,
            ToIntBiFunction<UUID, Instant> wrongMarkCount) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        }
        Comparator<NeedsUpdateItem> order = needsUpdateOrder(sort);
        Pageable paging = PageRequest.of(page, size);
        List<UUID> managed = managedProjects(projects, departmentId);
        if (managed.isEmpty()) {
            return Page.empty(paging);
        }
        Instant now = clock.instant();
        List<NeedsUpdateRow> rows = tickets.findNeedsUpdateTickets(managed);
        List<NeedsUpdateItem> items = rows.stream()
                .map(row -> needsUpdateItem(
                        row, projects.get(row.getProjectId()), now, wrongDaysForProject, wrongMarkCount))
                .sorted(order)
                .skip(paging.getOffset())
                .limit(size)
                .toList();
        return new PageImpl<>(items, paging, rows.size());
    }

    @Override
    public List<NeedsUpdateAssignee> needsUpdateAssignees(Set<UUID> managedProjectIds, UUID ticketId) {
        var ticket = tickets.findForReviewDetail(ticketId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        if (!managedProjectIds.contains(ticket.getProjectId())) {
            throw new ProjectAccessDeniedException();
        }
        if (ticket.getStatus() != TicketStatus.NEEDS_UPDATE) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        // D-R6: an Active Resolver or Project Manager who may open the Ticket by its Solution scope (AC-008.1)
        // ponytail: mayOpen re-reads the placement per account (N+1 queries per picker open); add a
        // mayOpen(accountId, ticket, placement) overload if large Workspaces make the picker slow.
        return tickets.findEligibleUpdateAssigneeAccounts().stream()
                .filter(account -> openAccess.mayOpen(account.getId(), ticket))
                .map(account -> new NeedsUpdateAssignee(account.getId(), account.getFullName(), account.getEmail()))
                .toList();
    }

    private static NeedsUpdateItem needsUpdateItem(
            NeedsUpdateRow row,
            ProjectAccess access,
            Instant now,
            ToIntFunction<UUID> wrongDaysForProject,
            ToIntBiFunction<UUID, Instant> wrongMarkCount) {
        UUID deptId = row.getDepartmentId() != null ? row.getDepartmentId() : access.departmentId();
        String deptName = row.getDepartmentName() != null ? row.getDepartmentName() : "";
        long ratingCount = row.getRatingCount();
        Double helpfulRate = ratingCount == 0 ? null : (double) row.getHelpfulCount() / (double) ratingCount;
        Instant since = row.getLastStillRightAt() != null ? row.getLastStillRightAt() : Instant.EPOCH;
        int wrongDays = wrongDaysForProject.applyAsInt(row.getProjectId());
        Instant windowStart = now.minus(Duration.ofDays(wrongDays));
        Instant markSince = since.isAfter(windowStart) ? since : windowStart;
        int wrongMarks = wrongMarkCount.applyAsInt(row.getTicketId(), markSince);
        return new NeedsUpdateItem(
                row.getTicketId(),
                row.getSourceTicketId(),
                row.getVersion(),
                row.getTitle(),
                access.project(),
                new DepartmentRef(deptId, deptName),
                row.getWriterName(),
                row.getEnteredNeedsUpdateAt(),
                row.getReportCount(),
                helpfulRate,
                ratingCount,
                wrongMarks,
                row.getAssigneeId(),
                row.getAssigneeName(),
                row.getOpenVersionStatus());
    }

    private static Comparator<NeedsUpdateItem> needsUpdateOrder(List<String> sort) {
        return (sort == null || sort.isEmpty() ? List.of("enteredAt,asc") : sort)
                .stream()
                        .map(TicketReviewReadServiceImpl::needsUpdateSortBy)
                        .reduce(Comparator::thenComparing)
                        .orElseThrow()
                        .thenComparing(NeedsUpdateItem::ticketId);
    }

    private static Comparator<NeedsUpdateItem> needsUpdateSortBy(String sort) {
        String[] parts = sort.split(",", -1);
        if (parts.length > 2 || (parts.length == 2 && !parts[1].equals("asc") && !parts[1].equals("desc"))) {
            throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        }
        boolean descending = parts.length == 2 && parts[1].equals("desc");
        return switch (parts[0]) {
            case "enteredAt" -> compare(NeedsUpdateItem::enteredNeedsUpdateAt, descending);
            case "sourceTicketId" -> compare(NeedsUpdateItem::sourceTicketId, descending);
            case "title" -> compare(NeedsUpdateItem::title, descending);
            case "project" -> compare((NeedsUpdateItem item) -> item.project().name(), descending);
            default -> throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        };
    }

    private List<ExpiredRow> expiredRows(Map<UUID, ProjectAccess> projects, UUID departmentId) {
        List<UUID> managed = managedProjects(projects, departmentId);
        return managed.isEmpty() ? List.of() : tickets.findExpiredTickets(managed);
    }

    private static Comparator<ExpiredItem> expiredOrder(List<String> sort) {
        return (sort == null || sort.isEmpty() ? List.of("expiredAt,desc") : sort)
                .stream()
                        .map(TicketReviewReadServiceImpl::expiredSortBy)
                        .reduce(Comparator::thenComparing)
                        .orElseThrow()
                        .thenComparing(ExpiredItem::ticketId);
    }

    private static Comparator<ExpiredItem> expiredSortBy(String sort) {
        String[] parts = sort.split(",", -1);
        if (parts.length > 2 || (parts.length == 2 && !parts[1].equals("asc") && !parts[1].equals("desc"))) {
            throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        }
        boolean descending = parts.length == 2 && parts[1].equals("desc");
        return switch (parts[0]) {
            case "expiredAt" -> compare(ExpiredItem::expiredAt, descending);
            case "sourceTicketId" -> compare(ExpiredItem::sourceTicketId, descending);
            case "title" -> compare(ExpiredItem::title, descending);
            case "project" -> compare((ExpiredItem item) -> item.project().name(), descending);
            default -> throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        };
    }

    @Override
    public Detail detail(Map<UUID, ProjectAccess> projects, UUID accountId, boolean manager, UUID ticketId) {
        var ticket = tickets.findForReviewDetail(ticketId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        var placement = tickets.findPlacement(ticket.getProjectId())
                .filter(TicketRepository.Placement::getDepartmentActive)
                .orElseThrow(() -> new AccessDeniedException("Active ticket Department required"));
        var project = projects.get(ticket.getProjectId());
        // the readable Projects hold only ACTIVE ones: an inactive Project's manager is found in project_membership
        // (AC-008.2, BUG-312)
        boolean projectManager = manager
                && (project != null
                        ? project.managed()
                        : tickets.isProjectManager(placement.getProjectPublicId(), accountId));
        boolean canReadReview = Objects.equals(ticket.getWriterId(), accountId) || projectManager;
        if (!openAccess.mayOpen(accountId, ticket)) {
            throw new AccessDeniedException("Ticket access required");
        }
        List<Evidence> attachments = evidence.findByTicketIdOrderById(ticket.getId()).stream()
                .map(mapper::evidence)
                .toList();
        List<Report> ticketReports = reports.findReportsForTicket(ticket.getId()).stream()
                .map(row -> new Report(row.getReporter(), row.getReportedAt(), row.getReason()))
                .toList();
        List<Ticket> visibleChain =
                visibleVersions(tickets.findVersions(ticket.getTicketId(), ticket.getProjectId()), accountId, ticket);
        List<VersionSummary> versions = visibleChain.stream()
                .map(version -> new VersionSummary(
                        version.getId(),
                        version.getVersion(),
                        version.getStatus().name(),
                        version.getWriter(),
                        version.getCreatedAt()))
                .toList();
        UUID replacedByTicketId = findReplacedByTicketId(ticket, visibleChain);
        String lastReviewComment = canReadReview
                ? (ticket.getStatus() == TicketStatus.REJECTED
                        ? ticket.getRejectionReason()
                        : ticket.getChangeRequestComment())
                : null;
        // The name beside the comment (AC-013.18): the decision that gave it is the newest one of the same kind.
        String lastReviewerName = lastReviewComment == null
                ? null
                : decisions
                        .findNewestDeciderName(
                                ticket.getId(),
                                ticket.getStatus() == TicketStatus.REJECTED ? "REJECTED" : "CHANGES_REQUESTED")
                        .orElse(null);
        return mapper.detail(
                ticket,
                new Project(placement.getProjectPublicId(), placement.getProjectKey()),
                new Department(placement.getDepartmentId(), placement.getDepartmentName()),
                dueAt(ticket.getReviewDueDate()),
                attachments,
                lastReviewComment,
                lastReviewerName,
                // deciding stays with the active Projects the decision service checks (managedProjectIds); AC-008.2
                // widens only reading
                manager
                        && project != null
                        && project.managed()
                        && ticket.getSource().isReviewed()
                        && ticket.getStatus() == TicketStatus.PENDING_REVIEW,
                ticketReports,
                replacedByTicketId,
                versions,
                // AC-014.5: the uses of this version (its ticket row), not of the whole chain; user decision 11/12
                uses.countByTicketId(ticket.getId()));
    }

    /** The versions of the chain the caller may open, by the same rule as the Ticket itself (AC-013.12, U1). */
    // ponytail: mayOpen re-reads the placement per version, though every version shares the Project; chains are
    // short. Add a mayOpen(accountId, ticket, placement) overload if chains grow.
    private List<Ticket> visibleVersions(List<Ticket> chain, UUID accountId, Ticket opened) {
        return chain.stream()
                .filter(candidate ->
                        candidate.getId().equals(opened.getId()) || openAccess.mayOpen(accountId, candidate))
                .toList();
    }

    private static UUID findReplacedByTicketId(Ticket ticket, List<Ticket> visibleChain) {
        UUID direct = visibleChain.stream()
                .filter(candidate -> ticket.getId().equals(candidate.getReplacesTicketId()))
                .filter(candidate -> isPublishedLineage(candidate.getStatus()))
                .map(Ticket::getId)
                .reduce((first, second) -> second)
                .orElse(null);
        if (direct != null) {
            return direct;
        }
        return visibleChain.stream()
                .filter(candidate -> candidate.getVersion() > ticket.getVersion())
                .filter(candidate -> candidate.getStatus() == TicketStatus.PUBLISHED
                        || candidate.getStatus() == TicketStatus.NEEDS_UPDATE)
                .map(Ticket::getId)
                .reduce((first, second) -> second)
                .orElse(null);
    }

    private static boolean isPublishedLineage(TicketStatus status) {
        return status == TicketStatus.PUBLISHED
                || status == TicketStatus.NEEDS_UPDATE
                || status == TicketStatus.UNPUBLISHED;
    }

    @Override
    public ReviewText reviewText(Set<UUID> managedProjectIds, UUID ticketId) {
        // the same checks, in the same order, as TicketDecisionServiceImpl.decide (AC-009.3)
        if (managedProjectIds.isEmpty()) {
            throw new ProjectAccessDeniedException();
        }
        var ticket = tickets.findForReviewDetail(ticketId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        if (!managedProjectIds.contains(ticket.getProjectId())) {
            throw new ProjectAccessDeniedException();
        }
        if (!ticket.getSource().isReviewed() || ticket.getStatus() != TicketStatus.PENDING_REVIEW) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        return mapper.reviewText(ticket);
    }

    @Override
    public Optional<Feedback> jiraFeedback(UUID projectId, UUID writerId, String issueKey) {
        return tickets.findJiraFeedback(projectId, writerId, issueKey, PageRequest.of(0, 1)).stream()
                .findFirst();
    }

    @Override
    public Optional<Feedback> jiraRejection(UUID projectId, UUID writerId, String issueKey) {
        return tickets.findJiraRejection(projectId, writerId, issueKey, PageRequest.of(0, 1)).stream()
                .findFirst();
    }

    @Override
    public Optional<StatusFeedback> jiraStatusFeedback(UUID projectId, String issueKey) {
        PageRequest first = PageRequest.of(0, 1);
        return tickets.findIssueTickets(projectId, issueKey, first).stream()
                .findFirst()
                .flatMap(ticket -> switch (ticket.getStatus()) {
                    case NEEDS_UPDATE ->
                        tickets.findLatestNeedsUpdate(ticket.getId(), first).stream()
                                .findFirst()
                                .map(decision ->
                                        new StatusFeedback("NEEDS_UPDATE", decision.reviewerId(), decision.comment()));
                    // An open new version (D49) says more than the withdrawal it follows.
                    case UNPUBLISHED ->
                        tickets.hasOpenVersion(ticket.getId())
                                ? Optional.of(new StatusFeedback("NEW_VERSION_OPEN", null, null))
                                : tickets.findLatestUnpublish(ticket.getId(), first).stream()
                                        .findFirst()
                                        .map(decision -> new StatusFeedback(
                                                "UNPUBLISHED", decision.reviewerId(), decision.comment()));
                    default -> Optional.empty();
                });
    }

    private List<QueueRow> queueRows(Map<UUID, ProjectAccess> projects, UUID departmentId) {
        List<UUID> managed = managedProjects(projects, departmentId);
        return managed.isEmpty() ? List.of() : tickets.findReviewQueue(managed);
    }

    private static List<UUID> managedProjects(Map<UUID, ProjectAccess> projects, UUID departmentId) {
        return projects.entrySet().stream()
                .filter(project -> project.getValue().managed())
                .filter(project -> departmentId == null
                        || departmentId.equals(project.getValue().departmentId()))
                .map(Map.Entry::getKey)
                .toList();
    }

    private static HistoryItem historyItem(HistoryRow row, Map<UUID, ProjectAccess> projects) {
        String decision =
                switch (row.getDecision()) {
                    case "APPROVED" -> "APPROVE";
                    case "REJECTED" -> "REJECT";
                    case "CHANGES_REQUESTED" -> "REQUEST_CHANGES";
                    case "SEND_BACK" -> "SEND_BACK";
                    case "NEEDS_UPDATE" -> "NEEDS_UPDATE";
                    case "STILL_RIGHT" -> "STILL_RIGHT";
                    default -> throw new IllegalStateException("Unknown stored review decision");
                };
        boolean hasReason =
                "REJECT".equals(decision) || "NEEDS_UPDATE".equals(decision) || "STILL_RIGHT".equals(decision);
        return new HistoryItem(
                row.getDecisionId(),
                row.getTicketId(),
                row.getSourceTicketId(),
                row.getTitle(),
                projects.get(row.getProjectId()).project(),
                decision,
                row.getActorId(),
                row.getActorName(),
                row.getAuthorName(),
                row.getDecidedAt(),
                hasReason ? row.getFeedback() : null,
                "REQUEST_CHANGES".equals(decision) ? row.getFeedback() : null);
    }

    private static List<String> storedDecisions(String decision) {
        if (decision == null) {
            return List.copyOf(STORED_DECISION.values());
        }
        if (HISTORY_ONLY_DECISIONS.contains(decision)) {
            return List.of();
        }
        String stored = STORED_DECISION.get(decision);
        if (stored == null) {
            throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
        }
        return List.of(stored);
    }

    private static boolean newestFirst(List<String> sort) {
        if (sort == null || sort.isEmpty()) {
            return true;
        }
        if (sort.size() == 1) {
            switch (sort.get(0)) {
                case "timestamp,desc":
                    return true;
                case "timestamp", "timestamp,asc":
                    return false;
                default:
                    break;
            }
        }
        throw new InvalidReviewHistoryFilterException(INVALID_FILTER);
    }

    private static Range historyRange(String from, String to) {
        if (from == null && to == null) {
            return new Range(NO_LOWER_BOUND, NO_UPPER_BOUND);
        }
        if (from == null
                || to == null
                || !CALENDAR_DATE.matcher(from).matches()
                || !CALENDAR_DATE.matcher(to).matches()) {
            throw new InvalidReviewHistoryFilterException(INVALID_DATE_RANGE);
        }
        LocalDate first;
        LocalDate last;
        try {
            first = LocalDate.parse(from, STRICT_DATE);
            last = LocalDate.parse(to, STRICT_DATE);
        } catch (DateTimeException invalid) {
            throw new InvalidReviewHistoryFilterException(INVALID_DATE_RANGE);
        }
        if (first.isAfter(last)) {
            throw new InvalidReviewHistoryFilterException(INVALID_DATE_RANGE);
        }
        return new Range(
                first.atStartOfDay(REVIEW_ZONE).toInstant(),
                last.plusDays(1).atStartOfDay(REVIEW_ZONE).toInstant());
    }

    /** Calendar dates in Vietnam time as [from, to). */
    private record Range(Instant from, Instant to) {}

    private static OffsetDateTime dueAt(LocalDate dueDate) {
        return dueDate == null ? null : dueDate.atStartOfDay(REVIEW_ZONE).toOffsetDateTime();
    }

    private static Comparator<QueueItem> queueOrder(List<String> sort) {
        return sort.stream()
                .map(TicketReviewReadServiceImpl::sortBy)
                .reduce(Comparator::thenComparing)
                .orElseGet(() -> compare(QueueItem::reviewDueDate, false))
                .thenComparing(QueueItem::ticketId);
    }

    private static Comparator<QueueItem> sortBy(String sort) {
        String[] parts = sort.split(",", 2);
        if (parts.length == 2 && !"asc".equalsIgnoreCase(parts[1]) && !"desc".equalsIgnoreCase(parts[1])) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        boolean descending = parts.length == 2 && "desc".equalsIgnoreCase(parts[1]);
        return switch (parts[0]) {
            case "sourceTicketId" -> compare(QueueItem::sourceTicketId, descending);
            case "title" -> compare(QueueItem::title, descending);
            case "project" -> compare(item -> item.project().name(), descending);
            case "authorName" -> compare(QueueItem::authorName, descending);
            case "enteredQueueAt" -> compare(QueueItem::enteredQueueAt, descending);
            case "reviewDueDate" -> compare(QueueItem::reviewDueDate, descending);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }

    private static <I, T extends Comparable<? super T>> Comparator<I> compare(Function<I, T> key, boolean descending) {
        Comparator<T> order = descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
        return Comparator.comparing(key, Comparator.nullsLast(order));
    }
}
