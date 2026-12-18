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
    void autoCloseDefaultsToOff8And16WhenBeanAbsent_AC_018_3() {
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        assertThat(ports.autoClose(PROJECT_ID)).isEqualTo(new AutoClose(false, 8, 16));
    }

    @Test
    void autoCloseDelegatesToBeanWhenPresent_AC_018_3() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("autoCloseSettings", autoCloseSettings);
        AutoClose configured = new AutoClose(true, 4, 12);
        given(autoCloseSettings.of(PROJECT_ID)).willReturn(configured);

        assertThat(ports(beans).autoClose(PROJECT_ID)).isEqualTo(configured);
        verify(autoCloseSettings).of(PROJECT_ID);
    }

    @Test
    void projectResolversFallBackToProjectRolesWithNoDefaultWhenBeanAbsent_AC_021_2() {
        given(projectRoles.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_A, RESOLVER_B));
        given(projectRoles.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        assertThat(ports.resolvers(PROJECT_ID)).containsExactlyInAnyOrder(RESOLVER_A, RESOLVER_B);
        assertThat(ports.projectManagers(PROJECT_ID)).containsExactly(PM_ID);
        assertThat(ports.defaultResolver(PROJECT_ID)).isEmpty();
    }

    @Test
    void projectResolversDelegateToBeanWhenPresent_AC_021_1_AC_021_2() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("projectResolvers", projectResolvers);
        given(projectResolvers.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_A));
        given(projectResolvers.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(projectResolvers.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        IssueAssistPorts ports = ports(beans);

        assertThat(ports.resolvers(PROJECT_ID)).containsExactly(RESOLVER_A);
        assertThat(ports.projectManagers(PROJECT_ID)).containsExactly(PM_ID);
        assertThat(ports.defaultResolver(PROJECT_ID)).contains(RESOLVER_A);
        verifyNoInteractions(projectRoles);
    }

    @Test
    void resolverJiraAccountsDefaultsToEmptyWhenBeanAbsent_AC_021_5() {
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        assertThat(ports.jiraAccountId(RESOLVER_A)).isEmpty();
    }

    @Test
    void resolverJiraAccountsDelegatesToBeanWhenPresent_AC_021_1() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("resolverJiraAccounts", resolverJiraAccounts);
        given(resolverJiraAccounts.jiraAccountId(RESOLVER_A)).willReturn(Optional.of("712020:abc-123"));

        assertThat(ports(beans).jiraAccountId(RESOLVER_A)).contains("712020:abc-123");
    }

    @Test
    void automaticCommentPosterLogsOnlyIssueKeyWhenBeanAbsent_AC_020_2_AC_021_7(CapturedOutput output) {
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        ports.postAutomaticComment(SUGGESTION_ID, "ITSUP-42");

        assertThat(output).contains("Automatic comment not available yet for ITSUP-42");
    }

    @Test
    void automaticCommentPosterDelegatesToBeanWhenPresent_AC_020_2() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("automaticCommentPoster", automaticCommentPoster);

        ports(beans).postAutomaticComment(SUGGESTION_ID, "ITSUP-42");

        verify(automaticCommentPoster).post(SUGGESTION_ID);
    }

    @Test
    void workingHoursDefaultsToEmptyWhenBeanAbsent_AC_018_7_row_106() {
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        assertThat(ports.workingHours()).isEmpty();
    }

    @Test
    void workingHoursDelegatesToBeanWhenPresent_AC_018_7() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("workingHours", workingHours);

        assertThat(ports(beans).workingHours()).containsSame(workingHours);
    }

    @Test
    void workspaceSuspensionDefaultsToFalseWhenBeanAbsent_AC_018_6_row_106() {
        IssueAssistPorts ports = ports(new StaticListableBeanFactory());

        assertThat(ports.isWorkspaceSuspended()).isFalse();
    }

    @Test
    void workspaceSuspensionDelegatesToBeanWhenPresent_AC_018_6() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("workspaceSuspension", workspaceSuspension);
        given(workspaceSuspension.isSuspended()).willReturn(true);

        assertThat(ports(beans).isWorkspaceSuspended()).isTrue();
        verify(workspaceSuspension).isSuspended();
    }

    @Test
    void mapsKnownReasonCodesToFixedEnglishSentences_AC_021_5() {
        assertThat(IssueAssistReasons.text("NO_DONE_TRANSITION"))
                .isEqualTo("Closing for no response failed: the workflow has no transition to Done.");
        assertThat(IssueAssistReasons.text("NO_DEFAULT_RESOLVER"))
                .isEqualTo("No Resolver is assigned yet: assign it in Jira");
        assertThat(IssueAssistReasons.text("NO_RESOLVER")).isNotBlank();
        assertThat(IssueAssistReasons.text("RESOLVER_NOT_LINKED")).isNotBlank();
        assertThat(IssueAssistReasons.text("ASSIGNEE_REFUSED")).isNotBlank();
        assertThat(IssueAssistReasons.text("JIRA_NOT_CONNECTED")).isNotBlank();
        assertThat(IssueAssistReasons.text("JIRA_READ_REFUSED")).isNotBlank();
        assertThat(IssueAssistReasons.text("DUPLICATE_LINK_TYPE_MISSING")).isNotBlank();
        assertThat(IssueAssistReasons.text("CLOSE_UNAVAILABLE")).isNotBlank();
        assertThat(IssueAssistReasons.text("CLOSE_REFUSED_403")).contains("403");
        assertThat(IssueAssistReasons.text("JIRA_REFUSED_404")).contains("404");
        assertThat(IssueAssistReasons.text("ASSIGNEE_REFUSED_400")).contains("400");
    }

    @Test
    void unknownReasonCodeNeverEchoesRawInput_AC_021_7() {
        String sensitive = "Secret Jira body for user@acme.test";

        assertThat(IssueAssistReasons.text(sensitive))
                .isEqualTo(IssueAssistReasons.FALLBACK_TEXT)
                .doesNotContain("Secret")
                .doesNotContain("user@acme.test");
        assertThat(IssueAssistReasons.text("CLOSE_REFUSED_secret"))
                .doesNotContain("secret")
                .isNotBlank();
        assertThat(IssueAssistReasons.text(null)).isEqualTo(IssueAssistReasons.FALLBACK_TEXT);
        assertThat(IssueAssistReasons.text("   ")).isEqualTo(IssueAssistReasons.FALLBACK_TEXT);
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
