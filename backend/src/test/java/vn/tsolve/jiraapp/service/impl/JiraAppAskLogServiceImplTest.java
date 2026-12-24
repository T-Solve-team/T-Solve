package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.chatbot.answer.service.AskConversationLinks;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.client.JiraIssueRefClient;
import vn.tsolve.jiraapp.client.JiraIssueRefClient.IssueRef;
import vn.tsolve.jiraapp.dto.JiraIssueContext;
import vn.tsolve.jiraapp.service.JiraIssueAccess;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;

/** Linking an Ask T-Solve conversation to its issues and reading it back (jira-app AC-010.21, AC-015.16 to 015.18). */
class JiraAppAskLogServiceImplTest {

    private static final UUID WORKSPACE = new UUID(0, 1);
    private static final UUID PROJECT = new UUID(0, 2);
    private static final UUID CONVERSATION = new UUID(0, 3);
    private static final JiraAppPrincipal CALLER = new JiraAppPrincipal("cloud-1", "reporter-1", null, "SAM1");
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", "cloud-1", "token");

    private final JiraWorkspaceLookup workspaces = mock(JiraWorkspaceLookup.class);
    private final ProjectService projects = mock(ProjectService.class);
    private final AskConversationLinks links = mock(AskConversationLinks.class);
    private final JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
    private final JiraIssueRefClient issues = mock(JiraIssueRefClient.class);
    private final JiraIssueAccess access = mock(JiraIssueAccess.class);
    private final TenantScope scope = new TenantScope() {
        @Override
        public <T> T runIn(UUID workspaceId, Supplier<T> work) {
            return work.get();
        }

        @Override
        public UUID currentWorkspaceId() {
            return WORKSPACE;
        }
    };
    private final JiraAppAskLogServiceImpl service =
            new JiraAppAskLogServiceImpl(workspaces, scope, projects, links, serviceAccount, issues, access);

    @BeforeEach
    void site() {
        when(workspaces.workspaceOf("cloud-1")).thenReturn(Optional.of(WORKSPACE));
        when(projects.findActivePublicIdByJiraProjectKey("SAM1")).thenReturn(Optional.of(PROJECT));
    }

    static Stream<Arguments> nothingToLink() {
        return Stream.of(Arguments.of(Optional.empty(), true), Arguments.of(Optional.of(ACCOUNT), false));
    }

    @ParameterizedTest
    @MethodSource("nothingToLink")
    void linksNothingWithoutTheJiraAccountOrAnswersInTheProject_AC_010_21_E8(
            Optional<JiraAccount> account, boolean hasAnswers) {
        when(serviceAccount.current()).thenReturn(account);
        when(links.hasAnswers(CONVERSATION, PROJECT)).thenReturn(hasAnswers);

        service.linkIssues(CALLER, CONVERSATION, List.of("12002"));

        verify(issues, never()).find(any(), any());
        verify(links, never()).link(any(), any());
    }

    @Test
    void linksOnlyTheIssuesOfTheFitsProjectReportedByTheCaller_AC_010_21_E7_E10() {
        when(serviceAccount.current()).thenReturn(Optional.of(ACCOUNT));
        when(links.hasAnswers(CONVERSATION, PROJECT)).thenReturn(true);
        when(issues.find(ACCOUNT, "1")).thenReturn(Optional.of(new IssueRef("OPS-1", "OPS", "reporter-1")));
        when(issues.find(ACCOUNT, "2")).thenReturn(Optional.of(new IssueRef("SAM1-2", "SAM1", "someone-else")));
        when(issues.find(ACCOUNT, "3")).thenReturn(Optional.of(new IssueRef("SAM1-3", "SAM1", "reporter-1")));
        when(issues.find(ACCOUNT, "4")).thenReturn(Optional.of(new IssueRef("SAM1-4", "SAM1", "reporter-1")));

        service.linkIssues(CALLER, CONVERSATION, List.of("1", "2", "3", "4"));

        verify(links).link(CONVERSATION, "SAM1-3");
        verify(links).link(CONVERSATION, "SAM1-4");
        verify(links, never()).link(CONVERSATION, "OPS-1");
        verify(links, never()).link(CONVERSATION, "SAM1-2");
    }

    @Test
    void givesAMemberTheLogAndAnswers404WithoutOne_AC_015_16_AC_015_18() {
        TSolveUser user = new TSolveUser(UUID.randomUUID(), "an@acme.test", "An", Set.of());
        when(access.inIssue(eq(CALLER), any(), any())).thenAnswer(call -> {
            Function<JiraIssueContext, Object> work = call.getArgument(2);
            return work.apply(new JiraIssueContext(Optional.of(user), Optional.of(PROJECT), true));
        });
        AskLogEntry entry = new AskLogEntry("VPN?", Instant.EPOCH, "NO_SOURCE", "", List.of());
        when(links.logOf("SAM1-20")).thenReturn(List.of(entry));

        assertThat(service.logOf(CALLER, "SAM1-20")).containsExactly(entry);
        assertThatThrownBy(() -> service.logOf(CALLER, "SAM1-21")).isInstanceOf(NotFoundException.class);
    }
}
