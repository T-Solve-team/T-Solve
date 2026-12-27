package vn.tsolve.project.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.exception.NotProjectMemberCandidateException;
import vn.tsolve.identity.exception.NotProjectMemberException;
import vn.tsolve.identity.exception.OnlyProjectManagerException;
import vn.tsolve.identity.exception.ProjectMembersFromJiraException;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.project.dto.AddProjectMembersRequest;
import vn.tsolve.project.dto.MemberCandidateResponse;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.service.JiraSyncRequests;
import vn.tsolve.project.service.ProjectMemberChangeService;
import vn.tsolve.project.service.ProjectPeople;

@Service
public class ProjectMemberChangeServiceImpl implements ProjectMemberChangeService {
    private static final Logger log = LoggerFactory.getLogger(ProjectMemberChangeServiceImpl.class);
    private static final int CANDIDATE_LIMIT = 20;
    private static final int SEARCH_MAX = 100;
    private static final String MSG04 = "MSG04";
    private static final String MSG06 = "MSG06";
    private static final String MSG_ONLY_PROJECT_MANAGER = "MSG_NEW_PI_12";
    private static final String MSG_MEMBERS_FROM_JIRA = "MSG_NEW_PI_13";
    private static final String PROJECT = "PROJECT";

    private final TenantScope scope;
    private final ProjectMembers members;
    private final ProjectMemberRepository repository;
    private final ProjectSettingsRepository settings;
    private final ProjectPeople people;
    private final AuditService audit;
    private final NotificationService notifications;
    private final JiraSyncRequests syncRequests;
    private final TransactionTemplate writeTransaction;

    public ProjectMemberChangeServiceImpl(
            TenantScope scope,
            ProjectMembers members,
            ProjectMemberRepository repository,
            ProjectSettingsRepository settings,
            ProjectPeople people,
            AuditService audit,
            NotificationService notifications,
            JiraSyncRequests syncRequests,
            PlatformTransactionManager transactionManager) {
        this.scope = scope;
        this.members = members;
        this.repository = repository;
        this.settings = settings;
        this.people = people;
        this.audit = audit;
        this.notifications = notifications;
        this.syncRequests = syncRequests;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        // Pinned so every check after a wait on a lock sees the committed rows (AC-023.11).
        this.writeTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Override
    public List<MemberCandidateResponse> listCandidates(UUID projectId, ProjectMemberResponse.Role role, String q) {
        Caller caller = requirePermittedCaller(projectId);
        String search = q == null ? "" : q.strip();
        if (search.length() > SEARCH_MAX) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG02", Map.of("field_name", "Search", "max_length", SEARCH_MAX), "q");
        }
        caller.requireMayChange(toProjectRole(role));
        return members.candidates(projectId, toProjectRole(role), search, CANDIDATE_LIMIT).stream()
                .map(row -> new MemberCandidateResponse(row.accountId(), row.fullName(), row.email()))
                .toList();
    }

    @Override
    public List<ProjectMemberResponse> addMembers(UUID projectId, AddProjectMembersRequest request) {
        ProjectRole role = toProjectRole(request.role());
        List<ProjectMemberResponse> result = writeTransaction.execute(tx -> {
            Caller caller = requirePermittedCaller(projectId);
            caller.requireMayChange(role);
            requireActive(caller.project());
            translateRefusals(caller.project(), () -> {
                members.add(projectId, role, request.userIds());
                return role;
            });
            requireStillActive(projectId);

            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("added", request.userIds());
            detail.put("role", role.name());
            audit.record(AuditAction.PROJECT_MEMBER_CHANGE, PROJECT, projectId, detail);
            return repository.members(projectId);
        });
        requestRunAfterManagerChange(projectId, role);
        return result;
    }

    @Override
    public List<ProjectMemberResponse> removeMember(UUID projectId, UUID userId) {
        Removal removal = writeTransaction.execute(tx -> {
            Caller caller = requirePermittedCaller(projectId);
            // Before the lock too, so a Project Manager reads MSG08 and not why another one cannot leave (AC-023.10).
            repository.members(projectId).stream()
                    .filter(member -> member.userId().equals(userId))
                    .forEach(member -> caller.requireMayChange(toProjectRole(member.role())));
            requireActive(caller.project());
            ProjectRole role = translateRefusals(caller.project(), () -> members.remove(projectId, userId));
            caller.requireMayChange(role);
            requireStillActive(projectId);

            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("removed", List.of(userId));
            detail.put("role", role.name());
            audit.record(AuditAction.PROJECT_MEMBER_CHANGE, PROJECT, projectId, detail);
            boolean cleared = settings.clearDefaultResolver(projectId, userId) > 0;
            if (cleared) {
                audit.record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        PROJECT,
                        projectId,
                        Map.of(
                                "operation",
                                ProjectSyncListener.OPERATION_DEFAULT_RESOLVER_CLEARED,
                                "projectId",
                                projectId,
                                "before",
                                userId));
            }
            return new Removal(
                    repository.members(projectId),
                    role,
                    cleared,
                    caller.project().jiraProjectKey());
        });
        if (removal.defaultResolverCleared()) {
            notifyDefaultResolverCleared(projectId, removal.jiraProjectKey());
        }
        requestRunAfterManagerChange(projectId, removal.role());
        return removal.members();
    }

    private Caller requirePermittedCaller(UUID projectId) {
        scope.currentWorkspaceId();
        ProjectDetailRow project =
                settings.findDetailByProjectId(projectId).orElseThrow(() -> new NotFoundException(MSG04, Map.of()));
        UUID caller = TSolveUser.current().map(TSolveUser::id).orElseThrow(ProjectAccessDeniedException::new);
        boolean admin = settings.isActiveAdmin(caller);
        if (!admin && !people.isProjectManager(caller, projectId)) {
            throw new ProjectAccessDeniedException();
        }
        return new Caller(project, admin);
    }

    private static void requireActive(ProjectDetailRow project) {
        if (project.settings().status() != ProjectStatus.ACTIVE) {
            throw new BusinessRuleException(MSG06, Map.of());
        }
    }

    /**
     * Checks again under the Project's row lock, because it may be deactivated meanwhile (AC-023.12). It comes after
     * identity's lock: the synchronisation takes the two in that order too.
     */
    private void requireStillActive(UUID projectId) {
        settings.lockProject(projectId);
        requireActive(
                settings.findDetailByProjectId(projectId).orElseThrow(() -> new NotFoundException(MSG04, Map.of())));
    }

    private static ProjectRole translateRefusals(ProjectDetailRow project, Supplier<ProjectRole> change) {
        try {
            return change.get();
        } catch (ProjectMembersFromJiraException refusal) {
            throw new BusinessRuleException(MSG_MEMBERS_FROM_JIRA, Map.of());
        } catch (OnlyProjectManagerException refusal) {
            throw new BusinessRuleException(MSG_ONLY_PROJECT_MANAGER, Map.of("project_key", project.jiraProjectKey()));
        } catch (NotProjectMemberCandidateException | NotProjectMemberException refusal) {
            throw new BusinessRuleException(MSG06, Map.of());
        }
    }

    // The run decides the Department of the Project again (AC-023.15); a failure keeps the committed change.
    private void requestRunAfterManagerChange(UUID projectId, ProjectRole role) {
        if (role != ProjectRole.PROJECT_MANAGER) {
            return;
        }
        try {
            syncRequests.requestRun();
        } catch (RuntimeException failure) {
            log.warn("Jira sync request after a Project Manager change failed for Project {}", projectId);
        }
    }

    private void notifyDefaultResolverCleared(UUID projectId, String jiraProjectKey) {
        try {
            Set<UUID> recipients = people.projectManagers(projectId);
            if (recipients.isEmpty()) {
                return;
            }
            notifications.notify(
                    recipients,
                    NotificationType.DEFAULT_RESOLVER_CLEARED,
                    new NotificationTarget(
                            NotificationTargetType.PROJECT, projectId.toString(), jiraProjectKey, null, null, null),
                    ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT,
                    UUID.randomUUID() + ":" + projectId);
        } catch (RuntimeException failure) {
            log.warn("Failed to notify Project Managers after clearing default Resolver for project {}", projectId);
        }
    }

    private static ProjectRole toProjectRole(ProjectMemberResponse.Role role) {
        return ProjectRole.valueOf(role.name());
    }

    private record Caller(ProjectDetailRow project, boolean admin) {
        void requireMayChange(ProjectRole role) {
            if (role == ProjectRole.PROJECT_MANAGER && !admin) {
                throw new ProjectAccessDeniedException();
            }
        }
    }

    private record Removal(
            List<ProjectMemberResponse> members,
            ProjectRole role,
            boolean defaultResolverCleared,
            String jiraProjectKey) {}
}
