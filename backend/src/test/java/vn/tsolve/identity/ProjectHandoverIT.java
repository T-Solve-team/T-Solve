package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.session.WebSessionStore;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.service.ReviewWorkspaceAccess;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
@Import({JiraUserReconciliationIT.Fixtures.class, ProjectHandoverIT.Listeners.class})
class ProjectHandoverIT {
    private static final UUID WORKSPACE = TwoTenantDatabases.ACME;
    private static final ProjectRoleMapping MANAGER =
            new ProjectRoleMapping("manager", "Manager", ProjectRole.PROJECT_MANAGER);

    @Autowired
    private JiraUserReconciler reconciler;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ProjectRoles projectRoles;

    @Autowired
    private ReviewWorkspaceAccess reviewAccess;

    @Autowired
    private TransactionOperations transactions;

    @Autowired
    private RecordingListener listener;

    @Autowired
    private JiraUserReconciliationIT.RecordingAudit audit;

    @Autowired
    private JiraUserReconciliationIT.RecordingRegistry registry;

    @MockBean
    private WebSessionStore sessions;

    private final JdbcTemplate db = new JdbcTemplate(JiraUserReconciliationIT.Fixtures.A);
    private ActiveJiraProject project;

    @BeforeEach
    void reset() {
        db.execute("TRUNCATE ticket, app_user, project, department CASCADE");
        audit.fail = false;
        audit.events.clear();
        registry.refused = null;
        registry.claims.clear();
        registry.releases.clear();
        listener.events.clear();
        listener.committedManagers.clear();
        listener.notifications.attempts.clear();
        listener.notifications.delivered.clear();
        listener.notifications.fail = false;
        listener.failAfterNotify = false;

        UUID projectId = UUID.randomUUID();
        db.update("INSERT INTO department(name, status) VALUES ('Support', 'ACTIVE')");
        db.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                SELECT ?, department_id, 'HELP', 'ACTIVE' FROM department WHERE name = 'Support'
                """, projectId);
        project = new ActiveJiraProject(projectId, "10000", "HELP", "Support");
    }

    @Test
    void publishesOnlyAfterCommitAndPrefersNewManagers_AC_016_1() {
        UUID previous = manager("previous", "Previous", "T_SOLVE");
        UUID remaining = manager("remaining", "Remaining", "T_SOLVE");
        UUID incoming = account("incoming", "Incoming", "T_SOLVE");
        var snapshot =
                mapped(Set.of("remaining", "incoming"), user("remaining", "Remaining"), user("incoming", "Incoming"));

        scope.runIn(
                WORKSPACE,
                () -> transactions.execute(status -> {
                    reconciler.reconcile(UUID.randomUUID(), snapshot);
                    assertThat(listener.events).isEmpty();
                    status.setRollbackOnly();
                    return null;
                }));
        assertThat(listener.events).isEmpty();
        assertThat(pendingCount()).isZero();
        assertThat(managers()).containsExactlyInAnyOrder(previous, remaining);

        sync(snapshot);
        assertThat(listener.events).singleElement().satisfies(event -> {
            assertThat(event.projectId()).isEqualTo(project.projectId());
            assertThat(event.previousAccountId()).isEqualTo(previous);
            assertThat(event.recipientAccountIds()).containsExactly(incoming);
            assertThat(event.time()).isNotNull();
        });
        assertThat(listener.committedManagers).containsExactly(Set.of(remaining, incoming));
        assertThat(pendingCount()).isZero();
    }

    @Test
    void handsOverWhenAnInactiveAccountsManagerRowIsRemoved_AC_016_1() {
        UUID previous = manager("previous", "Previous", "T_SOLVE");
        db.update("UPDATE app_user SET status = 'DEACTIVATED', deactivation_reason = 'ADMIN' WHERE id = ?", previous);
        UUID remaining = manager("remaining", "Remaining", "T_SOLVE");

        sync(mapped(Set.of("remaining"), user("remaining", "Remaining")));

        assertThat(listener.events).singleElement().satisfies(event -> {
            assertThat(event.previousAccountId()).isEqualTo(previous);
            assertThat(event.recipientAccountIds()).containsExactly(remaining);
        });
    }

    @Test
    void notifiesBothSidesWithTargetTextAndOriginKey_AC_016_2() {
        UUID previous = manager("previous", null, "JIRA");
        UUID recipient = manager("remaining", "Remaining Manager", "T_SOLVE");
        UUID other = manager("other", null, "T_SOLVE");
        UUID runId = sync(new JiraUserSnapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(project),
                List.of(),
                List.of(),
                Map.of(),
                Map.of()));

        assertThat(listener.notifications.attempts)
                .containsExactly(new NotificationCall(
                        Set.of(previous, recipient, other),
                        "PROJECT_HANDED_OVER",
                        new Target("PROJECT", project.projectId().toString(), "HELP", null, "Support"),
                        "Handed over from previous@example.test to Remaining Manager, other@example.test",
                        runId + ":" + previous));
        assertThat(db.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, previous))
                .isEqualTo("DEACTIVATED");
        assertThat(db.queryForObject("""
                SELECT role_in_project FROM project_membership WHERE user_id = ? AND project_id = ?
                """, String.class, previous, project.projectId()))
                .isEqualTo("PROJECT_MANAGER");
    }

    @Test
    void releasesPendingWhenManagersReturn_AC_016_3() {
        UUID previous = manager("previous", "Previous", "T_SOLVE");
        UUID incoming = account("incoming", "Incoming", "T_SOLVE");
        UUID origin = sync(mapped(Set.of()));
        sync(mapped(Set.of()));
        assertThat(listener.events).isEmpty();
        assertThat(pendingCount()).isEqualTo(1);

        sync(mapped(Set.of("incoming"), user("incoming", "Incoming")));
        assertThat(listener.events).singleElement().satisfies(event -> {
            assertThat(event.recipientAccountIds()).containsExactly(incoming);
            assertThat(event.eventKey()).isEqualTo(origin + ":" + previous);
        });
        assertThat(pendingCount()).isZero();
    }

    @Test
    void retriesListenerAndNotifyFailuresWithoutUndoOrDuplicate_AC_016_4() {
        UUID previous = manager("previous", "Previous", "T_SOLVE");
        UUID incoming = account("incoming", "Incoming", "T_SOLVE");
        account("additional", "Additional", "T_SOLVE");
        var first = mapped(Set.of("incoming"), user("incoming", "Incoming"));
        listener.notifications.fail = true;
        UUID origin = sync(first);
        assertThat(managers()).containsExactly(incoming);
        assertThat(pendingCount()).isEqualTo(1);
        assertThat(listener.notifications.delivered).isEmpty();

        listener.notifications.fail = false;
        listener.failAfterNotify = true;
        var next =
                mapped(Set.of("incoming", "additional"), user("incoming", "Renamed"), user("additional", "Additional"));
        sync(next);
        assertThat(pendingCount()).isEqualTo(1);

        listener.failAfterNotify = false;
        sync(next);
        sync(next);
        assertThat(pendingCount()).isZero();
        NotificationCall original = listener.notifications.attempts.getFirst();
        assertThat(original.eventKey()).isEqualTo(origin + ":" + previous);
        assertThat(original.recipients()).containsExactlyInAnyOrder(previous, incoming);
        assertThat(listener.notifications.attempts).containsExactly(original, original, original);
        assertThat(listener.notifications.delivered)
                .containsExactlyInAnyOrder(
                        new Delivery(previous, original.type(), original.target(), original.eventKey()),
                        new Delivery(incoming, original.type(), original.target(), original.eventKey()));
        ProjectHandedOver event = listener.events.getFirst();
        assertThat(listener.events).containsExactly(event, event, event);
    }

    @Test
    void ignoresAddOnlyChanges_AC_016_5() {
        UUID existing = manager("existing", "Existing", "T_SOLVE");
        UUID incoming = account("incoming", "Incoming", "T_SOLVE");
        sync(mapped(Set.of("existing", "incoming"), user("existing", "Existing"), user("incoming", "Incoming")));
        assertThat(managers()).containsExactlyInAnyOrder(existing, incoming);
        assertThat(listener.events).isEmpty();
        assertThat(listener.notifications.attempts).isEmpty();
        assertThat(pendingCount()).isZero();
    }

    @Test
    void followsNewManagersWithoutMovingReviewRows_AC_016_6() {
        UUID previous = manager("previous", "Previous", "T_SOLVE");
        UUID incoming = account("incoming", "Incoming", "T_SOLVE");
        UUID ticket = db.queryForObject("""
                INSERT INTO ticket(project_id, source_ticket_id, source, status, title, root_cause, resolution_steps,
                                   review_queue_entered_at)
                VALUES (?, 'HELP-1', 'MANUAL', 'PENDING_REVIEW', 'Review me', 'Cause', 'Steps', now())
                RETURNING ticket_id
                """, UUID.class, project.projectId());
        db.update("""
                INSERT INTO ticket_decision(ticket_id, reviewer_id, decision, feedback)
                VALUES (?, ?, 'CHANGES_REQUESTED', 'Please clarify')
                """, ticket, previous);
        Map<String, Object> solutionAndReview = db.queryForMap("SELECT * FROM ticket WHERE ticket_id = ?", ticket);
        Map<String, Object> decision = db.queryForMap("SELECT * FROM ticket_decision WHERE ticket_id = ?", ticket);
        assertThat(managers()).containsExactly(previous);
        assertThat(canReview(previous)).isTrue();
        assertThat(canReview(incoming)).isFalse();

        sync(mapped(Set.of("incoming"), user("incoming", "Incoming")));

        assertThat(managers()).containsExactly(incoming);
        assertThat(canReview(previous)).isFalse();
        assertThat(canReview(incoming)).isTrue();
        assertThat(db.queryForList("SELECT * FROM ticket WHERE project_id = ?", project.projectId()))
                .containsExactly(solutionAndReview);
        assertThat(db.queryForList("SELECT * FROM ticket_decision WHERE ticket_id = ?", ticket))
                .containsExactly(decision);
    }

    private UUID sync(JiraUserSnapshot snapshot) {
        UUID runId = UUID.randomUUID();
        scope.runIn(WORKSPACE, () -> reconciler.reconcile(runId, snapshot));
        return runId;
    }

    private JiraUserSnapshot mapped(Set<String> managers, User... users) {
        return new JiraUserSnapshot(
                new JiraMappingResponse(List.of(MANAGER), List.of(), List.of()),
                List.of(project),
                List.of(users),
                List.of(),
                Map.of(),
                Map.of(project.projectId(), Map.of(MANAGER.jiraRoleId(), managers)));
    }

    private static User user(String name, String fullName) {
        return new User(name, fullName, name + "@example.test");
    }

    private UUID account(String name, String fullName, String source) {
        UUID id = UUID.randomUUID();
        db.update("""
                INSERT INTO app_user(id, email, full_name, source, status, created_at)
                VALUES (?, ?, ?, ?, 'ACTIVE', now())
                """, id, name + "@example.test", fullName, source);
        return id;
    }

    private UUID manager(String name, String fullName, String source) {
        UUID id = account(name, fullName, source);
        db.update("""
                INSERT INTO project_membership(project_id, user_id, role_in_project)
                VALUES (?, ?, 'PROJECT_MANAGER')
                """, project.projectId(), id);
        return id;
    }

    private Set<UUID> managers() {
        return scope.runIn(WORKSPACE, () -> projectRoles.projectManagers(project.projectId()));
    }

    private boolean canReview(UUID accountId) {
        return scope.runIn(
                WORKSPACE,
                () -> reviewAccess.managedProjectIds(accountId).orElseThrow().contains(project.projectId()));
    }

    private int pendingCount() {
        return db.queryForObject("SELECT count(*) FROM project_handover_pending", Integer.class);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Listeners {
        @Bean
        RecordingListener handoverListener() {
            return new RecordingListener();
        }
    }

    record Target(String targetType, String targetId, String title, String key, String projectName) {}

    record NotificationCall(Set<UUID> recipients, String type, Target target, String text, String eventKey) {}

    record Delivery(UUID recipient, String type, Target target, String eventKey) {}

    static class RecordingNotificationService {
        final List<NotificationCall> attempts = new ArrayList<>();
        final Set<Delivery> delivered = new HashSet<>();
        boolean fail;

        void notify(Set<UUID> recipientAccountIds, String type, Target target, String text, String eventKey) {
            var call = new NotificationCall(recipientAccountIds, type, target, text, eventKey);
            attempts.add(call);
            if (fail) {
                throw new IllegalStateException("notification unavailable");
            }
            recipientAccountIds.forEach(recipient -> delivered.add(new Delivery(recipient, type, target, eventKey)));
        }
    }

    static class RecordingListener {
        final List<ProjectHandedOver> events = new ArrayList<>();
        final List<Set<UUID>> committedManagers = new ArrayList<>();
        final RecordingNotificationService notifications = new RecordingNotificationService();
        private final JdbcTemplate committedDb = new JdbcTemplate(JiraUserReconciliationIT.Fixtures.A);
        boolean failAfterNotify;

        @EventListener
        @Order(0)
        public void notifyBothSides(ProjectHandedOver event) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            events.add(event);
            committedManagers.add(Set.copyOf(committedDb.queryForList("""
                    SELECT m.user_id FROM project_membership m JOIN app_user u ON u.id = m.user_id
                    WHERE m.project_id = ? AND m.role_in_project = 'PROJECT_MANAGER' AND u.status = 'ACTIVE'
                    """, UUID.class, event.projectId())));
            var bothSides = new HashSet<>(event.recipientAccountIds());
            bothSides.add(event.previousAccountId());
            notifications.notify(
                    Set.copyOf(bothSides),
                    "PROJECT_HANDED_OVER",
                    new Target(
                            "PROJECT", event.projectId().toString(), event.projectKey(), null, event.departmentName()),
                    event.notificationText(),
                    event.eventKey());
        }

        @EventListener
        @Order(1)
        public void anotherListener(ProjectHandedOver event) {
            if (failAfterNotify) {
                throw new IllegalStateException("another listener unavailable");
            }
        }
    }
}
