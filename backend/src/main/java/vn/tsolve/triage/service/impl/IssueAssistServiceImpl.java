package vn.tsolve.triage.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.common.util.DistantPages;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.IssueTimelineEntry;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.service.IssueAssistActions;
import vn.tsolve.tracker.service.IssueOutcomes;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistDetail.Duplicate;
import vn.tsolve.triage.dto.IssueAssistDetail.Permissions;
import vn.tsolve.triage.dto.IssueAssistDetail.Source;
import vn.tsolve.triage.dto.IssueAssistDetail.TimelineEntry;
import vn.tsolve.triage.dto.IssueAssistDetail.WrongMark;
import vn.tsolve.triage.dto.IssueAssistQuery;
import vn.tsolve.triage.dto.IssueAssistSummary;
import vn.tsolve.triage.dto.OpenableTicket;
import vn.tsolve.triage.dto.SuggestionProject;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.exception.InvalidHistoryFilterException;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.ProjectKey;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.WrongMarkRow;
import vn.tsolve.triage.service.IssueAssistService;
import vn.tsolve.triage.service.JiraSite;
import vn.tsolve.triage.service.ManagedProjects;
import vn.tsolve.triage.service.ReportedIssues;
import vn.tsolve.triage.service.SourceTicketAccess;
import vn.tsolve.triage.service.WikiDocumentAccess;

@Service
public class IssueAssistServiceImpl implements IssueAssistService, IssueAssistLookup {

    private static final Set<String> CLASSIFICATIONS = Set.of("SIMPLE", "COMPLEX");
    private static final Set<String> DECISIONS = Set.of("CONFIRM", "DISMISS");
    private static final String TICKET = "TICKET";
    private static final String WIKI = "WIKI";

    private final SuggestionResultRecordRepository repository;
    private final ManagedProjects managedProjects;
    private final ProjectMembershipLookup memberships;
    private final ProjectRoles projectRoles;
    private final ObjectProvider<ReportedIssues> reportedIssues;
    private final AccountDirectory accounts;
    private final JiraSite jiraSite;
    private final SourceTicketAccess tickets;
    private final WikiDocumentAccess wikiDocuments;
    private final IssueOutcomes outcomes;
    private final IssueAssistActions actions;
    private final ObjectMapper json;

    public IssueAssistServiceImpl(
            SuggestionResultRecordRepository repository,
            ManagedProjects managedProjects,
            ProjectMembershipLookup memberships,
            ProjectRoles projectRoles,
            ObjectProvider<ReportedIssues> reportedIssues,
            AccountDirectory accounts,
            JiraSite jiraSite,
            SourceTicketAccess tickets,
            WikiDocumentAccess wikiDocuments,
            IssueOutcomes outcomes,
            IssueAssistActions actions,
            ObjectMapper json) {
        this.repository = repository;
        this.managedProjects = managedProjects;
        this.memberships = memberships;
        this.projectRoles = projectRoles;
        this.reportedIssues = reportedIssues;
        this.accounts = accounts;
        this.jiraSite = jiraSite;
        this.tickets = tickets;
        this.wikiDocuments = wikiDocuments;
        this.outcomes = outcomes;
        this.actions = actions;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<IssueAssistSummary> list(TSolveUser user, IssueAssistQuery query) {
        Pageable pageable = pageable(query);
        UUID projectId = projectFilter(query.projectId());
        IssueOutcome outcome = outcomeFilter(query.outcome());
        String classification = query.classification();
        if (classification != null && !CLASSIFICATIONS.contains(classification)) {
            throw invalidFilter();
        }
        var range = SuggestionResultServiceImpl.range(query.from(), query.to());

        Set<UUID> projects = visibleProjects(user);
        if (projectId != null && !projects.contains(projectId)) {
            throw forbidden();
        }
        Set<String> reportedKeys = reportedKeys(user);
        if (projects.isEmpty() && reportedKeys.isEmpty()) {
            return Page.empty(pageable);
        }
        var visibility = SuggestionResultRecordRepository.visibleIssues(projects, reportedKeys);
        var filters = SuggestionResultRecordRepository.issueAssistFilters(
                projectId, outcome, classification, range.start(), range.end());
        var result = DistantPages.find(pageable, page -> repository.findAll(visibility.and(filters), page));
        if (result.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, result.getTotalElements());
        }
        Map<UUID, String> projectKeys = projectKeys(result.getContent());
        Map<UUID, DirectoryAccount> resolvers = resolvers(result.getContent());
        String site = jiraSite.url().orElse(null);
        return result.map(row -> summary(row, projectKeys, resolvers, site));
    }

    @Override
    @Transactional(readOnly = true)
    public IssueAssistDetail detail(TSolveUser user, String issueKey) {
        return findVisibleDetail(user, issueKey)
                .map(VisibleDetail::detail)
                .orElseThrow(IssueAssistServiceImpl::notFound);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VisibleDetail> findVisibleDetail(TSolveUser user, String issueKey) {
        var visibility = SuggestionResultRecordRepository.visibleIssues(visibleProjects(user), reportedKeys(user));
        return repository
                .findOne(visibility.and((root, query, cb) -> cb.equal(root.get("jiraIssueKey"), issueKey)))
                .map(row -> new VisibleDetail(buildDetail(user, row), row));
    }

    private IssueAssistDetail buildDetail(TSolveUser user, SuggestionResultRecord row) {
        String issueKey = row.getJiraIssueKey();
        String site = jiraSite.url().orElse(null);
        IssueAssistSummary summary = summary(row, projectKeys(List.of(row)), resolvers(List.of(row)), site);
        List<Source> storedSources = readSources(row.getSourcesUsed());
        Set<UUID> ticketIds = storedSources.stream()
                .filter(source -> TICKET.equals(source.type()))
                .map(source -> uuid(source.id()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<Source> visibleSources = visibleSources(user, storedSources, ticketIds);
        List<WrongMarkRow> marks = repository.wrongMarks(issueKey);
        boolean resolver = projectRoles.isResolver(user.id(), row.getProjectId());
        boolean canMarkWrong = resolver
                && row.getSuggestedSolution() != null
                && !ticketIds.isEmpty()
                && marks.stream().noneMatch(mark -> user.id().equals(mark.getAccountId()));
        Duplicate duplicate = duplicate(row, site);
        boolean canDecideDuplicate = resolver && duplicate != null && row.getDuplicateDecision() == null;
        return new IssueAssistDetail(
                summary,
                canReadSolution(user, row, ticketIds) ? row.getSuggestedSolution() : null,
                visibleSources,
                storedSources.size() - visibleSources.size(),
                duplicate,
                marks.stream()
                        .map(mark -> new WrongMark(
                                mark.getResolverName(), mark.getReason(), mark.getText(), mark.getMarkedAt()))
                        .toList(),
                outcomes.timeline(issueKey).stream()
                        .map(IssueAssistServiceImpl::timelineEntry)
                        .toList(),
                new Permissions(canMarkWrong, canDecideDuplicate));
    }

    private static TimelineEntry timelineEntry(IssueTimelineEntry entry) {
        if (!"REASSIGNED".equals(entry.type())) {
            return new TimelineEntry(entry.type(), entry.at(), entry.actorName(), entry.reason());
        }
        return new TimelineEntry(
                entry.type(),
                entry.at(),
                entry.actorName(),
                entry.reason(),
                entry.previousResolverName(),
                entry.resolverName());
    }

    // AC-009.12: text built from a Ticket restricted to its Project is for that Project's people only.
    private boolean canReadSolution(TSolveUser user, SuggestionResultRecord row, Set<UUID> ticketIds) {
        return row.getSuggestedSolution() == null
                || ticketIds.isEmpty()
                || !repository.hasProjectScopeTicket(ticketIds)
                || projectRoles.isResolver(user.id(), row.getProjectId())
                || projectRoles.isProjectManager(user.id(), row.getProjectId());
    }

    @Override
    public void decideDuplicate(TSolveUser user, String issueKey, IssueAssistDecision request) {
        String decision = request.decision();
        if (decision == null || !DECISIONS.contains(decision)) {
            throw invalidFilter();
        }
        SuggestionResultRecord row =
                repository.findByJiraIssueKey(issueKey).orElseThrow(IssueAssistServiceImpl::notFound);
        if (!projectRoles.isResolver(user.id(), row.getProjectId())) {
            throw forbidden();
        }
        String duplicateKey = row.getDuplicateIssueKey();
        if (duplicateKey == null || duplicateKey.isBlank()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        // A page opened earlier must not reverse a colleague's decision; only a dismissal may be repeated, because its
        // Automatic comment can fail after the decision is stored (AC-009.7).
        String decided = row.getDuplicateDecision();
        if (decided != null && !("DISMISSED".equals(decided) && "DISMISS".equals(decision))) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        // The tracker owns Jira side effects, the dismissal threshold, and the failure timeline.
        try {
            if ("CONFIRM".equals(decision)) {
                actions.confirmDuplicate(issueKey, duplicateKey);
            } else {
                actions.dismissDuplicate(issueKey);
            }
        } catch (IssueAssistActionException failure) {
            throw switch (failure.getFailure()) {
                case NOT_FOUND -> notFound();
                case REFUSED -> forbidden();
                case ALREADY_DECIDED -> new BusinessRuleException("MSG06", Map.of());
                case LINK_TYPE_MISSING, JIRA_REFUSED, JIRA_UNAVAILABLE ->
                    new FieldMessageCodeException(HttpStatus.BAD_GATEWAY, "MSG06", Map.of(), null);
            };
        }
    }

    private Set<UUID> visibleProjects(TSolveUser user) {
        Set<UUID> projects = new HashSet<>();
        if (user.roles().contains(Role.PROJECT_MANAGER)) {
            managedProjects.of(user.getName()).forEach(project -> projects.add(UUID.fromString(project.publicId())));
        }
        if (user.roles().contains(Role.TICKET_RESOLVER)) {
            memberships.findProjects(user.id()).stream()
                    .filter(membership -> membership.roleInProject() == ProjectRole.MEMBER)
                    .map(ProjectMembership::projectId)
                    .filter(project -> projectRoles.isResolver(user.id(), project))
                    .forEach(projects::add);
        }
        return projects;
    }

    private Set<String> reportedKeys(TSolveUser user) {
        // Tracker will provide ReportedIssues in KAN-544.
        return user.email().isBlank()
                ? Set.of()
                : reportedIssues.getIfAvailable(() -> email -> Set.of()).issueKeysReportedBy(user.email());
    }

    private Map<UUID, String> projectKeys(List<SuggestionResultRecord> rows) {
        Set<UUID> projectIds =
                rows.stream().map(SuggestionResultRecord::getProjectId).collect(Collectors.toSet());
        return repository.projectKeys(projectIds).stream()
                .collect(Collectors.toMap(ProjectKey::getId, ProjectKey::getKey));
    }

    private Map<UUID, DirectoryAccount> resolvers(List<SuggestionResultRecord> rows) {
        Set<UUID> ids = rows.stream()
                .map(SuggestionResultRecord::getResolverId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : accounts.findByIds(ids);
    }

    private static IssueAssistSummary summary(
            SuggestionResultRecord row,
            Map<UUID, String> projects,
            Map<UUID, DirectoryAccount> resolvers,
            String site) {
        UUID projectId = row.getProjectId();
        DirectoryAccount resolver = row.getResolverId() == null ? null : resolvers.get(row.getResolverId());
        return new IssueAssistSummary(
                row.getJiraIssueKey(),
                row.getIssueSummary(),
                SuggestionResultServiceImpl.issueUrl(site, row.getJiraIssueKey()),
                new SuggestionProject(projectId.toString(), projects.get(projectId)),
                row.getCreatedAt(),
                row.getClassification(),
                row.getComplexReason(),
                row.getConfidence(),
                row.getDuplicateIssueKey(),
                row.getOutcome(),
                resolver == null ? null : resolver.fullName());
    }

    private static Duplicate duplicate(SuggestionResultRecord row, String site) {
        String key = row.getDuplicateIssueKey();
        return key == null || key.isBlank()
                ? null
                : new Duplicate(key, row.getDuplicateSimilarity(), SuggestionResultServiceImpl.issueUrl(site, key));
    }

    private List<Source> visibleSources(TSolveUser user, List<Source> storedSources, Set<UUID> ticketIds) {
        List<String> wikiIds = storedSources.stream()
                .filter(source -> WIKI.equals(source.type()))
                .map(Source::id)
                .distinct()
                .toList();
        Set<String> visibleWiki = wikiIds.isEmpty() ? Set.of() : wikiDocuments.available(user.getName(), wikiIds);
        Map<UUID, String> ticketTitles = ticketIds.isEmpty()
                ? Map.of()
                : tickets.openable(user.id(), ticketIds).stream()
                        .collect(Collectors.toMap(
                                OpenableTicket::ticketId, OpenableTicket::title, (first, second) -> first));
        List<Source> visible = new ArrayList<>();
        for (Source source : storedSources) {
            if (WIKI.equals(source.type())) {
                if (visibleWiki.contains(source.id())) {
                    visible.add(source);
                }
            } else {
                UUID id = uuid(source.id());
                String title = id == null ? null : ticketTitles.get(id);
                if (title != null) {
                    visible.add(new Source(TICKET, source.id(), title, source.similarity()));
                }
            }
        }
        return visible;
    }

    private List<Source> readSources(String raw) {
        JsonNode items;
        try {
            items = raw == null ? null : json.readTree(raw);
        } catch (JsonProcessingException unreadable) {
            return List.of();
        }
        if (items == null || !items.isArray()) {
            return List.of();
        }
        List<Source> sources = new ArrayList<>();
        for (JsonNode item : items) {
            String type = item.path("type").asText();
            JsonNode id = item.path("id");
            if (!(id.isTextual() || id.isIntegralNumber()) || id.asText().isBlank()) {
                continue;
            }
            String title = item.path("title").asText("");
            if (TICKET.equals(type) || (WIKI.equals(type) && !title.isBlank())) {
                JsonNode storedSimilarity = item.path("similarity");
                double score = storedSimilarity.asDouble(Double.NaN);
                BigDecimal similarity = storedSimilarity.isNumber() && score >= 0 && score <= 1
                        ? storedSimilarity.decimalValue()
                        : null;
                sources.add(new Source(type, id.asText(), title, similarity));
            }
        }
        return sources;
    }

    private static Pageable pageable(IssueAssistQuery query) {
        try {
            int page = query.page() == null ? 0 : Integer.parseInt(query.page());
            int size = query.size() == null ? SuggestionResultServiceImpl.DEFAULT_SIZE : Integer.parseInt(query.size());
            if (page < 0 || size < 1 || size > SuggestionResultServiceImpl.MAX_SIZE) {
                throw invalidFilter();
            }
            return PageRequest.of(page, size, SuggestionResultServiceImpl.ORDER);
        } catch (NumberFormatException malformed) {
            throw invalidFilter();
        }
    }

    private static UUID projectFilter(String value) {
        if (value == null) {
            return null;
        }
        UUID projectId = uuid(value);
        if (projectId == null || !projectId.toString().equalsIgnoreCase(value)) {
            throw invalidFilter();
        }
        return projectId;
    }

    private static UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static IssueOutcome outcomeFilter(String value) {
        try {
            IssueOutcome outcome = value == null ? null : IssueOutcome.valueOf(value);
            if (outcome == IssueOutcome.CLOSED_IN_JIRA) {
                throw invalidFilter();
            }
            return outcome;
        } catch (IllegalArgumentException malformed) {
            throw invalidFilter();
        }
    }

    private static InvalidHistoryFilterException invalidFilter() {
        return new InvalidHistoryFilterException("MSG06");
    }

    private static FieldMessageCodeException forbidden() {
        return new FieldMessageCodeException(HttpStatus.FORBIDDEN, "MSG08", Map.of(), null);
    }

    private static NotFoundException notFound() {
        return new NotFoundException("MSG04", Map.of());
    }
}
