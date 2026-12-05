package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.JiraProjectLink;
import vn.tsolve.project.dto.JiraProjectListResponse;
import vn.tsolve.project.dto.JiraProjectResponse;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectLinkRepository;
import vn.tsolve.project.repository.ProjectLinkRepository.CallerDepartment;
import vn.tsolve.project.repository.ProjectLinkRepository.Link;
import vn.tsolve.project.repository.ProjectRepository;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.service.TrackerProjectService;

/** STORY-012: the Jira projects of the Add projects list, with their link state for the caller. */
@ExtendWith(MockitoExtension.class)
class ProjectJiraListTest {

    private static final UUID CALLER = new UUID(495, 1);
    private static final UUID OTHER_MANAGER = new UUID(495, 2);
    private static final CallerDepartment DEPARTMENT = new CallerDepartment(1L, new UUID(495, 10), "Operations");

    @Mock
    private ProjectRepository projectRepository;

    @Mock
    private ProjectLinkRepository links;

    @Mock
    private TrackerProjectService tracker;

    @Mock
    private TenantScope scope;

    @Mock
    private AuditService audit;

    @Mock
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void signIn() {
        TSolveUser user = new TSolveUser(CALLER, "pm@example.test", "Project Manager", Set.of(Role.PROJECT_MANAGER));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    @AfterEach
    void clearCaller() {
        SecurityContextHolder.clearContext();
    }

    private ProjectServiceImpl service() {
        return new ProjectServiceImpl(projectRepository, links, tracker, scope, audit, transactionManager);
    }

    private static Link link(String key, long department, String status, UUID manager, boolean managerProtected) {
        return new Link(
                new UUID(495, key.hashCode()),
                department,
                "Secret Department",
                key,
                status,
                List.of(),
                3,
                manager,
                managerProtected);
    }

    private void callerInDepartment() {
        given(scope.currentWorkspaceId()).willReturn(new UUID(495, 100));
        given(links.findCallerDepartment(CALLER)).willReturn(Optional.of(DEPARTMENT));
    }

    @Test
    void marksEveryLinkStateAndOrdersByKey_AC_012_1_AC_012_2() {
        callerInDepartment();
        given(tracker.listProjects())
                .willReturn(TrackerProjectList.found(List.of(
                        new TrackerProjectRef("ZED", "Zed"),
                        new TrackerProjectRef("ACT", "Active here"),
                        new TrackerProjectRef("NEW", "New"),
                        new TrackerProjectRef("REM", "Removed here"),
                        new TrackerProjectRef("OTH", "Other Department"),
                        new TrackerProjectRef("PRO", "Removed, protected"),
                        new TrackerProjectRef("MIN", "Removed, mine"))));
        given(links.allLinks())
                .willReturn(List.of(
                        link("ACT", 1, "ACTIVE", CALLER, true),
                        link("REM", 1, "REMOVED", null, false),
                        link("OTH", 2, "ACTIVE", OTHER_MANAGER, true),
                        link("PRO", 1, "REMOVED", OTHER_MANAGER, true),
                        link("MIN", 1, "REMOVED", CALLER, true)));

        JiraProjectListResponse answer = service().listJiraProjects();

        assertThat(answer.projects())
                .containsExactly(
                        new JiraProjectResponse("ACT", "Active here", JiraProjectLink.THIS_DEPARTMENT),
                        new JiraProjectResponse("MIN", "Removed, mine", JiraProjectLink.REMOVED),
                        new JiraProjectResponse("NEW", "New", JiraProjectLink.AVAILABLE),
                        new JiraProjectResponse("OTH", "Other Department", JiraProjectLink.LINKED),
                        new JiraProjectResponse("PRO", "Removed, protected", JiraProjectLink.LINKED),
                        new JiraProjectResponse("REM", "Removed here", JiraProjectLink.REMOVED),
                        new JiraProjectResponse("ZED", "Zed", JiraProjectLink.AVAILABLE));
    }

    @Test
    void namesNoOtherDepartment_AC_012_3() {
        callerInDepartment();
        given(tracker.listProjects())
                .willReturn(TrackerProjectList.found(List.of(new TrackerProjectRef("OTH", "Other"))));
        given(links.allLinks()).willReturn(List.of(link("OTH", 2, "ACTIVE", OTHER_MANAGER, true)));

        assertThat(service().listJiraProjects().toString())
                .doesNotContain("Secret Department")
                .doesNotContain(OTHER_MANAGER.toString());
    }

    @ParameterizedTest
    @EnumSource(
            value = Outcome.class,
            names = {"DENIED", "UNAVAILABLE"})
    void answers503Msg06WithoutAListWhenJiraFails_AC_012_4(Outcome outcome) {
        callerInDepartment();
        given(tracker.listProjects()).willReturn(TrackerProjectList.failed(outcome));

        assertThatThrownBy(() -> service().listJiraProjects())
                .isInstanceOf(ProjectTrackerUnavailableException.class)
                .extracting(error -> ((MessageCodeException) error).getCode())
                .isEqualTo("MSG06");
        verifyNoInteractions(projectRepository, audit, transactionManager);
    }

    @Test
    void answersAnEmptyListWhenJiraHasNoProject_AC_012_5() {
        callerInDepartment();
        given(tracker.listProjects()).willReturn(TrackerProjectList.found(List.of()));
        given(links.allLinks()).willReturn(List.of());

        assertThat(service().listJiraProjects().projects()).isEmpty();
    }

    @Test
    void refusesAnIneligibleCallerBeforeJira_AC_012_6() {
        given(scope.currentWorkspaceId()).willReturn(new UUID(495, 100));
        given(links.findCallerDepartment(CALLER)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().listJiraProjects()).isInstanceOf(ProjectAccessDeniedException.class);
        verifyNoInteractions(tracker);
        verify(links).findCallerDepartment(CALLER);
    }
}
