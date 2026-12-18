package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkspaceSuspension;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.AutomaticCommentPoster;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class IssueAssistPortsTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID RESOLVER_A = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID RESOLVER_B = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID PM_ID = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");

    @Mock
    private AutoCloseSettings autoCloseSettings;

    @Mock
    private ProjectResolvers projectResolvers;

    @Mock
    private ResolverJiraAccounts resolverJiraAccounts;

    @Mock
    private AutomaticCommentPoster automaticCommentPoster;

    @Mock
    private WorkingHours workingHours;

    @Mock
    private WorkspaceSuspension workspaceSuspension;

    @Mock
    private ProjectRoles projectRoles;

    @Test
    void
            everyPortDefaultsSafelyWhenItsBeanIsAbsent_AC_018_3_AC_021_2_AC_021_5_AC_020_2_AC_021_7_AC_018_7_AC_018_6_AC_022_7(
                    CapturedOutput output) {
        given(projectRoles.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_A, RESOLVER_B));
        given(projectRoles.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        assertThat(ports.autoClose(PROJECT_ID)).isEqualTo(new AutoClose(false, 8, 16));
        assertThat(ports.resolvers(PROJECT_ID)).containsExactlyInAnyOrder(RESOLVER_A, RESOLVER_B);
        assertThat(ports.projectManagers(PROJECT_ID)).containsExactly(PM_ID);
        assertThat(ports.defaultResolver(PROJECT_ID)).isEmpty();
        assertThat(ports.jiraAccountId(RESOLVER_A)).isEmpty();
        // Without the poster only the issue key is logged; without a key, the suggestion id.
        ports.postAutomaticComment(SUGGESTION_ID, "ITSUP-42");
        ports.postAutomaticComment(SUGGESTION_ID, null);
        assertThat(output)
                .contains("Automatic comment not available yet for ITSUP-42")
                .contains("Automatic comment not available yet for " + SUGGESTION_ID);
        assertThat(ports.workingHours()).isEmpty();
        assertThat(ports.isWorkspaceSuspended()).isFalse();
    }

    @Test
    void everyPortDelegatesToItsBeanWhenPresent_AC_018_3_AC_021_1_AC_021_2_AC_020_2_AC_018_7_AC_018_6() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("autoCloseSettings", autoCloseSettings);
        beans.addBean("projectResolvers", projectResolvers);
        beans.addBean("resolverJiraAccounts", resolverJiraAccounts);
        beans.addBean("automaticCommentPoster", automaticCommentPoster);
        beans.addBean("workingHours", workingHours);
        beans.addBean("workspaceSuspension", workspaceSuspension);
        AutoClose configured = new AutoClose(true, 4, 12);
        given(autoCloseSettings.of(PROJECT_ID)).willReturn(configured);
        given(projectResolvers.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_A));
        given(projectResolvers.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(projectResolvers.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(resolverJiraAccounts.jiraAccountId(RESOLVER_A)).willReturn(Optional.of("712020:abc-123"));
        given(workspaceSuspension.isSuspended()).willReturn(true, false);
        IssueAssistPorts ports = ports(beans);

        assertThat(ports.autoClose(PROJECT_ID)).isEqualTo(configured);
        assertThat(ports.resolvers(PROJECT_ID)).containsExactly(RESOLVER_A);
        assertThat(ports.projectManagers(PROJECT_ID)).containsExactly(PM_ID);
        assertThat(ports.defaultResolver(PROJECT_ID)).contains(RESOLVER_A);
        assertThat(ports.jiraAccountId(RESOLVER_A)).contains("712020:abc-123");
        ports.postAutomaticComment(SUGGESTION_ID, "ITSUP-42");
        assertThat(ports.workingHours()).containsSame(workingHours);
        assertThat(ports.isWorkspaceSuspended()).isTrue();
        assertThat(ports.isWorkspaceSuspended()).isFalse();

        verify(automaticCommentPoster).post(SUGGESTION_ID);
        verifyNoInteractions(projectRoles);
    }

    private IssueAssistPorts ports(StaticListableBeanFactory beans) {
        return new IssueAssistPorts(
                beans.getBeanProvider(AutoCloseSettings.class),
                beans.getBeanProvider(ProjectResolvers.class),
                beans.getBeanProvider(ResolverJiraAccounts.class),
                beans.getBeanProvider(AutomaticCommentPoster.class),
                beans.getBeanProvider(WorkingHours.class),
                beans.getBeanProvider(WorkspaceSuspension.class),
                projectRoles);
    }
}
