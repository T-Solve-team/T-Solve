package vn.tsolve.project.service.impl;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.ActivateProjectRequest;
import vn.tsolve.project.dto.MembersSource;
import vn.tsolve.project.dto.ProjectActivationResult;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.SiteProjectList;
import vn.tsolve.project.dto.SiteProjectRow;
import vn.tsolve.project.dto.SiteProjectRow.State;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.service.JiraSyncRequests;
import vn.tsolve.project.service.ProjectSiteService;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.service.TrackerProjectService;

@Service
public class ProjectSiteServiceImpl implements ProjectSiteService {
    private static final Logger log = LoggerFactory.getLogger(ProjectSiteServiceImpl.class);
    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Z][A-Z0-9_]*");
    private static final String MSG04 = "MSG04";
    private static final String MSG06 = "MSG06";
    private static final String MSG48 = "MSG48";
    private static final String MSG_ALREADY_ACTIVE = "MSG_NEW_PI_7";
    private static final String TRACKER_NAME = "Jira";
    private static final Comparator<String> C_COLLATION = (first, second) ->
            Arrays.compareUnsigned(first.getBytes(StandardCharsets.UTF_8), second.getBytes(StandardCharsets.UTF_8));

    private final TenantScope scope;
    private final TrackerProjectService tracker;
    private final ProjectSettingsRepository settings;
    private final ProjectStateResolver stateResolver;
    private final AuditService audit;
    private final TransactionTemplate writeTransaction;
    private final JiraSyncRequests syncRequests;
    private final ProjectMembers members;

    public ProjectSiteServiceImpl(
            TenantScope scope,
            TrackerProjectService tracker,
            ProjectSettingsRepository settings,
            ProjectStateResolver stateResolver,
            AuditService audit,
            PlatformTransactionManager transactionManager,
            JiraSyncRequests syncRequests,
            ProjectMembers members) {
        this.scope = scope;
        this.tracker = tracker;
        this.settings = settings;
        this.stateResolver = stateResolver;
        this.audit = audit;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        // Pinned so a concurrent insert or reactivation sees the committed row after waiting on a lock (W-E1).
        this.writeTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.syncRequests = syncRequests;
        this.members = members;
    }

    // No transaction: Jira calls must stay outside database transactions (NFR 2, AC-013.6).
    @Override
    public SiteProjectList listSiteProjects() {
        requireActiveAdmin();
        TrackerProjectList jira = tracker.listProjects();
        if (jira == null || jira.outcome() != Outcome.FOUND) {
            throw new ProjectTrackerUnavailableException();
        }
        List<ProjectDetailRow> stored = settings.findAllDetails();
        Map<String, ProjectDetailRow> byKey = new HashMap<>();
        for (ProjectDetailRow row : stored) {
            byKey.put(row.jiraProjectKey(), row);
        }

        List<SiteProjectRow> rows = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (TrackerProjectRef ref : jira.projects()) {
            seenKeys.add(ref.key());
            ProjectDetailRow match = byKey.get(ref.key());
            if (match == null) {
                rows.add(new SiteProjectRow(
                        ref.key(),
                        ref.name(),
                        ref.categoryName(),
                        State.NOT_IN_TSOLVE,
                        false,
                        null,
                        null,
                        List.of(),
                        null));
            } else {
                rows.add(toRow(match, ref.name(), ref.categoryName(), false));
            }
        }
        for (ProjectDetailRow row : stored) {
            if (row.settings().status() == ProjectStatus.ACTIVE && !seenKeys.contains(row.jiraProjectKey())) {
                rows.add(toRow(row, null, null, true));
            }
        }
        rows.sort(Comparator.comparing(SiteProjectRow::jiraProjectKey, C_COLLATION));
        return new SiteProjectList(rows, MembersSource.of(members.fromJira()));
    }

    // Jira lookup happens outside any transaction; the write + audit commit in one transaction before sync (AC-014.4).
    @Override
    public ProjectActivationResult activateProject(ActivateProjectRequest request) {
        UUID caller = requireActiveAdmin();
        String key = request.jiraProjectKey().strip().toUpperCase(Locale.ROOT);
        if (!KEY_FORMAT.matcher(key).matches()) {
            throw new BusinessRuleException(MSG48, Map.of("tracker_name", TRACKER_NAME));
        }

        Optional<ProjectDetailRow> requested = settings.findDetailByJiraProjectKey(key);
        requested.ifPresent(ProjectSiteServiceImpl::refuseIfActive);

        TrackerProjectLookup jira = readJiraProject(key);
        String canonicalKey = jira.key();
        checkCanonical(key, canonicalKey, requested, settings::findDetailByJiraProjectKey);

        ProjectActivationResult result;
        try {
            result = writeTransaction.execute(tx -> {
                if (!settings.isActiveAdmin(caller)) {
                    throw new ProjectAccessDeniedException();
                }
                Optional<ProjectDetailRow> existing = recheckDetails(key, canonicalKey);
                UUID projectId;
                boolean created;
                if (existing.isPresent()) {
                    projectId = existing.get().settings().projectId();
                    if (settings.reactivateProject(projectId, canonicalKey) == 0) {
                        throw alreadyActive();
                    }
                    created = false;
                } else {
                    projectId = settings.insertActivatedProject(canonicalKey)
                            .orElseThrow(ProjectSiteServiceImpl::alreadyActive);
                    created = true;
                }
                audit.record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "PROJECT",
                        projectId,
                        Map.of("operation", "ACTIVATE", "jiraProjectKey", canonicalKey));
                ProjectDetailRow saved =
                        settings.findDetailByProjectId(projectId).orElseThrow();
                return new ProjectActivationResult(toRow(saved, null, null, false), created);
            });
        } catch (DuplicateKeyException error) {
            if (!String.valueOf(error.getMostSpecificCause().getMessage()).contains("uq_project_jira_key")) {
                throw error;
            }
            throw alreadyActive();
        }

        try {
            syncRequests.requestRun();
        } catch (RuntimeException failure) {
            // AC-014.5: the Project id only, no message or other detail
            log.warn(
                    "Post-activation Jira sync request failed for Project {}",
                    result.project().projectId());
        }
        return result;
    }

    @Override
    public SiteProjectRow deactivateProject(UUID projectId) {
        UUID caller = requireActiveAdmin();
        return writeTransaction.execute(tx -> {
            if (!settings.isActiveAdmin(caller)) {
                throw new ProjectAccessDeniedException();
            }
            settings.findDetailByProjectId(projectId).orElseThrow(() -> new NotFoundException(MSG04, Map.of()));
            settings.lockProject(projectId);
            ProjectDetailRow locked =
                    settings.findDetailByProjectId(projectId).orElseThrow(() -> new NotFoundException(MSG04, Map.of()));
            if (locked.settings().status() != ProjectStatus.ACTIVE) {
                throw new BusinessRuleException(MSG06, Map.of());
            }
            if (settings.deactivateProject(projectId) == 0) {
                throw new BusinessRuleException(MSG06, Map.of());
            }
            audit.record(
                    AuditAction.TRACKER_CONFIGURATION_CHANGE,
                    "PROJECT",
                    projectId,
                    Map.of("operation", "DEACTIVATE", "jiraProjectKey", locked.jiraProjectKey()));
            ProjectDetailRow saved = settings.findDetailByProjectId(projectId).orElseThrow();
            return toRow(saved, null, null, false);
        });
    }

    private UUID requireActiveAdmin() {
        scope.currentWorkspaceId();
        UUID caller = TSolveUser.current().map(TSolveUser::id).orElseThrow(ProjectAccessDeniedException::new);
        if (!settings.isActiveAdmin(caller)) {
            throw new ProjectAccessDeniedException();
        }
        return caller;
    }

    private TrackerProjectLookup readJiraProject(String key) {
        TrackerProjectLookup jira = tracker.findProject(key);
        if (jira == null || jira.outcome() == Outcome.UNAVAILABLE) {
            throw new ProjectTrackerUnavailableException();
        }
        if (jira.outcome() != Outcome.FOUND) {
            throw new BusinessRuleException(MSG48, Map.of("tracker_name", TRACKER_NAME));
        }
        return jira;
    }

    private Optional<ProjectDetailRow> recheckDetails(String key, String canonicalKey) {
        Optional<ProjectDetailRow> requested = lockedDetail(key);
        requested.ifPresent(ProjectSiteServiceImpl::refuseIfActive);
        return checkCanonical(key, canonicalKey, requested, this::lockedDetail);
    }

    private Optional<ProjectDetailRow> lockedDetail(String key) {
        Optional<ProjectDetailRow> found = settings.findDetailByJiraProjectKey(key);
        if (found.isEmpty()) {
            return found;
        }
        UUID projectId = found.get().settings().projectId();
        settings.lockProject(projectId);
        return settings.findDetailByProjectId(projectId);
    }

    private static Optional<ProjectDetailRow> checkCanonical(
            String key,
            String canonicalKey,
            Optional<ProjectDetailRow> requested,
            Function<String, Optional<ProjectDetailRow>> find) {
        if (key.equals(canonicalKey)) {
            return requested;
        }
        Optional<ProjectDetailRow> canonical = find.apply(canonicalKey);
        canonical.ifPresent(row -> {
            refuseIfActive(row);
            if (requested.isPresent()
                    && !requested
                            .get()
                            .settings()
                            .projectId()
                            .equals(row.settings().projectId())) {
                throw alreadyActive();
            }
        });
        return canonical.or(() -> requested);
    }

    private static void refuseIfActive(ProjectDetailRow row) {
        if (row.settings().status() == ProjectStatus.ACTIVE) {
            throw alreadyActive();
        }
    }

    private static BusinessRuleException alreadyActive() {
        return new BusinessRuleException(MSG_ALREADY_ACTIVE, Map.of());
    }

    private SiteProjectRow toRow(ProjectDetailRow detail, String name, String categoryName, boolean notInJira) {
        ProjectState state = stateResolver.state(detail.settings());
        WaitingReasonResponse waitingReason = WaitingReasonResponse.from(
                stateResolver.waitingReason(detail.settings()).orElse(null));
        return new SiteProjectRow(
                detail.jiraProjectKey(),
                name,
                categoryName,
                toSiteState(state),
                notInJira,
                detail.settings().projectId(),
                detail.departmentName(),
                stateResolver.projectManagerNames(detail.settings().projectId()),
                waitingReason);
    }

    private static State toSiteState(ProjectState state) {
        return switch (state) {
            case ACTIVE -> State.ACTIVE;
            case WAITING_TO_COMPLETE -> State.WAITING_TO_COMPLETE;
            case REMOVED -> State.REMOVED;
        };
    }
}
