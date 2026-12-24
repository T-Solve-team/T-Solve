package vn.tsolve.tracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.ReflectionUtils;
import vn.tsolve.common.tenant.KnownWorkspaces;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkspaceSuspension;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.integration.IssueAssistNotificationBridge;
import vn.tsolve.integration.ResolverJiraAccountsAdapter;
import vn.tsolve.project.service.impl.ProjectAssistPorts;
import vn.tsolve.project.service.impl.ProjectAssistSettings;
import vn.tsolve.project.service.impl.ProjectConfidenceThreshold;
import vn.tsolve.project.service.impl.ProjectNeedsUpdateThresholds;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.AutomaticCommentPoster;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.tracker.service.ResolverJiraAccounts;
import vn.tsolve.tracker.service.impl.AutomaticCommentPosterImpl;
import vn.tsolve.triage.dto.AssistSetting;
import vn.tsolve.triage.service.AssistSettings;
import vn.tsolve.workspace.hours.WorkspaceSuspensionImpl;
import vn.tsolve.workspace.hours.WorkspaceWorkingHours;

/**
 * Verifies the full application context wires project-integration's Issue Assist ports and the workspace ports
 * while starting with the identity adapter of the Resolver's Jira account (edge row 106, AC-022.7).
 */
@SpringBootTest
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0"
        })
class IssueAssistContextIT {

    private static final UUID WORKSPACE_ID = UUID.fromString("9e7d6c5b-4a3f-4e2d-8c1b-0a9f8e7d6c5b");

    @TestConfiguration(proxyBeanMethods = false)
    static class KnownWorkspaceConfig {
        @Bean
        @Primary
        KnownWorkspaces itWorkspace() {
            return id -> id.equals(WORKSPACE_ID);
        }
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_HOST", () -> PostgresTestBase.instance().getHost());
        registry.add("DB_PORT", () -> PostgresTestBase.instance().getMappedPort(5432));
        registry.add("DB_NAME", () -> PostgresTestBase.APP_DB);
        registry.add("DB_USER", () -> PostgresTestBase.APP_USER);
        registry.add("DB_PASSWORD", () -> PostgresTestBase.APP_PASSWORD);
    }

    @Autowired
    private ApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TenantContext tenantContext;

    @Autowired
    private IssueAssistNotifier notifier;

    @Test
    void contextRegistersProjectAssistPortsAndAnswersDefaults_E106_AC_018_3_AC_021_2_AC_022_7() {
        assertThat(context.getBeansOfType(AutoCloseSettings.class).values())
                .singleElement()
                .isInstanceOf(ProjectAssistPorts.class);
        assertThat(context.getBeansOfType(ProjectResolvers.class).values())
                .singleElement()
                .isInstanceOf(ProjectAssistPorts.class);
        assertThat(context.getBeansOfType(NeedsUpdateThresholds.class).values())
                .singleElement()
                .isInstanceOf(ProjectNeedsUpdateThresholds.class);
        assertThat(context.getBeansOfType(ResolverJiraAccounts.class).values())
                .singleElement()
                .isInstanceOf(ResolverJiraAccountsAdapter.class);
        // tracker KAN-543 now provides the Automatic comment (STORY-016).
        assertThat(context.getBeansOfType(AutomaticCommentPoster.class).values())
                .singleElement()
                .isInstanceOf(AutomaticCommentPosterImpl.class);
        // workspace (KAN-542) now provides the Working hours and Suspended-state ports.
        assertThat(context.getBeansOfType(WorkingHours.class).values())
                .singleElement()
                .isInstanceOf(WorkspaceWorkingHours.class);
        assertThat(context.getBeansOfType(WorkspaceSuspension.class).values())
                .singleElement()
                .isInstanceOf(WorkspaceSuspensionImpl.class);
        assertThat(context.getBeansOfType(IssueAssistNotifier.class).values())
                .singleElement()
                .isInstanceOf(IssueAssistNotificationBridge.class);
        assertThat(context.getBean(IssueHandover.class)).isNotNull();
        assertThat(context.getBean(CountdownService.class)).isNotNull();

        Object ports = context.getBean("issueAssistPorts");
        assertThat(ports)
                .isNotInstanceOf(AutoCloseSettings.class)
                .isNotInstanceOf(ProjectResolvers.class)
                .isNotInstanceOf(ResolverJiraAccounts.class)
                .isNotInstanceOf(AutomaticCommentPoster.class)
                .isNotInstanceOf(WorkingHours.class)
                .isNotInstanceOf(WorkspaceSuspension.class);
        NeedsUpdateThresholds thresholds = context.getBean(NeedsUpdateThresholds.class);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long departmentId = null;
        UUID projectId = null;
        UUID resolverId = null;
        UUID pmId = null;
        try {
            departmentId = jdbc.queryForObject(
                    "INSERT INTO department (name) VALUES (?) RETURNING department_id",
                    Long.class,
                    "IssueAssistCtx_" + suffix);
            projectId = jdbc.queryForObject(
                    "INSERT INTO project (department_id, jira_project_key) VALUES (?, ?) RETURNING public_id",
                    UUID.class,
                    departmentId,
                    "IAC" + suffix.toUpperCase());
            resolverId = jdbc.queryForObject(
                    "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, ?, 'ACTIVE', now())"
                            + " RETURNING id",
                    UUID.class,
                    "resolver-" + suffix + "@acme.test",
                    "Resolver User");
            pmId = jdbc.queryForObject(
                    "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, ?, 'ACTIVE', now())"
                            + " RETURNING id",
                    UUID.class,
                    "pm-" + suffix + "@acme.test",
                    "Project Manager");
            jdbc.update(
                    "INSERT INTO project_membership (user_id, project_id, role_in_project) VALUES (?, ?, 'MEMBER')",
                    resolverId,
                    projectId);
            jdbc.update(
                    "INSERT INTO project_membership (user_id, project_id, role_in_project)"
                            + " VALUES (?, ?, 'PROJECT_MANAGER')",
                    pmId,
                    projectId);

            UUID seededProjectId = projectId;
            UUID seededResolverId = resolverId;
            UUID seededPmId = pmId;

            // Real project-integration ports require a bound Workspace (AC-022.5).
            assertThatThrownBy(() -> invoke(ports, "autoClose", new Class<?>[] {UUID.class}, seededProjectId))
                    .isInstanceOf(NoTenantException.class);
            assertThatThrownBy(() -> invoke(ports, "defaultResolver", new Class<?>[] {UUID.class}, seededProjectId))
                    .isInstanceOf(NoTenantException.class);
            assertThatThrownBy(() -> thresholds.of(seededProjectId)).isInstanceOf(NoTenantException.class);

            assertThat(invoke(ports, "jiraAccountId", new Class<?>[] {UUID.class}, seededResolverId))
                    .isEqualTo(Optional.empty());
            assertThat(invoke(ports, "workingHours", new Class<?>[] {}))
                    .isEqualTo(Optional.of(context.getBean(WorkingHours.class)));
            // The real WorkspaceSuspension refuses a thread with no Workspace bound (workspace AC-018.3).
            assertThatCode(() -> invoke(ports, "isWorkspaceSuspended", new Class<?>[] {}))
                    .hasRootCauseInstanceOf(NoTenantException.class);
            tenantContext.runIn(WORKSPACE_ID, () -> {
                // The real poster reads the suggestion result in the bound Workspace; an unknown one posts nothing.
                assertThatCode(() -> invoke(
                                ports,
                                "postAutomaticComment",
                                new Class<?>[] {UUID.class, String.class},
                                UUID.randomUUID(),
                                "IAC-1"))
                        .doesNotThrowAnyException();
                jdbc.update(
                        "INSERT INTO jira_account_links (tracker_account_id, account_id, linked_at) VALUES (?, ?, now())",
                        "jira-" + suffix,
                        seededResolverId);
                assertThat(invoke(ports, "jiraAccountId", new Class<?>[] {UUID.class}, seededResolverId))
                        .isEqualTo(Optional.of("jira-" + suffix));
                assertThat(invoke(ports, "autoClose", new Class<?>[] {UUID.class}, seededProjectId))
                        .isEqualTo(new AutoClose(false, 8, 16));
                assertThat(invoke(ports, "defaultResolver", new Class<?>[] {UUID.class}, seededProjectId))
                        .isEqualTo(Optional.empty());
                assertThat(invoke(ports, "resolvers", new Class<?>[] {UUID.class}, seededProjectId))
                        .isEqualTo(Set.of(seededResolverId));
                assertThat(invoke(ports, "projectManagers", new Class<?>[] {UUID.class}, seededProjectId))
                        .isEqualTo(Set.of(seededPmId));
                assertThat(thresholds.of(seededProjectId)).isEqualTo(ProjectThresholds.EMPTY);
            });
        } finally {
            if (projectId != null) {
                jdbc.update("DELETE FROM project_membership WHERE project_id = ?", projectId);
                jdbc.update("DELETE FROM project WHERE public_id = ?", projectId);
            }
            if (departmentId != null) {
                jdbc.update("DELETE FROM department WHERE department_id = ?", departmentId);
            }
            if (resolverId != null) {
                jdbc.update("DELETE FROM jira_account_links WHERE account_id = ?", resolverId);
                jdbc.update("DELETE FROM app_user WHERE id = ?", resolverId);
            }
            if (pmId != null) {
                jdbc.update("DELETE FROM app_user WHERE id = ?", pmId);
            }
        }
    }

    @Test
    void assistSwitchAndThresholdOfTheProjectReplaceTheStandIn_BUG_565_AC_022_1_AC_022_7_AC_015_7() {
        assertThat(context.getBeansOfType(AssistSettings.class).values())
                .singleElement()
                .isInstanceOf(ProjectAssistSettings.class);
        assertThat(context.getBeansOfType(vn.tsolve.analytics.service.port.AssistSettings.class)
                        .values())
                .singleElement()
                .isInstanceOf(ProjectConfidenceThreshold.class);
        AssistSettings assist = context.getBean(AssistSettings.class);
        var dashboard = context.getBean(vn.tsolve.analytics.service.port.AssistSettings.class);

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Long departmentId = jdbc.queryForObject(
                "INSERT INTO department (name) VALUES (?) RETURNING department_id",
                Long.class,
                "AssistSettings_" + suffix);
        UUID projectId = null;
        UUID pmId = null;
        try {
            projectId = jdbc.queryForObject(
                    "INSERT INTO project (department_id, jira_project_key) VALUES (?, ?) RETURNING public_id",
                    UUID.class,
                    departmentId,
                    "AST" + suffix.toUpperCase());
            pmId = jdbc.queryForObject(
                    "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, ?, 'ACTIVE', now())"
                            + " RETURNING id",
                    UUID.class,
                    "assist-pm-" + suffix + "@acme.test",
                    "Assist Manager");
            UUID project = projectId;
            UUID manager = pmId;
            tenantContext.runIn(WORKSPACE_ID, () -> {
                // No Project Manager yet: waiting to complete, so Assist is off.
                assertThat(assist.of(project)).isEqualTo(new AssistSetting(false, null));

                jdbc.update(
                        "INSERT INTO project_membership (user_id, project_id, role_in_project)"
                                + " VALUES (?, ?, 'PROJECT_MANAGER')",
                        manager,
                        project);
                assertThat(assist.of(project)).isEqualTo(new AssistSetting(true, null));
                assertThat(dashboard.confidenceThreshold(project)).isEmpty();

                jdbc.update(
                        "UPDATE project SET assist_enabled = false, confidence_threshold = 0.85 WHERE public_id = ?",
                        project);
                assertThat(assist.of(project)).isEqualTo(new AssistSetting(false, 0.85));
                assertThat(dashboard.confidenceThreshold(project)).hasValue(0.85);
            });
        } finally {
            if (projectId != null) {
                jdbc.update("DELETE FROM project_membership WHERE project_id = ?", projectId);
                jdbc.update("DELETE FROM project WHERE public_id = ?", projectId);
            }
            jdbc.update("DELETE FROM department WHERE department_id = ?", departmentId);
            if (pmId != null) {
                jdbc.update("DELETE FROM app_user WHERE id = ?", pmId);
            }
        }
    }

    @Test
    void bridgeSendsIssueTargetAcceptedByRealNotificationService_AC_021_1_AC_021_5() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UUID resolverId = null;
        UUID pmId = null;
        try {
            resolverId = jdbc.queryForObject(
                    "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, ?, 'ACTIVE', now())"
                            + " RETURNING id",
                    UUID.class,
                    "notify-resolver-" + suffix + "@acme.test",
                    "Notify Resolver");
            pmId = jdbc.queryForObject(
                    "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, ?, 'ACTIVE', now())"
                            + " RETURNING id",
                    UUID.class,
                    "notify-pm-" + suffix + "@acme.test",
                    "Notify Manager");

            UUID seededResolverId = resolverId;
            UUID seededPmId = pmId;
            IssueNotice notice = new IssueNotice("ITSUP-12", "VPN drops every hour", "ITSUP");
            String handoverKey = "handover:it:" + suffix;
            String failedKey = "failed:it:" + suffix;
            String failureReason = "Could not assign the issue in Jira: Jira refused the assignee change.";

            tenantContext.runIn(WORKSPACE_ID, () -> {
                notifier.handedOver(notice, Set.of(seededResolverId), handoverKey);
                notifier.handedOver(notice, Set.of(seededResolverId), handoverKey);
                notifier.actionFailed(notice, Set.of(seededPmId), failureReason, failedKey);
            });

            List<Map<String, Object>> resolverRows = jdbc.queryForList("""
                    SELECT type, target_type, target_id, target_title, target_key, jira_issue_key,
                           project_name, text, event_key
                      FROM notification
                     WHERE recipient_account_id = ?
                    """, resolverId);
            assertThat(resolverRows).singleElement().satisfies(row -> {
                assertThat(row.get("type")).isEqualTo("ISSUE_HANDED_OVER");
                assertThat(row.get("target_type")).isEqualTo("ISSUE");
                assertThat(row.get("target_id")).isEqualTo("ITSUP-12");
                assertThat(row.get("target_title")).isEqualTo("VPN drops every hour");
                assertThat(row.get("target_key")).isEqualTo("ITSUP-12");
                assertThat(row.get("jira_issue_key")).isEqualTo("ITSUP-12");
                assertThat(row.get("project_name")).isEqualTo("ITSUP");
                assertThat(row.get("text")).isNull();
                assertThat(row.get("event_key")).isEqualTo(handoverKey);
            });

            List<Map<String, Object>> pmRows = jdbc.queryForList("""
                    SELECT type, target_type, target_id, target_title, target_key, jira_issue_key,
                           project_name, text, event_key
                      FROM notification
                     WHERE recipient_account_id = ?
                    """, pmId);
            assertThat(pmRows).singleElement().satisfies(row -> {
                assertThat(row.get("type")).isEqualTo("ISSUE_ACTION_FAILED");
                assertThat(row.get("target_type")).isEqualTo("ISSUE");
                assertThat(row.get("target_id")).isEqualTo("ITSUP-12");
                assertThat(row.get("target_title")).isEqualTo("VPN drops every hour");
                assertThat(row.get("target_key")).isEqualTo("ITSUP-12");
                assertThat(row.get("jira_issue_key")).isEqualTo("ITSUP-12");
                assertThat(row.get("project_name")).isEqualTo("ITSUP");
                assertThat(row.get("text")).isEqualTo(failureReason);
                assertThat(row.get("event_key")).isEqualTo(failedKey);
            });
        } finally {
            if (resolverId != null) {
                jdbc.update("DELETE FROM notification WHERE recipient_account_id = ?", resolverId);
                jdbc.update("DELETE FROM app_user WHERE id = ?", resolverId);
            }
            if (pmId != null) {
                jdbc.update("DELETE FROM notification WHERE recipient_account_id = ?", pmId);
                jdbc.update("DELETE FROM app_user WHERE id = ?", pmId);
            }
        }
    }

    private static Object invoke(Object target, String methodName, Class<?>[] parameterTypes, Object... args) {
        Method method = ReflectionUtils.findMethod(target.getClass(), methodName, parameterTypes);
        assertThat(method)
                .as("method %s on %s", methodName, target.getClass().getName())
                .isNotNull();
        ReflectionUtils.makeAccessible(method);
        return ReflectionUtils.invokeMethod(method, target, args);
    }
}
