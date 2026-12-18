package vn.tsolve.knowledgegap.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapListQuery;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.GapScope;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapExampleResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.mapper.KnowledgeGapMapper;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

@Service
@Transactional(readOnly = true)
public class KnowledgeGapQueryServiceImpl implements KnowledgeGapQueryService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeGapQueryServiceImpl.class);
    private static final Duration RECENT_WINDOW = Duration.ofDays(30);
    private static final int ASSIGNEE_SEARCH_LIMIT = 20;
    private static final String NO_DEPARTMENT_LABEL = "No Department";
    private static final UUID SENTINEL_UUID = new UUID(0L, 0L);
    private static final Set<UUID> SENTINEL_SET = Set.of(SENTINEL_UUID);
    private static final Comparator<GapDepartmentResponse> DEPARTMENT_ORDER = Comparator.comparing(
                    GapDepartmentResponse::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(GapDepartmentResponse::name)
            .thenComparing(GapDepartmentResponse::id);

    private final KnowledgeGapTopicRepository topics;
    private final KnowledgeGapSignalRepository signals;
    private final GapScopeResolver scopeResolver;
    private final GapPorts gapPorts;
    private final AccountDirectory accountDirectory;
    private final UserListService userListService;
    private final KnowledgeGapMapper mapper;
    private final Clock clock;

    public KnowledgeGapQueryServiceImpl(
            KnowledgeGapTopicRepository topics,
            KnowledgeGapSignalRepository signals,
            GapScopeResolver scopeResolver,
            GapPorts gapPorts,
            AccountDirectory accountDirectory,
            UserListService userListService,
            KnowledgeGapMapper mapper,
            ObjectProvider<Clock> clock) {
        this.topics = topics;
        this.signals = signals;
        this.scopeResolver = scopeResolver;
        this.gapPorts = gapPorts;
        this.accountDirectory = accountDirectory;
        this.userListService = userListService;
        this.mapper = mapper;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    @Override
    public Page<KnowledgeGapResponse> list(TSolveUser user, GapListQuery query) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(query, "query");

        GapScope scope = scopeResolver.resolve(user);
        Instant now = Instant.now(clock);
        Instant since = now.minus(RECENT_WINDOW);
        LocalDate today = now.atZone(gapPorts.workspaceZone()).toLocalDate();

        boolean hasManagedDepartments = !scope.managedDepartmentIds().isEmpty();
        Set<UUID> managedDepartments = hasManagedDepartments ? scope.managedDepartmentIds() : SENTINEL_SET;
        GapStatus statusFilter = query.status().toGapStatus();
        boolean filterStatus = statusFilter != null;
        GapStatus statusParam = filterStatus ? statusFilter : GapStatus.OPEN;
        boolean filterDepartment = query.departmentId() != null;
        UUID departmentParam = filterDepartment ? query.departmentId() : SENTINEL_UUID;

        PageRequest paging = PageRequest.of(query.page(), query.size());
        // JPA takes an int offset; a valid, very distant page still answers empty with the actual total.
        if (paging.getOffset() > Integer.MAX_VALUE) {
            long total = topics.countVisible(
                    scope.knowledgeManager(),
                    scope.accountId(),
                    hasManagedDepartments,
                    managedDepartments,
                    filterStatus,
                    statusParam,
                    query.assignedToMe(),
                    query.noDepartment(),
                    filterDepartment,
                    departmentParam);
            return new PageImpl<>(List.of(), paging, total);
        }

        Page<KnowledgeGapTopicRepository.TopicRow> page = topics.findVisiblePage(
                scope.knowledgeManager(),
                scope.accountId(),
                hasManagedDepartments,
                managedDepartments,
                filterStatus,
                statusParam,
                query.assignedToMe(),
                query.noDepartment(),
                filterDepartment,
                departmentParam,
                since,
                paging);

        List<KnowledgeGapTopicRepository.TopicRow> rows = page.getContent();
        if (rows.isEmpty()) {
            return new PageImpl<>(List.of(), paging, page.getTotalElements());
        }

        Map<UUID, String> departmentNames = resolveDepartmentNames(rows, scope);
        Map<UUID, GapPersonResponse> assignees = resolveAssignees(rows);

        List<KnowledgeGapResponse> content = rows.stream()
                .map(row -> toResponse(
                        row.getTopic(), Math.toIntExact(row.getRecentCount()), today, departmentNames, assignees))
                .toList();
        return new PageImpl<>(content, paging, page.getTotalElements());
    }

    @Override
    public KnowledgeGapDetailResponse detail(TSolveUser user, String gapId) {
        Objects.requireNonNull(user, "user");
        UUID id = parseGapId(gapId);

        GapScope scope = scopeResolver.resolve(user);
        Instant now = Instant.now(clock);
        Instant since = now.minus(RECENT_WINDOW);
        LocalDate today = now.atZone(gapPorts.workspaceZone()).toLocalDate();

        boolean hasManagedDepartments = !scope.managedDepartmentIds().isEmpty();
        Set<UUID> managedDepartments = hasManagedDepartments ? scope.managedDepartmentIds() : SENTINEL_SET;

        KnowledgeGapTopicRepository.TopicRow row = topics.findVisibleById(
                        id,
                        scope.knowledgeManager(),
                        scope.accountId(),
                        hasManagedDepartments,
                        managedDepartments,
                        since)
                .orElseThrow(KnowledgeGapNotFoundException::new);

        KnowledgeGapTopic topic = row.getTopic();
        int recentCount = Math.toIntExact(row.getRecentCount());

        List<KnowledgeGapExampleResponse> examples =
                signals.findTop5ByTopicIdOrderByOccurredAtDescIdDesc(topic.getId()).stream()
                        .map(this::toExampleResponse)
                        .toList();

        GapDepartmentResponse department = resolveDepartment(topic.getDepartmentId(), scope);
        Map<UUID, DirectoryAccount> accounts = resolveAccounts(topic.getAssigneeId(), topic.getClosedBy());
        GapPersonResponse assignee = toAssignee(topic.getAssigneeId(), accounts);
        String closedBy = toCloserName(topic.getClosedBy(), accounts);
        KnowledgeGapLinkResponse link = toLink(topic.getLinkType(), topic.getLinkId(), topic.getLinkTitle());
        KnowledgeGapLinkResponse previousLink =
                toLink(topic.getPreviousLinkType(), topic.getPreviousLinkId(), topic.getPreviousLinkTitle());

        return mapper.toDetailResponse(
                topic,
                department,
                assignee,
                recentCount,
                isOverdue(topic, today),
                examples,
                closedBy,
                link,
                previousLink);
    }

    @Override
    public List<GapDepartmentResponse> departments(TSolveUser user) {
        Objects.requireNonNull(user, "user");

        GapScope scope = scopeResolver.resolve(user);
        Map<UUID, String> byId = new LinkedHashMap<>();

        if (scope.knowledgeManager()) {
            for (DepartmentRefResponse active : userListService.departments()) {
                if (active.departmentId() != null && active.name() != null) {
                    byId.putIfAbsent(active.departmentId(), active.name());
                }
            }
        }

        Set<UUID> scopedIds = new LinkedHashSet<>(scope.managedDepartmentIds());
        scopedIds.addAll(topics.findDistinctDepartmentIdsByAssigneeId(scope.accountId()));

        Set<UUID> unresolvedIds = new LinkedHashSet<>();
        for (UUID id : scopedIds) {
            if (id != null && !byId.containsKey(id)) {
                unresolvedIds.add(id);
            }
        }

        if (!unresolvedIds.isEmpty()) {
            Map<UUID, String> names = gapPorts.departmentNames(unresolvedIds);
            for (UUID id : unresolvedIds) {
                String name = names.get(id);
                if (name == null) {
                    name = scope.managedDepartmentNames().get(id);
                }
                if (name != null) {
                    byId.put(id, name);
                }
            }
        }

        List<GapDepartmentResponse> result = new ArrayList<>(byId.size() + 1);
        byId.entrySet().stream()
                .map(entry -> new GapDepartmentResponse(entry.getKey(), entry.getValue()))
                .sorted(DEPARTMENT_ORDER)
                .forEach(result::add);
        if (scope.knowledgeManager()) {
            result.add(new GapDepartmentResponse(null, NO_DEPARTMENT_LABEL));
        }
        return List.copyOf(result);
    }

    @Override
    public List<AssigneeOption> assignees(String q) {
        String normalized = q == null ? "" : q.trim();
        List<AssigneeOption> found = gapPorts.searchAssignees(normalized, ASSIGNEE_SEARCH_LIMIT);
        if (found == null || found.isEmpty()) {
            return List.of();
        }
        if (found.size() > ASSIGNEE_SEARCH_LIMIT) {
            return List.copyOf(found.subList(0, ASSIGNEE_SEARCH_LIMIT));
        }
        return List.copyOf(found);
    }

    private KnowledgeGapResponse toResponse(
            KnowledgeGapTopic topic,
            int recentCount,
            LocalDate today,
            Map<UUID, String> departmentNames,
            Map<UUID, GapPersonResponse> assignees) {
        UUID departmentId = topic.getDepartmentId();
        GapDepartmentResponse department = departmentId == null
                ? null
                : new GapDepartmentResponse(departmentId, departmentNames.getOrDefault(departmentId, ""));
        GapPersonResponse assignee = topic.getAssigneeId() == null ? null : assignees.get(topic.getAssigneeId());
        return mapper.toResponse(topic, department, assignee, recentCount, isOverdue(topic, today));
    }

    private KnowledgeGapExampleResponse toExampleResponse(KnowledgeGapSignal signal) {
        String issueKey = signal.getKind() == GapSignalKind.ISSUE ? signal.getSourceRef() : null;
        return mapper.toExampleResponse(signal, issueKey);
    }

    private GapDepartmentResponse resolveDepartment(UUID departmentId, GapScope scope) {
        if (departmentId == null) {
            return null;
        }
        Map<UUID, String> names = resolveDepartmentNamesForIds(Set.of(departmentId), scope);
        return new GapDepartmentResponse(departmentId, names.getOrDefault(departmentId, ""));
    }

    private Map<UUID, String> resolveDepartmentNames(List<KnowledgeGapTopicRepository.TopicRow> rows, GapScope scope) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (KnowledgeGapTopicRepository.TopicRow row : rows) {
            UUID departmentId = row.getTopic().getDepartmentId();
            if (departmentId != null) {
                ids.add(departmentId);
            }
        }
        return resolveDepartmentNamesForIds(ids, scope);
    }

    private Map<UUID, String> resolveDepartmentNamesForIds(Set<UUID> ids, GapScope scope) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> resolved = new LinkedHashMap<>(gapPorts.departmentNames(ids));
        for (UUID id : ids) {
            if (resolved.get(id) == null) {
                String fromScope = scope.managedDepartmentNames().get(id);
                if (fromScope != null) {
                    resolved.put(id, fromScope);
                } else {
                    log.debug("Unknown department id={}, using empty name", id);
                    resolved.put(id, "");
                }
            }
        }
        return resolved;
    }

    private Map<UUID, DirectoryAccount> resolveAccounts(UUID assigneeId, UUID closedById) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (assigneeId != null) {
            ids.add(assigneeId);
        }
        if (closedById != null) {
            ids.add(closedById);
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        return accountDirectory.findByIds(ids);
    }

    private GapPersonResponse toAssignee(UUID assigneeId, Map<UUID, DirectoryAccount> accounts) {
        if (assigneeId == null) {
            return null;
        }
        DirectoryAccount account = accounts.get(assigneeId);
        if (account == null) {
            log.debug("Unknown assignee id={}, using empty name", assigneeId);
            return new GapPersonResponse(assigneeId, "");
        }
        return new GapPersonResponse(assigneeId, displayName(account));
    }

    private String toCloserName(UUID closedById, Map<UUID, DirectoryAccount> accounts) {
        if (closedById == null) {
            return null;
        }
        DirectoryAccount account = accounts.get(closedById);
        if (account == null) {
            log.debug("Unknown closer id={}, using empty name", closedById);
            return "";
        }
        return displayName(account);
    }

    private static KnowledgeGapLinkResponse toLink(GapLinkType type, UUID id, String title) {
        if (type == null || id == null) {
            return null;
        }
        return new KnowledgeGapLinkResponse(type, id, title != null ? title : "");
    }

    private static boolean isOverdue(KnowledgeGapTopic topic, LocalDate today) {
        return topic.getStatus() == GapStatus.OPEN
                && topic.getDueDate() != null
                && topic.getDueDate().isBefore(today);
    }

    static UUID parseGapId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new KnowledgeGapNotFoundException();
        }
        try {
            UUID parsed = UUID.fromString(raw);
            if (!parsed.toString().equalsIgnoreCase(raw)) {
                throw new KnowledgeGapNotFoundException();
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            throw new KnowledgeGapNotFoundException();
        }
    }

    private Map<UUID, GapPersonResponse> resolveAssignees(List<KnowledgeGapTopicRepository.TopicRow> rows) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (KnowledgeGapTopicRepository.TopicRow row : rows) {
            UUID assigneeId = row.getTopic().getAssigneeId();
            if (assigneeId != null) {
                ids.add(assigneeId);
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, DirectoryAccount> accounts = accountDirectory.findByIds(ids);
        Map<UUID, GapPersonResponse> resolved = new LinkedHashMap<>();
        for (UUID assigneeId : ids) {
            DirectoryAccount account = accounts.get(assigneeId);
            if (account == null) {
                log.debug("Unknown assignee id={}, using empty name", assigneeId);
                resolved.put(assigneeId, new GapPersonResponse(assigneeId, ""));
            } else {
                resolved.put(assigneeId, new GapPersonResponse(assigneeId, displayName(account)));
            }
        }
        return resolved;
    }

    private static String displayName(DirectoryAccount account) {
        if (account.fullName() != null && !account.fullName().isBlank()) {
            return account.fullName();
        }
        return account.email() != null ? account.email() : "";
    }
}
