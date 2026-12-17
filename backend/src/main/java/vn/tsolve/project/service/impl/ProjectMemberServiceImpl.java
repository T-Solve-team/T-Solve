package vn.tsolve.project.service.impl;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.AddProjectMembersRequest;
import vn.tsolve.project.dto.JiraProjectRoleResponse;
import vn.tsolve.project.dto.JiraRolePeopleResponse;
import vn.tsolve.project.dto.JiraRolePersonResponse;
import vn.tsolve.project.dto.JiraRolePersonResponse.Status;
import vn.tsolve.project.dto.MemberCandidateResponse;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectMemberRepository.ProjectHeader;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.service.ProjectMemberService;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.dto.TrackerRoleActors;
import vn.tsolve.tracker.service.TrackerProjectService;

@Service
public class ProjectMemberServiceImpl implements ProjectMemberService {
    static final int MAX_QUERY_LENGTH = 100;

    // The role Jira gives to apps; it is never a team (AC-011.1).
    static final String APP_ROLE = "atlassian-addons-project-access";

    private final ProjectMemberRepository repository;
    private final AuditService audit;
    private final TenantScope scope;
    private final TrackerProjectService tracker;
    private final JiraAccountLinkLookup links;
    private final ProjectSettingsRepository settingsRepository;
    private final ProjectPeople people;
    private final ProjectStateResolver stateResolver;

    public ProjectMemberServiceImpl(
            ProjectMemberRepository repository,
            AuditService audit,
            TenantScope scope,
            TrackerProjectService tracker,
            JiraAccountLinkLookup links,
            ProjectSettingsRepository settingsRepository,
            ProjectPeople people,
            ProjectStateResolver stateResolver) {
        this.repository = repository;
        this.audit = audit;
        this.scope = scope;
        this.tracker = tracker;
        this.links = links;
        this.settingsRepository = settingsRepository;
        this.people = people;
        this.stateResolver = stateResolver;
    }

    // No transaction: the Jira read runs between the refusal checks and the local reads (AGENTS.md §4).
    @Override
    public List<JiraProjectRoleResponse> jiraRoles(UUID projectId) {
        String key = requireManagedProject(projectId).jiraProjectKey();
        return tracker.projectRoles(key).orElseThrow(ProjectTrackerUnavailableException::new).stream()
                .filter(role -> !APP_ROLE.equals(role.name()))
                .sorted(Comparator.comparing(role -> role.name().toLowerCase(Locale.ROOT)))
                .map(role -> new JiraProjectRoleResponse(role.id(), role.name()))
                .toList();
    }

    @Override
    public JiraRolePeopleResponse jiraRolePeople(UUID projectId, long roleId) {
        String key = requireManagedProject(projectId).jiraProjectKey();
        TrackerRoleActors actors = tracker.roleActors(key, roleId).orElseThrow(ProjectTrackerUnavailableException::new);
        Map<String, TrackerRoleActors.Person> people = new LinkedHashMap<>();
        actors.people().forEach(person -> people.putIfAbsent(person.accountId(), person));
        Map<String, UUID> linked = links.linkedAccountIds(people.keySet());
        Map<UUID, ProjectMemberRepository.MemberState> states =
                repository.memberStates(projectId, Set.copyOf(linked.values()));
        List<JiraRolePersonResponse> listed = people.values().stream()
                .sorted(Comparator.comparing(person -> person.displayName().toLowerCase(Locale.ROOT)))
                .map(person -> {
                    UUID account = linked.get(person.accountId());
                    return classify(person, account == null ? null : states.get(account));
                })
                .toList();
        return new JiraRolePeopleResponse(listed, actors.groups());
    }

    // Order of the reasons: not linked, already a member, not Active, not a Ticket Resolver (design KAN-367).
    private static JiraRolePersonResponse classify(
            TrackerRoleActors.Person person, ProjectMemberRepository.MemberState state) {
        Status status;
        if (state == null) {
            status = Status.NOT_LINKED;
        } else if (state.member()) {
            status = Status.ALREADY_MEMBER;
        } else if (!state.active()) {
            status = Status.NOT_ACTIVE;
        } else if (!state.ticketResolver()) {
            status = Status.NOT_TICKET_RESOLVER;
        } else {
            return JiraRolePersonResponse.addable(
                    person.accountId(), person.displayName(), state.id(), state.fullName(), state.email());
        }
        return JiraRolePersonResponse.notAddable(person.accountId(), person.displayName(), status);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MyProjectRow> listMyProjects() {
        scope.currentWorkspaceId();
        UUID caller = TSolveUser.current().map(TSolveUser::id).orElseThrow(ProjectAccessDeniedException::new);
        if (!settingsRepository.isActiveProjectManager(caller)) {
            throw new ProjectAccessDeniedException();
        }
        return settingsRepository.findAllDetails().stream()
                .filter(detail ->
                        people.isProjectManager(caller, detail.settings().projectId()))
                .map(this::toMyProjectRow)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectSummaryResponse getProject(UUID projectId) {
        ProjectDetailRow detail = requireReadableProject(projectId);
        ProjectState state = stateResolver.state(detail.settings());
        WaitingReasonResponse waitingReason = WaitingReasonResponse.from(
                stateResolver.waitingReason(detail.settings()).orElse(null));
        return new ProjectSummaryResponse(
                detail.settings().projectId(),
                detail.jiraProjectKey(),
                null,
                detail.departmentName(),
                stateResolver.projectManagerNames(detail.settings().projectId()),
                detail.settings().status(),
                state,
                waitingReason);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectMemberResponse> listMembers(UUID projectId) {
        requireReadableProject(projectId);
        return repository.members(projectId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemberCandidateResponse> searchCandidates(UUID projectId, String q) {
        requireManagedProject(projectId);
        String search = q == null ? "" : q.trim();
        if (search.length() > MAX_QUERY_LENGTH) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST,
                    "MSG02",
                    Map.of("field_name", "Search", "max_length", MAX_QUERY_LENGTH),
                    "q");
        }
        return repository.candidates(projectId, search);
    }

    @Override
    @Transactional
    public List<ProjectMemberResponse> addMembers(UUID projectId, AddProjectMembersRequest request) {
        ProjectHeader project = requireManagedProject(projectId);
        List<UUID> userIds = request.userIds();
        if (new HashSet<>(userIds).size() != userIds.size()) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), "userIds");
        }
        if (project.status() == ProjectStatus.REMOVED) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        repository.lockProject(projectId);
        int eligible = repository.lockEligible(projectId, userIds);
        // The reads above ran before the locks; re-read status and manager now that the waits are over.
        if (requireManagedProject(projectId).status() == ProjectStatus.REMOVED || eligible != userIds.size()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        try {
            repository.addMembers(projectId, userIds);
        } catch (DuplicateKeyException concurrentAdd) {
            // Design E5: another request added one of these people after our eligibility check.
            throw new BusinessRuleException("MSG06", Map.of());
        }
        audit.record(AuditAction.PROJECT_MEMBER_CHANGE, "PROJECT", projectId, Map.of("added", userIds));
        return repository.members(projectId);
    }

    @Override
    @Transactional
    public List<ProjectMemberResponse> removeMember(UUID projectId, UUID userId) {
        ProjectHeader project = requireManagedProject(projectId);
        // Design D14: one delete covers "not a member", "already removed" and "the Project Manager's row".
        if (project.status() == ProjectStatus.REMOVED) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        repository.lockProject(projectId);
        repository.lockAccounts(List.of(userId));
        // Re-read status and manager now that the lock waits are over.
        if (requireManagedProject(projectId).status() == ProjectStatus.REMOVED
                || repository.removeMember(projectId, userId) == 0) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        audit.record(AuditAction.PROJECT_MEMBER_CHANGE, "PROJECT", projectId, Map.of("removed", List.of(userId)));
        return repository.members(projectId);
    }

    private MyProjectRow toMyProjectRow(ProjectDetailRow detail) {
        UUID projectId = detail.settings().projectId();
        ProjectState state = stateResolver.state(detail.settings());
        WaitingReasonResponse waitingReason = WaitingReasonResponse.from(
                stateResolver.waitingReason(detail.settings()).orElse(null));
        return new MyProjectRow(
                projectId,
                detail.jiraProjectKey(),
                detail.departmentName(),
                stateResolver.projectManagerNames(projectId),
                people.resolvers(projectId).size(),
                detail.settings().status(),
                state,
                waitingReason);
    }

    // AC-001.3, AC-001.4: unknown Project is 404 before access check answers 403; allows PM of Project or Active Admin.
    private ProjectDetailRow requireReadableProject(UUID projectId) {
        scope.currentWorkspaceId();
        ProjectDetailRow project = settingsRepository
                .findDetailByProjectId(projectId)
                .orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        UUID caller = TSolveUser.current()
                .map(TSolveUser::id)
                .orElseThrow(() -> new AccessDeniedException("No signed-in user"));
        if (!people.isProjectManager(caller, projectId) && !settingsRepository.isActiveAdmin(caller)) {
            throw new AccessDeniedException("Not a Project Manager of this Project or an Active Admin");
        }
        return project;
    }

    // Design D4: an unknown Project is 404 before the manager check answers 403.
    private ProjectHeader requireManagedProject(UUID projectId) {
        scope.currentWorkspaceId(); // throws when no Workspace is bound, before any read
        ProjectHeader project =
                repository.findProject(projectId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        UUID caller = TSolveUser.current()
                .map(TSolveUser::id)
                .orElseThrow(() -> new AccessDeniedException("No signed-in user"));
        if (!repository.isManager(caller, projectId)) {
            throw new AccessDeniedException("Not the Project Manager of this Project");
        }
        return project;
    }
}
