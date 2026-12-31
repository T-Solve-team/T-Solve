package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.dto.AiReply;
import vn.tsolve.jiraapp.dto.IssueAssistPart;
import vn.tsolve.jiraapp.dto.IssuePanelResponse;
import vn.tsolve.jiraapp.service.JiraAskerLookup;
import vn.tsolve.jiraapp.service.SolutionFormAi;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.ticket.service.IssueSecurityLevels;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.tracker.service.IssueAnswerService;
import vn.tsolve.tracker.service.IssueOutcomes;

/**
 * The panel for a linked Jira account whose roles are rows of the Workspace's database: a mocked user hid that the Jira
 * App's user had no roles (BUG-634). Only what leaves the database (the site's Workspace, Jira, AI, Redis) is replaced.
 */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
@Import(TwoTenantDatabases.class)
class IssuePanelRolesIT {

    private static final String REPLIED = "PANELROLE-1";
    private static final String ASKED = "PANELROLE-2";
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-25T02:12:00Z");

    @Autowired
    private TenantScope scope;

    @Autowired
    private JiraAskerLookup askers;

    @Autowired
    private ProjectService projects;

    @Autowired
    private ScopeAccessService scopes;

    @Autowired
    private SolutionFormTicketService tickets;

    @Autowired
    private SolutionDraftService drafts;

    @Autowired
    private IssueAssistPanelReader issueAssist;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private JiraAppSolutionServiceImpl service;

    @BeforeEach
    void seed() {
        clean();
        var access = new JiraIssueAccessImpl(
                cloudId -> Optional.of(TwoTenantDatabases.ACME), scope, askers, projects, scopes);
        service = new JiraAppSolutionServiceImpl(
                access,
                tickets,
                drafts,
                mock(SolutionFormAi.class),
                mock(RedisAskJobStore.class),
                issueAssist,
                mock(IssueSecurityLevels.class),
                mock(IssueAnswerService.class),
                mock(IssueOutcomes.class));

        Long department = db.queryForObject(
                "INSERT INTO department (name) VALUES ('Panel Roles') RETURNING department_id", Long.class);
        UUID project = project(department, "PANELROLE");
        UUID other = project(department, "PANELOTHER");
        member("manager", "PROJECT_MANAGER", project, "PROJECT_MANAGER");
        member("resolver", "TICKET_RESOLVER", project, "MEMBER");
        member("other-manager", "PROJECT_MANAGER", other, "PROJECT_MANAGER");

        UUID replied = db.queryForObject("""
                INSERT INTO suggestion_result (project_id, jira_issue_key, outcome, classification, confidence,
                    jira_comment_id)
                VALUES (?, ?, 'WAITING_FOR_REPORTER', 'SIMPLE', 0.875, '10042') RETURNING suggestion_id
                """, UUID.class, project, REPLIED);
        db.update("""
                INSERT INTO issue_assist_event (suggestion_id, event_type, occurred_at, actor_type)
                VALUES (?, 'COMMENTED', ?, 'SYSTEM')
                """, replied, Timestamp.from(COMMENTED_AT));
        db.update("""
                INSERT INTO suggestion_result (project_id, jira_issue_key, outcome, classification, complex_reason,
                    asked_before)
                VALUES (?, ?, 'HANDED_TO_PERSON', 'COMPLEX', 'ASKED_BEFORE', true)
                """, project, ASKED);
        db.update(
                "INSERT INTO ask_conversation_issue (conversation_id, jira_issue_key) VALUES (?, ?)",
                UUID.randomUUID(),
                ASKED);
    }

    // The tenant databases are shared by every IT of the JVM.
    @AfterEach
    void clean() {
        db.update("DELETE FROM ask_conversation_issue WHERE jira_issue_key = ?", ASKED);
        db.update("DELETE FROM suggestion_result WHERE jira_issue_key IN (?, ?)", REPLIED, ASKED);
        db.update("DELETE FROM jira_account_links WHERE tracker_account_id LIKE 'panel-roles-%'");
        db.update("DELETE FROM app_user WHERE email LIKE '%@panel-roles.test'");
        db.update("DELETE FROM project WHERE jira_project_key IN ('PANELROLE', 'PANELOTHER')");
        db.update("DELETE FROM department WHERE name = 'Panel Roles'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"manager", "resolver"})
    void showsTheAiReplyToAMemberOfTheProject_BUG_634_AC_015_1_AC_015_2(String member) {
        IssueAssistPart part = panel(member, REPLIED).issueAssist();

        assertThat(part).isNotNull();
        assertThat(part.unavailable()).isFalse();
        assertThat(part.reply()).isEqualTo(new AiReply(COMMENTED_AT, "10042", 88, null));
        assertThat(part.askedFirst()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"manager", "resolver"})
    void showsAskedFirstWithItsLogToAMemberOfTheProject_BUG_634_AC_015_15(String member) {
        assertThat(panel(member, ASKED).issueAssist())
                .isEqualTo(new IssueAssistPart(false, null, null, true, true, null));
    }

    @Test
    void showsNoPartToAProjectManagerOfAnotherProject_BUG_634_AC_015_13() {
        for (String issue : new String[] {REPLIED, ASKED}) {
            IssuePanelResponse panel = panel("other-manager", issue);

            assertThat(panel.linked()).isTrue();
            assertThat(panel.issueAssist()).isNull();
        }
    }

    private IssuePanelResponse panel(String member, String issueKey) {
        return service.panel(new JiraAppPrincipal("cloud-1", "panel-roles-" + member, null), issueKey);
    }

    private UUID project(Long department, String key) {
        return db.queryForObject(
                "INSERT INTO project (department_id, jira_project_key) VALUES (?, ?) RETURNING public_id",
                UUID.class,
                department,
                key);
    }

    private void member(String name, String role, UUID project, String roleInProject) {
        UUID account = UUID.randomUUID();
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                account,
                name + "@panel-roles.test",
                name);
        db.update("INSERT INTO user_role (user_id, role, assigned_at) VALUES (?, ?, now())", account, role);
        db.update(
                "INSERT INTO project_membership (user_id, project_id, role_in_project) VALUES (?, ?, ?)",
                account,
                project,
                roleInProject);
        db.update(
                "INSERT INTO jira_account_links (account_id, tracker_account_id, linked_at) VALUES (?, ?, now())",
                account,
                "panel-roles-" + name);
    }
}
