package vn.tsolve.project.service.impl;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.MembersSource;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.service.ProjectMemberService;
import vn.tsolve.project.service.ProjectPeople;

@Service
public class ProjectMemberServiceImpl implements ProjectMemberService {

    private final ProjectMemberRepository repository;
    private final TenantScope scope;
    private final ProjectSettingsRepository settingsRepository;
    private final ProjectPeople people;
    private final ProjectStateResolver stateResolver;
    private final ProjectMembers members;

    public ProjectMemberServiceImpl(
            ProjectMemberRepository repository,
            TenantScope scope,
            ProjectSettingsRepository settingsRepository,
            ProjectPeople people,
            ProjectStateResolver stateResolver,
            ProjectMembers members) {
        this.repository = repository;
        this.scope = scope;
        this.settingsRepository = settingsRepository;
        this.people = people;
        this.stateResolver = stateResolver;
        this.members = members;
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
                waitingReason,
                MembersSource.of(members.fromJira()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectMemberResponse> listMembers(UUID projectId) {
        requireReadableProject(projectId);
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
}
