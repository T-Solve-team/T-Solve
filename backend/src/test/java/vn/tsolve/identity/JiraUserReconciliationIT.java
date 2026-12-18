package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.AccountSignInService;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.jiralink.JiraAccountLinkRepository;
import vn.tsolve.identity.repository.AccountHandoverRepository;
import vn.tsolve.identity.repository.JiraMappingRepository;
import vn.tsolve.identity.repository.JiraUserSyncRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.service.ProjectHandoverService;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.service.impl.JiraUserReconcilerImpl;
import vn.tsolve.identity.session.SessionCookie;
import vn.tsolve.identity.session.WebSession;
import vn.tsolve.identity.session.WebSessionStore;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.InMemoryWorkspaceLookup;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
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
@AutoConfigureMockMvc
@Import(JiraUserReconciliationIT.Fixtures.class)
class JiraUserReconciliationIT {
    private static final UUID ACME = TwoTenantDatabases.ACME;
    private static final UUID BETA = TwoTenantDatabases.BETA;
    private static final String WARNING = "LAST_ADMIN_REMOVED_FROM_JIRA";

    @Autowired
    private JiraUserReconciler reconciler;

    @Autowired
    private TenantScope scope;

    @Autowired
    private RecordingRegistry registry;

    @Autowired
    private RecordingAudit audit;

    @Autowired
    private JiraUserSyncRepository repository;

    @Autowired
    private JiraMappingRepository mappings;

    @Autowired
    private UserRoleUpdateRepository updates;

    @Autowired
    private AccountHandoverRepository handovers;

    @Autowired
    private JiraAccountLinkRepository links;

    @Autowired
    private IdentityClock clock;

    @Autowired
    private TransactionOperations transactions;

    @Autowired
    private AccountSignInService signIn;

    @Autowired
    private ProjectRoles projectRoles;

    @Autowired
    private ProjectHandoverService projectHandovers;

    @Autowired
    private MockMvc mvc;

    @MockBean
    private WebSessionStore sessions;

    private final JdbcTemplate db = new JdbcTemplate(Fixtures.A);
    private final JdbcTemplate beta = new JdbcTemplate(Fixtures.B);

    @BeforeEach
    void reset() {
        for (JdbcTemplate database : List.of(db, beta)) {
            database.execute("TRUNCATE app_user, project, department CASCADE");
        }
        registry.claims.clear();
        registry.releases.clear();
        registry.refused = null;
        audit.events.clear();
        audit.fail = false;
    }

    @Test
    void claimsBeforeCreateAndSkipsRefusal_AC_013_5() {
        registry.refused = "blocked@example.test";
        String name = "😀".repeat(101);
        var result = reconcile(snapshot(new User("new", name, "New@EXAMPLE.TEST"), user("blocked")));

        assertThat(registry.claims).containsExactly("new@example.test", "blocked@example.test");
        assertThat(registry.releases).isEmpty();
        assertThat(result.created()).isEqualTo(1);
        assertThat(result.skipped()).containsExactly(new SkippedUser("blocked", SkipReason.OTHER_WORKSPACE));
        UUID id = accountId("new");
        assertThat(account(id))
                .containsEntry("full_name", "😀".repeat(100))
                .containsEntry("source", "JIRA")
                .containsEntry("status", "ACTIVE");
        assertThat(link("new")).isEqualTo(id);
        assertThat(accountId("blocked")).isNull();
    }

    @Test
    void takesOverManualAccountAndReplacesLink_AC_013_6_AC_014_5_AC_001_79() {
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null);
        addLink("previous", id);
        var result = reconcile(snapshot(new User("new", "Jira Name", "MANUAL@example.test")));

        assertThat(result.created()).isZero();
        assertThat(result.updated()).isEqualTo(1);
        assertThat(registry.claims).isEmpty();
        assertThat(account(id)).containsEntry("full_name", "Jira Name").containsEntry("source", "JIRA");
        assertThat(link("previous")).isNull();
        assertThat(link("new")).isEqualTo(id);
    }

    @Test
    void restoresEarlierLinkWhenReplacementFails_AC_001_79_AC_013_25() {
        var support = department("Support");
        var ops = department("Operations");
        var managed = project(support, "MANAGED", "ACTIVE");
        var resolved = project(support, "RESOLVED", "ACTIVE");
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null, "PROJECT_MANAGER", "TICKET_RESOLVER");
        db.update(
                "UPDATE app_user SET department_id = (SELECT department_id FROM department WHERE public_id = ?)"
                        + " WHERE id = ?",
                support.departmentId(),
                id);
        addMember(managed, id, "PROJECT_MANAGER");
        addMember(resolved, id, "MEMBER");
        addLink("previous", id);
        var before = account(id);
        var mapping = new JiraMappingResponse(
                roleMapping().projectRoles(), List.of(new GroupMapping("ops", "Ops", ops)), List.of());
        db.execute(
                "ALTER TABLE jira_account_links ADD CONSTRAINT reject_link CHECK (tracker_account_id NOT LIKE 'reject%')");
        try {
            var result = reconcile(snapshot(
                    mapping,
                    List.of(managed, resolved),
                    List.of(new User("reject", "Jira Name", "manual@example.test"), user("reject-new"), user("other")),
                    Map.of("ops", Set.of("reject")),
                    Map.of(managed.projectId(), Map.of("resolver", Set.of("other")))));
            assertThat(result.skipped())
                    .containsExactly(
                            new SkippedUser("Jira Name", SkipReason.IDENTITY_CONFLICT),
                            new SkippedUser("reject-new", SkipReason.IDENTITY_CONFLICT));
            assertThat(result.created()).isEqualTo(1);
            assertThat(result.updated()).isZero();
            assertThat(result.deactivated()).isZero();
            assertThat(link("previous")).isEqualTo(id);
            assertThat(link("reject")).isNull();
            assertThat(account(id))
                    .isEqualTo(before)
                    .containsEntry("source", "T_SOLVE")
                    .containsEntry("full_name", "manual")
                    .containsEntry("status", "ACTIVE")
                    .containsEntry("department", support.departmentId());
            assertThat(roles(id)).containsExactlyInAnyOrder("PROJECT_MANAGER", "TICKET_RESOLVER");
            assertThat(members(managed))
                    .containsExactlyInAnyOrderEntriesOf(Map.of(id, "PROJECT_MANAGER", accountId("other"), "MEMBER"));
            assertThat(members(resolved)).containsExactlyEntriesOf(Map.of(id, "MEMBER"));
            assertThat(accountId("reject-new")).isNull();
            assertThat(registry.releases).containsExactly("reject-new@example.test");
        } finally {
            db.execute("ALTER TABLE jira_account_links DROP CONSTRAINT reject_link");
        }
    }

    @Test
    void leavesJiraAccountsUntouchedAndUnauditedWhenLinkReplacementFails_AC_013_25_AC_013_20() {
        var support = department("Support");
        var ops = department("Operations");
        var managed = project(support, "MANAGED", "ACTIVE");
        var resolved = project(support, "RESOLVED", "ACTIVE");
        UUID activeId = account("active-jira", "JIRA", "ACTIVE", null, "PROJECT_MANAGER", "TICKET_RESOLVER");
        UUID removedId = account("removed-jira", "JIRA", "DEACTIVATED", "REMOVED_FROM_JIRA", "TICKET_RESOLVER");
        for (UUID id : List.of(activeId, removedId)) {
            db.update(
                    "UPDATE app_user SET department_id = (SELECT department_id FROM department WHERE public_id = ?)"
                            + " WHERE id = ?",
                    support.departmentId(),
                    id);
        }
        addMember(managed, activeId, "PROJECT_MANAGER");
        addMember(resolved, activeId, "MEMBER");
        addMember(resolved, removedId, "MEMBER");
        addLink("previous-active", activeId);
        addLink("previous-removed", removedId);
        var beforeActive = account(activeId);
        var beforeRemoved = account(removedId);
        var mapping = new JiraMappingResponse(
                roleMapping().projectRoles(), List.of(new GroupMapping("ops", "Ops", ops)), List.of());
        db.execute(
                "ALTER TABLE jira_account_links ADD CONSTRAINT reject_link CHECK (tracker_account_id NOT LIKE 'reject%')");
        try {
            var result = reconcile(snapshot(
                    mapping,
                    List.of(managed, resolved),
                    List.of(
                            new User("reject-active", "Renamed Active", "active-jira@example.test"),
                            new User("reject-removed", "Renamed Removed", "removed-jira@example.test"),
                            user("other")),
                    Map.of("ops", Set.of("reject-active", "reject-removed")),
                    Map.of(managed.projectId(), Map.of("resolver", Set.of("other")))));
            assertThat(result.skipped())
                    .containsExactlyInAnyOrder(
                            new SkippedUser("Renamed Active", SkipReason.IDENTITY_CONFLICT),
                            new SkippedUser("Renamed Removed", SkipReason.IDENTITY_CONFLICT));
            assertThat(result.created()).isEqualTo(1);
            assertThat(result.updated()).isZero();
            assertThat(result.deactivated()).isZero();
            assertThat(result.reactivated()).isZero();
            assertThat(link("previous-active")).isEqualTo(activeId);
            assertThat(link("reject-active")).isNull();
            assertThat(link("previous-removed")).isEqualTo(removedId);
            assertThat(link("reject-removed")).isNull();
            assertThat(account(activeId))
                    .isEqualTo(beforeActive)
                    .containsEntry("source", "JIRA")
                    .containsEntry("full_name", "active-jira")
                    .containsEntry("status", "ACTIVE")
                    .containsEntry("deactivation_reason", null)
                    .containsEntry("department", support.departmentId());
            assertThat(account(removedId))
                    .isEqualTo(beforeRemoved)
                    .containsEntry("source", "JIRA")
                    .containsEntry("full_name", "removed-jira")
                    .containsEntry("status", "DEACTIVATED")
                    .containsEntry("deactivation_reason", "REMOVED_FROM_JIRA")
                    .containsEntry("department", support.departmentId());
            assertThat(roles(activeId)).containsExactlyInAnyOrder("PROJECT_MANAGER", "TICKET_RESOLVER");
            assertThat(roles(removedId)).containsExactly("TICKET_RESOLVER");
            assertThat(members(managed))
                    .containsExactlyInAnyOrderEntriesOf(
                            Map.of(activeId, "PROJECT_MANAGER", accountId("other"), "MEMBER"));
            assertThat(members(resolved))
                    .containsExactlyInAnyOrderEntriesOf(Map.of(activeId, "MEMBER", removedId, "MEMBER"));
            assertThat(audit.events).extracting(AuditEvent::accountId).containsExactly(accountId("other"));
        } finally {
            db.execute("ALTER TABLE jira_account_links DROP CONSTRAINT reject_link");
        }
    }

    @Test
    void keepsUnbackedProjectRolesOfConflictingUser_BUG_432_AC_013_25() {
        UUID conflicting = account("same", "JIRA", "ACTIVE", null, "PROJECT_MANAGER", "TICKET_RESOLVER");
        UUID stale = account("stale", "T_SOLVE", "ACTIVE", null, "PROJECT_MANAGER");
        addLink("first", conflicting);
        var before = account(conflicting);

        var result = reconcile(snapshot(
                new User("first", "One", "SAME@example.test"), new User("second", "Two", "same@example.test")));

        assertThat(result.skipped())
                .containsExactly(
                        new SkippedUser("One", SkipReason.IDENTITY_CONFLICT),
                        new SkippedUser("Two", SkipReason.IDENTITY_CONFLICT));
        assertThat(result.deactivated()).isZero();
        assertThat(account(conflicting)).isEqualTo(before);
        assertThat(roles(conflicting)).containsExactlyInAnyOrder("PROJECT_MANAGER", "TICKET_RESOLVER");
        assertThat(roles(stale)).isEmpty();
        assertThat(audit.events).extracting(AuditEvent::accountId).containsExactly(stale);
    }

    @Test
    void keepsUnbackedProjectRolesWhenLinkWriteFails_BUG_432_AC_013_25() {
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null, "PROJECT_MANAGER", "TICKET_RESOLVER");
        addLink("previous", id);
        var before = account(id);
        db.execute(
                "ALTER TABLE jira_account_links ADD CONSTRAINT reject_link CHECK (tracker_account_id NOT LIKE 'reject%')");
        try {
            var result = reconcile(snapshot(new User("reject", "Jira Name", "manual@example.test")));

            assertThat(result.skipped()).containsExactly(new SkippedUser("Jira Name", SkipReason.IDENTITY_CONFLICT));
            assertThat(result.created()).isZero();
            assertThat(result.updated()).isZero();
            assertThat(result.deactivated()).isZero();
            assertThat(link("previous")).isEqualTo(id);
            assertThat(link("reject")).isNull();
            assertThat(account(id)).isEqualTo(before);
            assertThat(roles(id)).containsExactlyInAnyOrder("PROJECT_MANAGER", "TICKET_RESOLVER");
            assertThat(audit.events).isEmpty();
        } finally {
            db.execute("ALTER TABLE jira_account_links DROP CONSTRAINT reject_link");
        }
    }

    @Test
    void setsClearsAndFlagsDepartment_AC_013_7() {
        var support = department("Support");
        var ops = department("Operations");
        var groupA = new GroupMapping("first", "First", support);
        var groupB = new GroupMapping("second", "Second", ops);
        var sameDepartment = new GroupMapping("same", "Same Department", support);
        var mapping = new JiraMappingResponse(List.of(), List.of(groupA, groupB, sameDepartment), List.of());
        var people = List.of(user("person"));
        reconcile(snapshot(
                mapping, List.of(), people, Map.of("first", Set.of("person"), "same", Set.of("person")), Map.of()));
        UUID id = accountId("person");
        assertThat(account(id))
                .containsEntry("department", support.departmentId())
                .containsEntry("department_conflict", false);

        var both = Map.of("first", Set.of("person"), "second", Set.of("person"));
        reconcile(snapshot(mapping, List.of(), people, both, Map.of()));
        assertThat(account(id)).containsEntry("department", null).containsEntry("department_conflict", true);

        db.update(
                "UPDATE department SET status = 'HIDDEN' WHERE public_id IN (?, ?)",
                support.departmentId(),
                ops.departmentId());
        reconcile(snapshot(mapping, List.of(), people, both, Map.of()));
        assertThat(account(id)).containsEntry("department", null).containsEntry("department_conflict", false);
    }

    @Test
    void replacesActiveProjectMembershipsWithManagerPriority_AC_013_8() {
        var department = department("Support");
        var active = project(department, "ACTIVE", "ACTIVE");
        var archived = project(department, "OLD", "REMOVED");
        UUID old = account("old", "T_SOLVE", "ACTIVE", null);
        addMember(active, old, "MEMBER");
        addMember(archived, old, "PROJECT_MANAGER");

        reconcile(snapshot(
                roleMapping(),
                List.of(active),
                List.of(user("both"), user("second"), user("resolver")),
                Map.of(),
                Map.of(
                        active.projectId(),
                        Map.of(
                                "manager",
                                Set.of("both", "second"),
                                "resolver",
                                Set.of("both", "resolver", "outside-snapshot")))));

        assertThat(members(active))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        accountId("both"),
                        "PROJECT_MANAGER",
                        accountId("second"),
                        "PROJECT_MANAGER",
                        accountId("resolver"),
                        "MEMBER"));
        assertThat(members(archived)).containsExactlyEntriesOf(Map.of(old, "PROJECT_MANAGER"));
        assertThat(scope.runIn(ACME, () -> projectRoles.projectManagers(active.projectId())))
                .containsExactlyInAnyOrder(accountId("both"), accountId("second"));
        assertThat(scope.runIn(ACME, () -> projectRoles.resolvers(active.projectId())))
                .containsExactly(accountId("resolver"));
    }

    @Test
    void keepsMembershipWithoutRoleMappings_AC_013_9() {
        var project = project(department("Support"), "LIVE", "ACTIVE");
        UUID id = account("local", "T_SOLVE", "ACTIVE", null);
        addMember(project, id, "MEMBER");
        var before = db.queryForList("SELECT * FROM project_membership");
        reconcile(snapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(project),
                List.of(user("other")),
                Map.of(),
                Map.of()));
        assertThat(db.queryForList("SELECT * FROM project_membership")).isEqualTo(before);
    }

    @Test
    void derivesProjectRolesAndKeepsManualRoles_AC_013_10() {
        var department = department("Support");
        var active = project(department, "LIVE", "ACTIVE");
        var archived = project(department, "OLD", "REMOVED");
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null, "ADMIN", "KNOWLEDGE_MANAGER");
        addMember(archived, id, "MEMBER");
        UUID stale = account("stale", "T_SOLVE", "ACTIVE", null, "PROJECT_MANAGER");

        reconcile(snapshot(
                roleMapping(),
                List.of(active),
                List.of(user("manual")),
                Map.of(),
                Map.of(active.projectId(), Map.of("manager", Set.of("manual")))));

        assertThat(roles(id))
                .containsExactlyInAnyOrder("ADMIN", "KNOWLEDGE_MANAGER", "TICKET_RESOLVER", "PROJECT_MANAGER");
        assertThat(roles(stale)).isEmpty();
    }

    @Test
    void locksRemovedUserOut_AC_013_11() throws Exception {
        UUID id = account("gone", "JIRA", "ACTIVE", null);
        var session = new WebSession(
                WebSession.Kind.WORKSPACE,
                ACME,
                id,
                null,
                InMemoryWorkspaceLookup.ACME.siteHost(),
                null,
                Instant.now(),
                Instant.now());
        when(sessions.find("existing")).thenReturn(Optional.of(session));
        var request =
                get("http://" + session.siteHost() + "/api/v1/me").cookie(new Cookie(SessionCookie.NAME, "existing"));
        mvc.perform(request).andExpect(status().isOk());

        assertThat(reconcile(snapshot()).deactivated()).isEqualTo(1);
        assertThat(account(id))
                .containsEntry("status", "DEACTIVATED")
                .containsEntry("deactivation_reason", "REMOVED_FROM_JIRA");
        assertThat(scope.runIn(ACME, () -> signIn.signIn("subject", "gone@example.test", "Gone"))
                        .status())
                .isEqualTo(AccountSignInService.Status.DEACTIVATED);
        mvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG10"));
        verify(sessions).end("existing");
    }

    @Test
    void opensOnlyOrphanedSpacesAndClosesWhenCovered_AC_013_13() {
        UUID outgoing = account("outgoing", "JIRA", "ACTIVE", null, "KNOWLEDGE_MANAGER");
        UUID covered = account("covered", "JIRA", "ACTIVE", null, "KNOWLEDGE_MANAGER");
        UUID peer = account("peer", "T_SOLVE", "ACTIVE", null, "KNOWLEDGE_MANAGER");
        UUID orphan = space("Orphan", outgoing);
        UUID second = space("Second orphan", outgoing);
        space("Covered", outgoing, covered, peer);

        assertThat(reconcile(snapshot()).deactivated()).isEqualTo(2);
        assertThat(handoverSpaces(outgoing)).containsExactlyInAnyOrder(orphan, second);
        assertThat(handoverSpaces(covered)).isEmpty();
        assertThat(reconcile(snapshot()).deactivated()).isZero();
        assertThat(handoverSpaces(outgoing)).containsExactlyInAnyOrder(orphan, second);

        assignSpace(orphan, peer);
        reconcile(snapshot());
        assertThat(handoverSpaces(outgoing)).containsExactly(second);

        assignSpace(second, peer);
        reconcile(snapshot());
        assertThat(handoverSpaces(outgoing)).isEmpty();
    }

    @Test
    void preservesThenDeactivatesLastAdmin_AC_013_12() {
        UUID id = account("admin", "JIRA", "ACTIVE", null, "ADMIN");
        var project = project(department("Support"), "LIVE", "ACTIVE");
        addMember(project, id, "PROJECT_MANAGER");
        var result = reconcile(snapshot(roleMapping(), List.of(project), List.of(), Map.of(), Map.of()));
        assertThat(result.warnings()).containsExactly(WARNING);
        assertThat(account(id)).containsEntry("status", "ACTIVE");
        assertThat(audit.events).singleElement().satisfies(event -> {
            assertThat(event.accountId()).isEqualTo(id);
            assertThat(event.details()).containsKeys("before", "after").containsEntry("warning", WARNING);
        });

        account("replacement", "T_SOLVE", "ACTIVE", null, "ADMIN");
        assertThat(reconcile(snapshot()).warnings()).isEmpty();
        assertThat(account(id)).containsEntry("status", "DEACTIVATED");
    }

    @Test
    void auditsWarningOnlyLastAdminRunOnce_AC_013_12() {
        UUID id = account("admin", "JIRA", "ACTIVE", null, "ADMIN");
        var result = reconcile(snapshot());

        assertThat(List.of(result.created(), result.updated(), result.deactivated(), result.reactivated()))
                .containsOnly(0);
        assertThat(result.warnings()).containsExactly(WARNING);
        assertThat(account(id)).containsEntry("status", "ACTIVE");
        assertThat(audit.events)
                .containsExactly(new AuditEvent(id, "Jira sync", "ROLE_CHANGE", Map.of("warning", WARNING)));
    }

    @Test
    void serializesConcurrentAdminRemovals_AC_013_12() throws Exception {
        UUID first = account("first", "JIRA", "ACTIVE", null, "ADMIN");
        UUID second = account("second", "JIRA", "ACTIVE", null, "ADMIN");
        addLink("first", first);
        addLink("second", second);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var runs = executor.invokeAll(
                    List.<Callable<JiraUserReconciler.Result>>of(
                            () -> reconcile(snapshot(user("first"))), () -> reconcile(snapshot(user("second")))),
                    15,
                    TimeUnit.SECONDS);
            assertThat(runs.get(0).get().deactivated() + runs.get(1).get().deactivated())
                    .isEqualTo(2);
        }
        assertThat(db.queryForObject("SELECT count(*) FROM app_user WHERE status = 'ACTIVE'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void reactivatesOnlyJiraRemovals_AC_013_15() {
        UUID removed = account("back", "JIRA", "DEACTIVATED", "REMOVED_FROM_JIRA");
        UUID manual = account("manual", "JIRA", "DEACTIVATED", "ADMIN");
        assertThat(reconcile(snapshot(user("back"), user("manual"))).reactivated())
                .isEqualTo(1);
        assertThat(account(removed)).containsEntry("status", "ACTIVE").containsEntry("deactivation_reason", null);
        assertThat(account(manual))
                .containsEntry("status", "DEACTIVATED")
                .containsEntry("deactivation_reason", "ADMIN");
    }

    @Test
    void closesOpenHandoverOnReactivation_AC_013_15() {
        UUID back = account("back", "JIRA", "DEACTIVATED", "REMOVED_FROM_JIRA", "KNOWLEDGE_MANAGER");
        UUID stays = account("stays", "JIRA", "DEACTIVATED", "REMOVED_FROM_JIRA", "KNOWLEDGE_MANAGER");
        UUID first = space("First", back);
        UUID second = space("Second", back);
        UUID other = space("Other", stays);
        for (UUID[] row : new UUID[][] {{back, first}, {back, second}, {stays, other}}) {
            db.update("""
                    INSERT INTO account_handover(user_id, space_id)
                    SELECT ?, space_id FROM space WHERE public_id = ?
                    """, row[0], row[1]);
        }

        assertThat(reconcile(snapshot(user("back"))).reactivated()).isEqualTo(1);

        assertThat(account(back)).containsEntry("status", "ACTIVE");
        assertThat(handoverSpaces(back)).isEmpty();
        assertThat(handoverSpaces(stays)).containsExactly(other);
    }

    @Test
    void leavesConflictingUsersAccountUntouched_AC_013_25() {
        UUID same = account("same", "JIRA", "ACTIVE", null);
        UUID removed = account("removed", "JIRA", "DEACTIVATED", "REMOVED_FROM_JIRA");
        UUID owner = account("owner", "JIRA", "ACTIVE", null);
        addLink("first", same);
        addLink("third", owner);
        var support = department("Support");
        db.update(
                "UPDATE app_user SET department_id = (SELECT department_id FROM department WHERE public_id = ?)"
                        + " WHERE id = ?",
                support.departmentId(),
                same);
        var project = project(support, "LIVE", "ACTIVE");
        addMember(project, same, "PROJECT_MANAGER");
        addMember(project, owner, "MEMBER");
        var beforeSame = account(same);
        var beforeRemoved = account(removed);
        var beforeOwner = account(owner);

        var result = reconcile(snapshot(
                roleMapping(),
                List.of(project),
                List.of(
                        new User("first", "One", "SAME@example.test"),
                        new User("second", "Two", "same@example.test"),
                        new User("third", "Three", "elsewhere@example.test"),
                        new User("fourth", "Four", "removed@example.test"),
                        new User("fifth", "Five", "removed@example.test"),
                        user("other")),
                Map.of(),
                Map.of(project.projectId(), Map.of("resolver", Set.of("other", "second")))));

        assertThat(result.skipped()).extracting(SkippedUser::reason).containsOnly(SkipReason.IDENTITY_CONFLICT);
        assertThat(result.deactivated()).isZero();
        assertThat(account(same)).isEqualTo(beforeSame);
        assertThat(account(removed)).isEqualTo(beforeRemoved);
        assertThat(account(owner)).isEqualTo(beforeOwner);
        assertThat(members(project))
                .containsEntry(same, "PROJECT_MANAGER")
                .containsEntry(owner, "MEMBER")
                .containsEntry(accountId("other"), "MEMBER")
                .hasSize(3);
    }

    @Test
    void preservesUnmatchedManualAccount_AC_013_17() {
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null, "ADMIN");
        addLink("old", id);
        var before = account(id);
        reconcile(snapshot(user("other")));
        assertThat(account(id)).isEqualTo(before);
        assertThat(link("old")).isEqualTo(id);
    }

    @Test
    void auditsChangedAccountsOnceAndSkipsNoOps_AC_013_20() {
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null);
        var snapshot = snapshot(new User("manual", "Jira Name", "manual@example.test"), user("new"));
        reconcile(snapshot);
        UUID created = accountId("new");
        var linkRows = db.queryForList("SELECT * FROM jira_account_links ORDER BY tracker_account_id");
        assertThat(audit.events).extracting(AuditEvent::accountId).containsExactlyInAnyOrder(id, created);
        var event = audit.events.stream()
                .filter(row -> row.accountId().equals(id))
                .findFirst()
                .orElseThrow();
        assertThat(event.actor()).isEqualTo("Jira sync");
        assertThat(event.action()).isEqualTo("ROLE_CHANGE");
        assertThat(event.details()).containsKeys("before", "after");
        assertThat(((Map<?, ?>) event.details().get("before")).get("source")).isEqualTo("T_SOLVE");
        assertThat(((Map<?, ?>) event.details().get("after")).get("source")).isEqualTo("JIRA");
        assertThat(((Map<?, ?>) event.details().get("after")).get("roles")).isEqualTo(List.of("EMPLOYEE"));

        audit.events.clear();
        assertThat(reconcile(snapshot).updated()).isZero();
        assertThat(db.queryForList("SELECT * FROM jira_account_links ORDER BY tracker_account_id"))
                .isEqualTo(linkRows);
        assertThat(audit.events).isEmpty();
    }

    @Test
    void rollsBackTenantWritesAndCompensatesNewClaims_AC_013_21() {
        UUID id = account("manual", "T_SOLVE", "ACTIVE", null, "ADMIN");
        addLink("previous", id);
        beta.update(
                "INSERT INTO app_user(id, email, status, created_at) VALUES (?, ?, 'ACTIVE', now())",
                id,
                "manual@example.test");
        var betaBefore = beta.queryForList("SELECT * FROM app_user");
        var project = project(department("Support"), "LIVE", "ACTIVE");
        addMember(project, id, "MEMBER");
        audit.fail = true;
        var snapshot = snapshot(
                roleMapping(),
                List.of(project),
                List.of(user("manual"), user("new")),
                Map.of(),
                Map.of(project.projectId(), Map.of("manager", Set.of("new"))));

        assertThatThrownBy(() -> reconcile(snapshot)).hasMessage("test audit failure");
        assertThat(registry.claims).containsExactly("new@example.test");
        assertThat(registry.releases).containsExactly("new@example.test");
        assertThat(accountId("new")).isNull();
        assertThat(account(id)).containsEntry("source", "T_SOLVE");
        assertThat(roles(id)).containsExactly("ADMIN");
        assertThat(link("previous")).isEqualTo(id);
        assertThat(link("manual")).isNull();
        assertThat(members(project)).containsExactlyEntriesOf(Map.of(id, "MEMBER"));
        assertThat(beta.queryForList("SELECT * FROM app_user")).isEqualTo(betaBefore);
        assertThat(beta.queryForList("SELECT * FROM jira_account_links")).isEmpty();

        audit.fail = false;
        assertThat(reconcile(snapshot).created()).isEqualTo(1);
        assertThat(account(id)).containsEntry("source", "JIRA");
        assertThat(members(project)).containsExactlyEntriesOf(Map.of(accountId("new"), "PROJECT_MANAGER"));
        assertThat(beta.queryForList("SELECT * FROM app_user")).isEqualTo(betaBefore);
        assertThat(beta.queryForList("SELECT * FROM jira_account_links")).isEmpty();
    }

    @Test
    void skipsAllCaseInsensitiveEmailDuplicatesAndPreservesLinks_AC_013_25() {
        UUID id = account("same", "T_SOLVE", "ACTIVE", null);
        addLink("first", id);
        var result = reconcile(snapshot(
                new User("first", "One", "SAME@example.test"), new User("second", "Two", "same@example.test")));

        assertThat(result.skipped())
                .containsExactly(
                        new SkippedUser("One", SkipReason.IDENTITY_CONFLICT),
                        new SkippedUser("Two", SkipReason.IDENTITY_CONFLICT));
        assertThat(registry.claims).isEmpty();
        assertThat(account(id)).containsEntry("source", "T_SOLVE");
        assertThat(link("first")).isEqualTo(id);
        assertThat(link("second")).isNull();
    }

    @Test
    void skipsJiraUserLinkedToAccountUnmatchedByEmail_AC_013_25() {
        UUID owner = account("owner", "T_SOLVE", "ACTIVE", null);
        UUID matched = account("matched", "T_SOLVE", "ACTIVE", null);
        UUID otherOwner = account("other-owner", "T_SOLVE", "ACTIVE", null);
        addLink("first", owner);
        addLink("second", matched);
        addLink("third", otherOwner);
        var result = reconcile(snapshot(
                new User("replacement", "Replacement", "owner@example.test"),
                new User("first", "Conflict", "matched@example.test"),
                new User("third", "No match", "missing@example.test")));

        assertThat(result.skipped())
                .containsExactlyInAnyOrder(
                        new SkippedUser("Conflict", SkipReason.IDENTITY_CONFLICT),
                        new SkippedUser("No match", SkipReason.IDENTITY_CONFLICT),
                        new SkippedUser("Replacement", SkipReason.IDENTITY_CONFLICT));
        assertThat(registry.claims).isEmpty();
        assertThat(account(owner)).containsEntry("source", "T_SOLVE");
        assertThat(account(matched)).containsEntry("source", "T_SOLVE");
        assertThat(link("first")).isEqualTo(owner);
        assertThat(link("second")).isEqualTo(matched);
        assertThat(link("third")).isEqualTo(otherOwner);
        assertThat(link("replacement")).isNull();
    }

    @Test
    void failsBeforeAnyWritesWhenAuditPortIsMissing_AC_013_20() {
        UUID id = account("existing", "JIRA", "ACTIVE", null);
        var withoutAudit = new JiraUserReconcilerImpl(
                scope,
                repository,
                updates,
                handovers,
                mappings,
                links,
                registry,
                Optional.empty(),
                clock,
                projectHandovers);
        assertThatThrownBy(() -> scope.runIn(
                        ACME, () -> transactions.execute(status -> withoutAudit.reconcile(snapshot(user("new"))))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("audit port missing");
        assertThat(registry.claims).isEmpty();
        assertThat(accountId("new")).isNull();
        assertThat(account(id)).containsEntry("status", "ACTIVE");
    }

    private JiraUserReconciler.Result reconcile(JiraUserSnapshot snapshot) {
        return scope.runIn(ACME, () -> reconciler.reconcile(snapshot));
    }

    private static JiraUserSnapshot snapshot(User... users) {
        return snapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(),
                List.of(users),
                Map.of(),
                Map.of());
    }

    private static JiraUserSnapshot snapshot(
            JiraMappingResponse mapping,
            List<ActiveJiraProject> projects,
            List<User> users,
            Map<String, Set<String>> groups,
            Map<UUID, Map<String, Set<String>>> roles) {
        return new JiraUserSnapshot(mapping, projects, users, List.of(), groups, roles);
    }

    private static User user(String name) {
        return new User(name, name, name + "@example.test");
    }

    private static JiraMappingResponse roleMapping() {
        return new JiraMappingResponse(
                List.of(
                        new ProjectRoleMapping("manager", "Managers", ProjectRole.PROJECT_MANAGER),
                        new ProjectRoleMapping("resolver", "Resolvers", ProjectRole.RESOLVER)),
                List.of(),
                List.of());
    }

    private UUID account(String name, String source, String status, String reason, String... roles) {
        UUID id = UUID.randomUUID();
        db.update("""
                INSERT INTO app_user(id, email, full_name, source, status, deactivation_reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now())
                """, id, name + "@example.test", name, source, status, reason);
        for (String role : roles) {
            db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, ?, now())", id, role);
        }
        return id;
    }

    private UUID accountId(String name) {
        return db
                .query(
                        "SELECT id FROM app_user WHERE email = ?",
                        (row, index) -> row.getObject(1, UUID.class),
                        name + "@example.test")
                .stream()
                .findFirst()
                .orElse(null);
    }

    private Map<String, Object> account(UUID id) {
        return db.queryForMap("""
                SELECT u.*, d.public_id AS department FROM app_user u
                LEFT JOIN department d ON d.department_id = u.department_id WHERE u.id = ?
                """, id);
    }

    private List<String> roles(UUID id) {
        return db.queryForList("SELECT role FROM user_role WHERE user_id = ?", String.class, id);
    }

    private void addLink(String key, UUID id) {
        db.update(
                "INSERT INTO jira_account_links(tracker_account_id, account_id, linked_at) VALUES (?, ?, now())",
                key,
                id);
    }

    private UUID link(String key) {
        return db
                .query(
                        "SELECT account_id FROM jira_account_links WHERE tracker_account_id = ?",
                        (row, index) -> row.getObject(1, UUID.class),
                        key)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private DepartmentRefResponse department(String name) {
        UUID id = UUID.randomUUID();
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, ?, 'ACTIVE')", id, name);
        return new DepartmentRefResponse(id, name);
    }

    private UUID space(String name, UUID... managers) {
        UUID id = UUID.randomUUID();
        db.update("""
                INSERT INTO space(public_id, department_id, name, status)
                SELECT ?, department_id, ?, 'ACTIVE' FROM department WHERE public_id = ?
                """, id, name, department(name).departmentId());
        for (UUID manager : managers) {
            assignSpace(id, manager);
        }
        return id;
    }

    private void assignSpace(UUID space, UUID manager) {
        db.update("""
                INSERT INTO space_manager(space_id, user_id, assigned_at)
                SELECT space_id, ?, now() FROM space WHERE public_id = ?
                """, manager, space);
    }

    private List<UUID> handoverSpaces(UUID user) {
        return db.queryForList("""
                SELECT s.public_id FROM account_handover h JOIN space s ON s.space_id = h.space_id
                WHERE h.user_id = ?
                """, UUID.class, user);
    }

    private ActiveJiraProject project(DepartmentRefResponse department, String key, String status) {
        UUID id = UUID.randomUUID();
        db.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                SELECT ?, department_id, ?, ? FROM department WHERE public_id = ?
                """, id, key, status, department.departmentId());
        return new ActiveJiraProject(id, key, key, department.name());
    }

    private void addMember(ActiveJiraProject project, UUID id, String role) {
        db.update(
                "INSERT INTO project_membership(project_id, user_id, role_in_project) VALUES (?, ?, ?)",
                project.projectId(),
                id,
                role);
    }

    private Map<UUID, String> members(ActiveJiraProject project) {
        return db
                .query(
                        "SELECT user_id, role_in_project FROM project_membership WHERE project_id = ?",
                        (row, index) -> Map.entry(row.getObject(1, UUID.class), row.getString(2)),
                        project.projectId())
                .stream()
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    record AuditEvent(UUID accountId, String actor, String action, Map<String, Object> details) {}

    static class RecordingAudit implements JiraSyncAuditLog {
        final List<AuditEvent> events = new ArrayList<>();
        boolean fail;

        @Override
        public void recordRoleChange(UUID accountId, Map<String, Object> details) {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isTrue();
            if (fail) {
                throw new IllegalStateException("test audit failure");
            }
            events.add(new AuditEvent(accountId, ACTOR, ACTION, details));
        }

        @Override
        public void recordMappingChange(Map<String, Object> details) {
            throw new AssertionError("Reconciliation does not change the mapping");
        }
    }

    static class RecordingRegistry implements WorkspaceEmailRegistry {
        private final JdbcTemplate tenantJdbc;
        final List<String> claims = new ArrayList<>();
        final List<String> releases = new ArrayList<>();
        String refused;

        RecordingRegistry(JdbcTemplate tenantJdbc) {
            this.tenantJdbc = tenantJdbc;
        }

        @Override
        public boolean claim(UUID workspaceId, String email) {
            assertThat(workspaceId).isEqualTo(ACME);
            assertThat(tenantJdbc.queryForObject("SELECT count(*) FROM app_user WHERE email = ?", Integer.class, email))
                    .isZero();
            claims.add(email);
            return !email.equals(refused);
        }

        @Override
        public void release(UUID workspaceId, String email) {
            assertThat(workspaceId).isEqualTo(ACME);
            releases.add(email);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        static final DataSource A = TwoTenantDatabases.emptyDatabase("jira_reconcile_a");
        static final DataSource B = secondDatabase();

        private static DataSource secondDatabase() {
            DataSource source = TwoTenantDatabases.emptyDatabase("jira_reconcile_b");
            var migration = new SpringLiquibase();
            migration.setDataSource(source);
            migration.setResourceLoader(new DefaultResourceLoader());
            migration.setChangeLog("classpath:db/changelog/db.changelog-master.xml");
            try {
                migration.afterPropertiesSet();
            } catch (LiquibaseException failure) {
                throw new IllegalStateException(failure);
            }
            return source;
        }

        @Bean
        @Primary
        TwoTenantDatabases.RoutingTenantScope reconciliationScope() {
            return new TwoTenantDatabases.RoutingTenantScope();
        }

        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext reconciliationTenantContext(TwoTenantDatabases.RoutingTenantScope scope) {
            return new TenantContext() {
                @Override
                public Optional<UUID> currentWorkspaceId() {
                    try {
                        return Optional.of(scope.currentWorkspaceId());
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                }

                @Override
                public UUID requireWorkspaceId() {
                    return scope.currentWorkspaceId();
                }

                @Override
                public <T> T runIn(UUID workspaceId, Supplier<T> action) {
                    return scope.runIn(workspaceId, action);
                }

                @Override
                public void runIn(UUID workspaceId, Runnable action) {
                    scope.runIn(workspaceId, () -> {
                        action.run();
                        return null;
                    });
                }
            };
        }

        @Bean
        @Primary
        WorkspaceLookup reconciliationWorkspaces() {
            return new InMemoryWorkspaceLookup();
        }

        @Bean
        @Primary
        DataSource reconciliationDataSource(TwoTenantDatabases.RoutingTenantScope scope) {
            var router = new AbstractRoutingDataSource() {
                @Override
                protected Object determineCurrentLookupKey() {
                    return scope.peek();
                }
            };
            router.setTargetDataSources(Map.of(ACME, A, BETA, B));
            router.setDefaultTargetDataSource(A);
            router.setLenientFallback(false);
            return router;
        }

        @Bean
        @Primary
        RecordingRegistry reconciliationRegistry(JdbcTemplate tenantJdbc) {
            return new RecordingRegistry(tenantJdbc);
        }

        @Bean
        @Primary
        RecordingAudit reconciliationAudit() {
            return new RecordingAudit();
        }
    }
}
