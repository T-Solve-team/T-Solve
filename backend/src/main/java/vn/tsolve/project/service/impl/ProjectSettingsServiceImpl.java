package vn.tsolve.project.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.ProjectIssueTypeResponse;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.InvalidProjectSettingsException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectAssistHistoryRepository;
import vn.tsolve.project.repository.ProjectIssueTypeRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.project.service.ProjectSettingsService;
import vn.tsolve.review.dto.NeedsUpdateDefaultValues;
import vn.tsolve.review.service.NeedsUpdateDefaultsReader;
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.dto.TrackerIssueTypes;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerStatus;
import vn.tsolve.tracker.service.TrackerProjectService;

@Service
public class ProjectSettingsServiceImpl implements ProjectSettingsService {
    private static final int DEFAULT_REVIEW_RANGE = 3;
    private static final String ISSUE_TYPE_IDS = "issueTypeIds";
    private static final BigDecimal MAX_INT = BigDecimal.valueOf(Integer.MAX_VALUE);
    private static final List<BigDecimal> ALLOWED_THRESHOLDS = List.of(
            new BigDecimal("0.50"),
            new BigDecimal("0.55"),
            new BigDecimal("0.60"),
            new BigDecimal("0.65"),
            new BigDecimal("0.70"),
            new BigDecimal("0.75"),
            new BigDecimal("0.80"),
            new BigDecimal("0.85"),
            new BigDecimal("0.90"),
            new BigDecimal("0.95"));

    private final TenantScope scope;
    private final ProjectSettingsRepository repository;
    private final ProjectIssueTypeRepository issueTypes;
    private final ProjectAssistHistoryRepository assistHistory;
    private final ProjectPeople people;
    private final TrackerProjectService tracker;
    private final AuditService audit;
    private final TransactionTemplate writeTransaction;
    private final ProjectSettingsResponse.Defaults defaults;

    public ProjectSettingsServiceImpl(
            TenantScope scope,
            ProjectSettingsRepository repository,
            ProjectIssueTypeRepository issueTypes,
            ProjectAssistHistoryRepository assistHistory,
            ProjectPeople people,
            TrackerProjectService tracker,
            AuditService audit,
            PlatformTransactionManager transactionManager,
            TriageProperties triageProperties,
            NeedsUpdateDefaultsReader needsUpdateDefaults) {
        this.scope = scope;
        this.repository = repository;
        this.issueTypes = issueTypes;
        this.assistHistory = assistHistory;
        this.people = people;
        this.tracker = tracker;
        this.audit = audit;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.writeTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.defaults = readDefaults(triageProperties, needsUpdateDefaults);
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectSettingsResponse getSettings(UUID projectId) {
        ProjectDetailRow project = requireAuthorizedProject(projectId);
        return toResponse(project, storedIssueTypeIds(projectId));
    }

    // Not @Transactional: no Jira call runs inside a database transaction.
    @Override
    public List<ProjectIssueTypeResponse> listIssueTypes(UUID projectId) {
        ProjectDetailRow project = requireAuthorizedProject(projectId);
        return readIssueTypes(project.jiraProjectKey()).stream()
                .map(type -> new ProjectIssueTypeResponse(
                        type.id(), type.name(), type.ref().standard()))
                .toList();
    }

    // No outer @Transactional: the Jira reads for automatic closing (W7) and for changed issue types (AC-024.3) run
    // before the write transaction.
    @Override
    public ProjectSettingsResponse updateSettings(UUID projectId, ProjectSettingsRequest request) {
        ProjectDetailRow current = requireAuthorizedProject(projectId);
        if (current.settings().status() == ProjectStatus.REMOVED) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        ValidatedSettings validated = validate(projectId, request);
        if (!current.settings().autoCloseEnabled() && validated.autoCloseEnabled()) {
            verifyJiraHasDoneStatus(current.jiraProjectKey());
        }
        Map<String, String> issueTypeNames =
                checkIssueTypes(current.jiraProjectKey(), storedIssueTypeIds(projectId), validated.issueTypeIds());
        return writeTransaction.execute(tx -> {
            repository.lockProject(projectId);
            ProjectDetailRow locked = requireAuthorizedProject(projectId);
            if (locked.settings().status() == ProjectStatus.REMOVED) {
                throw new BusinessRuleException("MSG06", Map.of());
            }
            if (validated.defaultResolverId() != null
                    && !people.resolvers(projectId).contains(validated.defaultResolverId())) {
                throw new InvalidFieldsException(
                        List.of(new ProblemDetails.FieldError("defaultResolverId", "MSG_NEW_PI_4", Map.of())));
            }
            Map<String, Map<String, Object>> changes = diff(locked, validated);
            List<String> storedIssueTypeIds = storedIssueTypeIds(projectId);
            boolean issueTypesChanged = !sameIds(storedIssueTypeIds, validated.issueTypeIds());
            if (issueTypesChanged) {
                changes.put(
                        ISSUE_TYPE_IDS,
                        beforeAfter(
                                names(storedIssueTypeIds, issueTypeNames),
                                names(validated.issueTypeIds(), issueTypeNames)));
            }
            if (changes.isEmpty()) {
                return toResponse(locked, storedIssueTypeIds);
            }
            repository.updateSettings(
                    projectId,
                    validated.assistEnabled(),
                    validated.confidenceThreshold(),
                    validated.autoCloseEnabled(),
                    validated.reminderHours(),
                    validated.closeHours(),
                    validated.defaultResolverId(),
                    validated.helpfulRate(),
                    validated.minRatings(),
                    validated.wrongMarks(),
                    validated.wrongDays(),
                    validated.reviewRange());
            if (issueTypesChanged) {
                issueTypes.update(projectId, validated.issueTypeIds());
            }
            if (changes.containsKey("confidenceThreshold")) {
                assistHistory.recordThresholdChange(
                        projectId, locked.settings().confidenceThreshold(), validated.confidenceThreshold());
            }
            Map<String, Object> auditDetails = new LinkedHashMap<>();
            auditDetails.put("operation", "SETTINGS");
            auditDetails.put("changes", changes);
            audit.record(AuditAction.TRACKER_CONFIGURATION_CHANGE, "PROJECT", projectId, auditDetails);
            ProjectDetailRow updated = repository
                    .findDetailByProjectId(projectId)
                    .orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
            return toResponse(updated, storedIssueTypeIds(projectId));
        });
    }

    private ProjectDetailRow requireAuthorizedProject(UUID projectId) {
        scope.currentWorkspaceId();
        ProjectDetailRow project =
                repository.findDetailByProjectId(projectId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        UUID caller = TSolveUser.current()
                .map(TSolveUser::id)
                .orElseThrow(() -> new AccessDeniedException("No signed-in user"));
        if (!people.isProjectManager(caller, projectId) && !repository.isActiveAdmin(caller)) {
            throw new AccessDeniedException("Not a Project Manager of this Project or an Active Admin");
        }
        return project;
    }

    private ValidatedSettings validate(UUID projectId, ProjectSettingsRequest request) {
        if (request == null
                || request.assistEnabled() == null
                || request.autoClose() == null
                || request.autoClose().enabled() == null) {
            throw new InvalidProjectSettingsException();
        }
        List<ProblemDetails.FieldError> errors = new ArrayList<>();

        BigDecimal threshold = normalizeThreshold(request.confidenceThreshold(), errors);
        Integer reminderHours =
                validateAutoCloseHour(request.autoClose().reminderHours(), 2, "autoClose.reminderHours", errors);
        Integer closeHours = validateAutoCloseHour(request.autoClose().closeHours(), 1, "autoClose.closeHours", errors);
        if (reminderHours != null && closeHours != null && reminderHours + closeHours > 40) {
            errors.add(new ProblemDetails.FieldError("autoClose.closeHours", "MSG_NEW_PI_2", Map.of()));
        }

        UUID defaultResolverId = request.defaultResolverId();
        if (defaultResolverId != null && !people.resolvers(projectId).contains(defaultResolverId)) {
            errors.add(new ProblemDetails.FieldError("defaultResolverId", "MSG_NEW_PI_4", Map.of()));
        }

        ProjectSettingsRequest.NeedsUpdate needsUpdate = request.needsUpdate();
        BigDecimal helpfulRate = needsUpdate == null ? null : validateHelpfulRate(needsUpdate.helpfulRate(), errors);
        Integer minRatings = needsUpdate == null
                ? null
                : validateOptionalWholeRange(
                        needsUpdate.minRatings(), 1, 100, "needsUpdate.minRatings", "minRatings", errors);
        Integer wrongMarks = needsUpdate == null
                ? null
                : validateOptionalWholeRange(
                        needsUpdate.wrongMarks(), 1, 100, "needsUpdate.wrongMarks", "wrongMarks", errors);
        Integer wrongDays = needsUpdate == null
                ? null
                : validateOptionalWholeRange(
                        needsUpdate.wrongDays(), 1, 365, "needsUpdate.wrongDays", "wrongDays", errors);

        Integer reviewRange = validateReviewRange(request.reviewRange(), errors);
        List<String> issueTypeIds = validateIssueTypeIds(request.issueTypeIds(), errors);

        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        return new ValidatedSettings(
                request.assistEnabled(),
                threshold,
                request.autoClose().enabled(),
                reminderHours,
                closeHours,
                defaultResolverId,
                helpfulRate,
                minRatings,
                wrongMarks,
                wrongDays,
                reviewRange,
                issueTypeIds);
    }

    private List<String> storedIssueTypeIds(UUID projectId) {
        return issueTypes.find(projectId).orElse(null);
    }

    private List<TrackerIssueType> readIssueTypes(String jiraProjectKey) {
        TrackerIssueTypes read = tracker.issueTypes(jiraProjectKey);
        if (read == null || read.outcome() != Outcome.FOUND) {
            throw new ProjectTrackerUnavailableException();
        }
        return read.types();
    }

    /**
     * Checks a changed list against the types Jira has now and answers their names by id for the audit entry; an
     * unchanged list or the default makes no Jira call (AC-024.3 to AC-024.5).
     */
    private Map<String, String> checkIssueTypes(String jiraProjectKey, List<String> stored, List<String> chosen) {
        Map<String, String> names = new LinkedHashMap<>();
        if (chosen == null || sameIds(stored, chosen)) {
            return names;
        }
        for (TrackerIssueType type : readIssueTypes(jiraProjectKey)) {
            names.put(type.id(), type.name());
        }
        if (!names.keySet().containsAll(chosen)) {
            throw new InvalidFieldsException(
                    List.of(new ProblemDetails.FieldError(ISSUE_TYPE_IDS, "MSG_NEW_PI_15", Map.of())));
        }
        return names;
    }

    private static List<String> validateIssueTypeIds(List<String> raw, List<ProblemDetails.FieldError> errors) {
        if (raw == null) {
            return null;
        }
        if (raw.isEmpty()) {
            errors.add(new ProblemDetails.FieldError(ISSUE_TYPE_IDS, "MSG01", Map.of("field_name", ISSUE_TYPE_IDS)));
        }
        return new ArrayList<>(new LinkedHashSet<>(raw));
    }

    // The order of the ids means nothing; null is the default of P19 and differs from every list.
    private static boolean sameIds(List<String> before, List<String> after) {
        if (before == null || after == null) {
            return before == after;
        }
        return new HashSet<>(before).equals(new HashSet<>(after));
    }

    // The names of the audit entry (AC-024.3); an id Jira no longer has stays an id.
    private static Object names(List<String> ids, Map<String, String> names) {
        return ids == null
                ? "Default"
                : ids.stream().map(id -> names.getOrDefault(id, id)).toList();
    }

    private void verifyJiraHasDoneStatus(String jiraProjectKey) {
        TrackerProjectLookup lookup = tracker.findProject(jiraProjectKey);
        if (lookup == null || lookup.outcome() != Outcome.FOUND) {
            throw new ProjectTrackerUnavailableException();
        }
        if (lookup.statuses().stream().noneMatch(TrackerStatus::done)) {
            throw new BusinessRuleException("MSG_NEW_PI_5", Map.of("project_key", jiraProjectKey));
        }
    }

    private static BigDecimal normalizeThreshold(BigDecimal raw, List<ProblemDetails.FieldError> errors) {
        if (raw == null) {
            return null;
        }
        for (BigDecimal allowed : ALLOWED_THRESHOLDS) {
            if (raw.compareTo(allowed) == 0) {
                return allowed;
            }
        }
        errors.add(new ProblemDetails.FieldError("confidenceThreshold", "MSG_NEW_PI_1", Map.of()));
        return null;
    }

    private static Integer validateAutoCloseHour(
            BigDecimal raw, int min, String field, List<ProblemDetails.FieldError> errors) {
        if (raw == null
                || !isWholeNumber(raw)
                || raw.compareTo(BigDecimal.valueOf(min)) < 0
                || raw.compareTo(BigDecimal.valueOf(40)) > 0) {
            errors.add(new ProblemDetails.FieldError(field, "MSG_NEW_PI_2", Map.of()));
            return null;
        }
        return raw.intValueExact();
    }

    private static BigDecimal validateHelpfulRate(BigDecimal raw, List<ProblemDetails.FieldError> errors) {
        if (raw == null) {
            return null;
        }
        BigDecimal stripped = raw.stripTrailingZeros();
        if (stripped.scale() > 2 || raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(BigDecimal.ONE) > 0) {
            errors.add(new ProblemDetails.FieldError(
                    "needsUpdate.helpfulRate",
                    "MSG_NEW_PI_3",
                    Map.of("field_name", "helpfulRate", "min", "0.00", "max", "1.00")));
            return null;
        }
        return stripped.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static Integer validateOptionalWholeRange(
            BigDecimal raw, int min, int max, String field, String fieldName, List<ProblemDetails.FieldError> errors) {
        if (raw == null) {
            return null;
        }
        if (!isWholeNumber(raw)
                || raw.compareTo(BigDecimal.valueOf(min)) < 0
                || raw.compareTo(BigDecimal.valueOf(max)) > 0) {
            errors.add(new ProblemDetails.FieldError(
                    field, "MSG_NEW_PI_3", Map.of("field_name", fieldName, "min", min, "max", max)));
            return null;
        }
        return raw.intValueExact();
    }

    private static Integer validateReviewRange(BigDecimal raw, List<ProblemDetails.FieldError> errors) {
        if (raw == null) {
            errors.add(new ProblemDetails.FieldError("reviewRange", "MSG01", Map.of("field_name", "reviewRange")));
            return null;
        }
        if (!isWholeNumber(raw) || raw.compareTo(BigDecimal.ONE) < 0 || raw.compareTo(MAX_INT) > 0) {
            errors.add(new ProblemDetails.FieldError("reviewRange", "MSG44", Map.of()));
            return null;
        }
        return raw.intValueExact();
    }

    private static boolean isWholeNumber(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= 0;
    }

    private static Map<String, Map<String, Object>> diff(ProjectDetailRow current, ValidatedSettings next) {
        ProjectSettingsRow s = current.settings();
        int currentReviewRange = current.reviewRange() == null ? DEFAULT_REVIEW_RANGE : current.reviewRange();
        Map<String, Map<String, Object>> changes = new LinkedHashMap<>();
        putIfChanged(changes, "assistEnabled", s.assistEnabled(), next.assistEnabled());
        putIfDecimalChanged(changes, "confidenceThreshold", s.confidenceThreshold(), next.confidenceThreshold());
        putIfChanged(changes, "autoClose.enabled", s.autoCloseEnabled(), next.autoCloseEnabled());
        putIfChanged(changes, "autoClose.reminderHours", s.autoCloseReminderHours(), next.reminderHours());
        putIfChanged(changes, "autoClose.closeHours", s.autoCloseCloseHours(), next.closeHours());
        putIfChanged(changes, "defaultResolverId", s.defaultResolverId(), next.defaultResolverId());
        putIfDecimalChanged(changes, "needsUpdate.helpfulRate", s.needsUpdateHelpfulRate(), next.helpfulRate());
        putIfChanged(changes, "needsUpdate.minRatings", s.needsUpdateMinRatings(), next.minRatings());
        putIfChanged(changes, "needsUpdate.wrongMarks", s.needsUpdateWrongMarks(), next.wrongMarks());
        putIfChanged(changes, "needsUpdate.wrongDays", s.needsUpdateWrongDays(), next.wrongDays());
        putIfChanged(changes, "reviewRange", currentReviewRange, next.reviewRange());
        return changes;
    }

    private static void putIfChanged(
            Map<String, Map<String, Object>> changes, String key, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changes.put(key, beforeAfter(before, after));
        }
    }

    private static void putIfDecimalChanged(
            Map<String, Map<String, Object>> changes, String key, BigDecimal before, BigDecimal after) {
        boolean same =
                (before == null && after == null) || (before != null && after != null && before.compareTo(after) == 0);
        if (!same) {
            changes.put(key, beforeAfter(before, after));
        }
    }

    private static Map<String, Object> beforeAfter(Object before, Object after) {
        Map<String, Object> pair = new LinkedHashMap<>();
        pair.put("before", before);
        pair.put("after", after);
        return pair;
    }

    private ProjectSettingsResponse toResponse(ProjectDetailRow detail, List<String> issueTypeIds) {
        ProjectSettingsRow s = detail.settings();
        int reviewRange = detail.reviewRange() == null ? DEFAULT_REVIEW_RANGE : detail.reviewRange();
        return new ProjectSettingsResponse(
                s.assistEnabled(),
                s.confidenceThreshold(),
                new ProjectSettingsResponse.AutoClose(
                        s.autoCloseEnabled(), s.autoCloseReminderHours(), s.autoCloseCloseHours()),
                s.defaultResolverId(),
                new ProjectSettingsResponse.NeedsUpdate(
                        s.needsUpdateHelpfulRate(),
                        s.needsUpdateMinRatings(),
                        s.needsUpdateWrongMarks(),
                        s.needsUpdateWrongDays()),
                reviewRange,
                issueTypeIds,
                defaults);
    }

    private static ProjectSettingsResponse.Defaults readDefaults(
            TriageProperties triageProperties, NeedsUpdateDefaultsReader needsUpdateDefaults) {
        BigDecimal confidence = BigDecimal.valueOf(triageProperties.minSimilarity());
        NeedsUpdateDefaultValues values = needsUpdateDefaults.defaults();
        return new ProjectSettingsResponse.Defaults(
                confidence, values.helpfulRate(), values.minRatings(), values.wrongMarks(), values.wrongDays());
    }

    private record ValidatedSettings(
            boolean assistEnabled,
            BigDecimal confidenceThreshold,
            boolean autoCloseEnabled,
            int reminderHours,
            int closeHours,
            UUID defaultResolverId,
            BigDecimal helpfulRate,
            Integer minRatings,
            Integer wrongMarks,
            Integer wrongDays,
            int reviewRange,
            List<String> issueTypeIds) {}
}
