package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.audit.impl.TenantAuditLogImpl;
import vn.tsolve.common.event.JiraSyncFinished;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.UserDepartmentFixtures;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.platform.service.TenantAuditLog;
import vn.tsolve.project.repository.PersonDepartmentsRepository;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.repository.ProjectSyncOutcomeRepository;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.dto.ChatbotProjectCheck;
import vn.tsolve.tracker.dto.TrackerIssueTypes;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.dto.TrackerRole;
import vn.tsolve.tracker.dto.TrackerRoleActors;
import vn.tsolve.tracker.service.TrackerProjectService;

/**
 * Two-tenant integration test over {@link TwoTenantDatabases} proving {@link ProjectSyncListener} reads and writes only
 * the event's Workspace database (AC-015.8) and exercises the new {@link ProjectSettingsRepository} statements against
 * real PostgreSQL without starting a Spring Boot context or extra container.
 */
class ProjectSyncListenerIT {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JdbcTemplate tenantA = TwoTenantDatabases.tenantA();
    private final JdbcTemplate tenantB = TwoTenantDatabases.tenantB();

    private final UUID deptA = UUID.randomUUID();
    private final UUID deptB = UUID.randomUUID();
    private final UUID pmId = UUID.randomUUID();
    private final UUID formerResolverId = UUID.randomUUID();
    private final UUID activeProjectId = UUID.randomUUID();
    private final UUID removedProjectId = UUID.randomUUID();
    private final String suffix =
            UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
    private final String activeKey = "PSL" + suffix + "A";
    private final String removedKey = "PSL" + suffix + "R";

    private RoutingTestTenantContext tenantContext;
    private DataSourceTransactionManager transactionManager;
    private NamedParameterJdbcTemplate routedNamedJdbc;
    private ProjectSettingsRepository settingsRepository;
    private DepartmentDecider decider;
    private ProjectPeople people;
    private TenantAuditLog auditLog;
    private TrackerProjectService tracker;
    private RecordingNotificationService notificationService;
    private ProjectSyncListener listener;

    @BeforeEach
    void setUp() {
        tenantContext = new RoutingTestTenantContext();
        AbstractRoutingDataSource routingDataSource = new AbstractRoutingDataSource() {
            @Override
            protected Object determineCurrentLookupKey() {
                return tenantContext.currentWorkspaceId().orElse(null);
            }
        };
        routingDataSource.setTargetDataSources(Map.of(
                ACME, tenantA.getDataSource(),
                BETA, tenantB.getDataSource()));
        routingDataSource.setLenientFallback(false);
        routingDataSource.afterPropertiesSet();

        transactionManager = new DataSourceTransactionManager(routingDataSource);
        JdbcTemplate routedJdbc = new JdbcTemplate(routingDataSource);
        routedNamedJdbc = new NamedParameterJdbcTemplate(routedJdbc);

        settingsRepository = new ProjectSettingsRepository(routedNamedJdbc);
        PersonDepartmentsRepository personDepartments = new PersonDepartmentsRepository(routedNamedJdbc);
        ProjectRoles projectRoles = new JdbcProjectRoles(routedNamedJdbc);
        people = new MembershipProjectPeople(
                projectRoles, personDepartments, new ProjectMemberRepository(routedNamedJdbc));
        decider = new DepartmentDecider(categoryId -> Optional.empty(), people);
        auditLog = new TenantAuditLogImpl(tenantContext, routedJdbc, objectMapper, transactionManager);
        notificationService = new RecordingNotificationService(tenantContext);
        tracker = new StubTrackerProjectService(activeKey);

        listener = new ProjectSyncListener(
                tenantContext,
                tracker,
                settingsRepository,
                decider,
                people,
                auditLog,
                notificationService,
                transactionManager,
                new ProjectSyncOutcomeRepository(routedNamedJdbc),
                Clock.systemUTC());

        seedTenant(tenantA);
        seedTenant(tenantB);
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(tenantA);
        cleanTenant(tenantB);
    }

    @Test
    void reconcilesOnlyEventsWorkspaceLeavingOtherWorkspaceUntouched_AC_015_8_AC_015_1_AC_015_3_AC_020_3()
            throws Exception {
        UUID runId = UUID.randomUUID();

        listener.onJiraSyncFinished(new JiraSyncFinished(ACME, runId));

        assertThat(tenantContext.currentWorkspaceId()).isEmpty();

        // Workspace A (ACME): active Project updated, removed Project untouched.
        ProjectSettingsRow acmeActive = tenantContext
                .runIn(ACME, () -> settingsRepository.findByProjectId(activeProjectId))
                .orElseThrow();
        assertThat(acmeActive.departmentId()).isEqualTo(deptA);
        assertThat(acmeActive.defaultResolverId()).isNull();

        ProjectSettingsRow acmeRemoved = tenantContext
                .runIn(ACME, () -> settingsRepository.findByProjectId(removedProjectId))
                .orElseThrow();
        assertThat(acmeRemoved.departmentId()).isNull();
        assertThat(acmeRemoved.defaultResolverId()).isEqualTo(formerResolverId);

        List<Map<String, Object>> acmeAudits = auditEntriesForProject(tenantA, activeProjectId);
        assertThat(acmeAudits).hasSize(2).allSatisfy(entry -> assertThat(entry)
                .containsEntry("actor_id", null)
                .containsEntry("actor_email", "Jira sync")
                .containsEntry("action", "TRACKER_CONFIGURATION_CHANGE")
                .containsEntry("target_type", "WORKSPACE")
                .containsEntry("target_id", ACME));
        List<JsonNode> details = new ArrayList<>();
        for (Map<String, Object> audit : acmeAudits) {
            details.add(objectMapper.readTree((String) audit.get("details")));
        }
        assertThat(details).anySatisfy(detail -> {
            assertThat(detail.get("operation").asText()).isEqualTo("DEPARTMENT");
            assertThat(detail.get("projectId").asText()).isEqualTo(activeProjectId.toString());
            assertThat(detail.get("before").isNull()).isTrue();
            assertThat(detail.get("after").asText()).isEqualTo(deptA.toString());
        });
        assertThat(details).anySatisfy(detail -> {
            assertThat(detail.get("operation").asText()).isEqualTo("DEFAULT_RESOLVER_CLEARED");
            assertThat(detail.get("projectId").asText()).isEqualTo(activeProjectId.toString());
            assertThat(detail.get("before").asText()).isEqualTo(formerResolverId.toString());
        });
        assertThat(auditEntriesForProject(tenantA, removedProjectId)).isEmpty();

        assertThat(notificationService.calls)
                .filteredOn(call -> call.target().targetId().equals(activeProjectId.toString()))
                .singleElement()
                .satisfies(call -> {
                    assertThat(call.workspaceId()).isEqualTo(ACME);
                    assertThat(call.recipients()).containsExactly(pmId);
                    assertThat(call.type()).isEqualTo(NotificationType.DEFAULT_RESOLVER_CLEARED);
                    assertThat(call.target())
                            .isEqualTo(new NotificationTarget(
                                    NotificationTargetType.PROJECT,
                                    activeProjectId.toString(),
                                    activeKey,
                                    null,
                                    null,
                                    null));
                    assertThat(call.text()).isEqualTo(ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT);
                    assertThat(call.eventKey()).isEqualTo(runId + ":" + activeProjectId);
                });

        // Workspace B (BETA): identical rows and audit log completely untouched (AC-015.8).
        ProjectSettingsRow betaActive = tenantContext
                .runIn(BETA, () -> settingsRepository.findByProjectId(activeProjectId))
                .orElseThrow();
        assertThat(betaActive.departmentId()).isNull();
        assertThat(betaActive.defaultResolverId()).isEqualTo(formerResolverId);

        ProjectSettingsRow betaRemoved = tenantContext
                .runIn(BETA, () -> settingsRepository.findByProjectId(removedProjectId))
                .orElseThrow();
        assertThat(betaRemoved.departmentId()).isNull();
        assertThat(betaRemoved.defaultResolverId()).isEqualTo(formerResolverId);

        assertThat(auditEntriesForProject(tenantB, activeProjectId)).isEmpty();
        assertThat(auditEntriesForProject(tenantB, removedProjectId)).isEmpty();
    }

    @Test
    void exercisesRepositoryQueriesAndConditionalUpdatesOnTenantAWithoutTouchingTenantB_AC_015_8() {
        tenantContext.runIn(ACME, () -> {
            List<ProjectDetailRow> active = settingsRepository.findActive();
            assertThat(active)
                    .extracting(row -> row.settings().projectId())
                    .contains(activeProjectId)
                    .doesNotContain(removedProjectId);
            assertThat(active).extracting(ProjectDetailRow::jiraProjectKey).contains(activeKey);

            assertThat(settingsRepository.findJiraProjectKey(activeProjectId)).contains(activeKey);

            assertThat(settingsRepository.updateDepartment(activeProjectId, deptA, deptB))
                    .isZero();
            assertThat(settingsRepository.updateDepartment(activeProjectId, null, deptB))
                    .isEqualTo(1);
            assertThat(settingsRepository.findByProjectId(activeProjectId))
                    .map(ProjectSettingsRow::departmentId)
                    .contains(deptB);

            assertThat(settingsRepository.updateDepartment(activeProjectId, deptB, UUID.randomUUID()))
                    .isZero();
            assertThat(settingsRepository.findByProjectId(activeProjectId))
                    .map(ProjectSettingsRow::departmentId)
                    .contains(deptB);

            assertThat(settingsRepository.updateDepartment(activeProjectId, null, null))
                    .isZero();
            assertThat(settingsRepository.updateDepartment(activeProjectId, deptB, null))
                    .isEqualTo(1);
            assertThat(settingsRepository
                            .findByProjectId(activeProjectId)
                            .orElseThrow()
                            .departmentId())
                    .isNull();

            assertThat(settingsRepository.clearDefaultResolver(activeProjectId, UUID.randomUUID()))
                    .isZero();
            assertThat(settingsRepository
                            .findByProjectId(activeProjectId)
                            .orElseThrow()
                            .defaultResolverId())
                    .isEqualTo(formerResolverId);

            assertThat(settingsRepository.clearDefaultResolver(activeProjectId, formerResolverId))
                    .isEqualTo(1);
            assertThat(settingsRepository
                            .findByProjectId(activeProjectId)
                            .orElseThrow()
                            .defaultResolverId())
                    .isNull();
            assertThat(settingsRepository.clearDefaultResolver(activeProjectId, formerResolverId))
                    .isZero();
        });

        ProjectSettingsRow betaActive = tenantContext
                .runIn(BETA, () -> settingsRepository.findByProjectId(activeProjectId))
                .orElseThrow();
        assertThat(betaActive.departmentId()).isNull();
        assertThat(betaActive.defaultResolverId()).isEqualTo(formerResolverId);
    }

    @Test
    void rollsBackDepartmentWritesAndRecordsNoAuditWhenSecondUpdateThrows_AC_015_3() {
        UUID secondProjectId = UUID.randomUUID();
        String secondKey = "PSL" + suffix + "B";
        tenantA.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, status)"
                        + " VALUES (?, NULL, ?, 'ACTIVE')",
                secondProjectId,
                secondKey);
        tenantA.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project)"
                        + " VALUES (?, ?, 'PROJECT_MANAGER')",
                pmId,
                secondProjectId);
        try {
            ProjectSettingsRepository failingOnSecond = new ProjectSettingsRepository(routedNamedJdbc) {
                private int calls;

                @Override
                public int updateDepartment(UUID projectId, UUID expectedBefore, UUID after) {
                    calls++;
                    if (calls == 2) {
                        throw new IllegalStateException("simulated write failure");
                    }
                    return super.updateDepartment(projectId, expectedBefore, after);
                }
            };
            ProjectSyncListener failingListener = new ProjectSyncListener(
                    tenantContext,
                    tracker,
                    failingOnSecond,
                    decider,
                    people,
                    auditLog,
                    notificationService,
                    transactionManager,
                    new ProjectSyncOutcomeRepository(routedNamedJdbc),
                    Clock.systemUTC());

            JiraSyncFinished event = new JiraSyncFinished(ACME, UUID.randomUUID());
            assertThatThrownBy(() -> failingListener.onJiraSyncFinished(event))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(tenantContext
                            .runIn(ACME, () -> settingsRepository.findByProjectId(activeProjectId))
                            .orElseThrow()
                            .departmentId())
                    .isNull();
            assertThat(tenantContext
                            .runIn(ACME, () -> settingsRepository.findByProjectId(secondProjectId))
                            .orElseThrow()
                            .departmentId())
                    .isNull();
            assertThat(auditEntriesForProject(tenantA, activeProjectId)).isEmpty();
            assertThat(auditEntriesForProject(tenantA, secondProjectId)).isEmpty();
        } finally {
            tenantA.update("DELETE FROM project_membership WHERE project_id = ?", secondProjectId);
            tenantA.update("DELETE FROM project WHERE public_id = ?", secondProjectId);
        }
    }

    private void seedTenant(JdbcTemplate db) {
        db.update(
                "INSERT INTO department(public_id, name, status) VALUES (?, ?, 'ACTIVE'), (?, ?, 'ACTIVE')",
                deptA,
                "PSL Ops " + suffix,
                deptB,
                "PSL Sup " + suffix);
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at)"
                        + " VALUES (?, ?, 'PSL Manager', 'ACTIVE', now())",
                pmId,
                pmId + "@psl-fixture.test");
        UserDepartmentFixtures.set(db, pmId, deptA);
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at)"
                        + " VALUES (?, ?, 'PSL Former Resolver', 'ACTIVE', now())",
                formerResolverId,
                formerResolverId + "@psl-fixture.test");
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, status, default_resolver_id)"
                        + " VALUES (?, NULL, ?, 'ACTIVE', ?)",
                activeProjectId,
                activeKey,
                formerResolverId);
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, status, default_resolver_id)"
                        + " VALUES (?, NULL, ?, 'REMOVED', ?)",
                removedProjectId,
                removedKey,
                formerResolverId);
        db.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project)"
                        + " VALUES (?, ?, 'PROJECT_MANAGER')",
                pmId,
                activeProjectId);
    }

    private void cleanTenant(JdbcTemplate db) {
        db.update("DELETE FROM project_membership WHERE project_id IN (?, ?)", activeProjectId, removedProjectId);
        db.update("DELETE FROM project WHERE public_id IN (?, ?)", activeProjectId, removedProjectId);
        db.update("DELETE FROM app_user WHERE id IN (?, ?)", pmId, formerResolverId);
        db.update("DELETE FROM department WHERE public_id IN (?, ?)", deptA, deptB);
    }

    private static List<Map<String, Object>> auditEntriesForProject(JdbcTemplate db, UUID projectId) {
        return db.queryForList(
                "SELECT actor_id, actor_email, action, target_type, target_id, details::text AS details"
                        + " FROM audit_log_entry"
                        + " WHERE details ->> 'projectId' = ?"
                        + " ORDER BY created_at, audit_log_entry_id",
                projectId.toString());
    }

    private static final class RoutingTestTenantContext implements TenantContext {
        private final ThreadLocal<UUID> bound = new ThreadLocal<>();

        @Override
        public Optional<UUID> currentWorkspaceId() {
            return Optional.ofNullable(bound.get());
        }

        @Override
        public UUID requireWorkspaceId() {
            UUID id = bound.get();
            if (id == null) {
                throw new IllegalStateException("no Workspace is bound");
            }
            return id;
        }

        @Override
        public <T> T runIn(UUID workspaceId, Supplier<T> action) {
            UUID previous = bound.get();
            bound.set(workspaceId);
            try {
                return action.get();
            } finally {
                if (previous == null) {
                    bound.remove();
                } else {
                    bound.set(previous);
                }
            }
        }

        @Override
        public void runIn(UUID workspaceId, Runnable action) {
            runIn(workspaceId, () -> {
                action.run();
                return null;
            });
        }
    }

    private static final class JdbcProjectRoles implements ProjectRoles {
        private final NamedParameterJdbcTemplate jdbc;

        private JdbcProjectRoles(NamedParameterJdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Override
        public Set<UUID> projectManagers(UUID projectId) {
            return accounts(projectId, "PROJECT_MANAGER");
        }

        @Override
        public Set<UUID> resolvers(UUID projectId) {
            return accounts(projectId, "MEMBER");
        }

        @Override
        public boolean isProjectManager(UUID accountId, UUID projectId) {
            return projectManagers(projectId).contains(accountId);
        }

        @Override
        public boolean isResolver(UUID accountId, UUID projectId) {
            return resolvers(projectId).contains(accountId);
        }

        private Set<UUID> accounts(UUID projectId, String role) {
            return new LinkedHashSet<>(jdbc.query(
                    """
                    SELECT m.user_id
                    FROM project_membership m
                    JOIN app_user u ON u.id = m.user_id AND u.status = 'ACTIVE'
                    WHERE m.project_id = :projectId AND m.role_in_project = :role
                    """,
                    Map.of("projectId", projectId, "role", role),
                    (rs, rowNum) -> rs.getObject("user_id", UUID.class)));
        }
    }

    private record NotificationCall(
            UUID workspaceId,
            Set<UUID> recipients,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey) {}

    private static final class RecordingNotificationService implements NotificationService {
        private final TenantContext tenantContext;
        private final List<NotificationCall> calls = new ArrayList<>();

        private RecordingNotificationService(TenantContext tenantContext) {
            this.tenantContext = tenantContext;
        }

        @Override
        public void notify(
                Set<UUID> recipientAccountIds,
                NotificationType type,
                NotificationTarget target,
                String text,
                String eventKey) {
            calls.add(new NotificationCall(
                    tenantContext.requireWorkspaceId(), Set.copyOf(recipientAccountIds), type, target, text, eventKey));
        }
    }

    private static final class StubTrackerProjectService implements TrackerProjectService {
        private final String projectKey;

        private StubTrackerProjectService(String projectKey) {
            this.projectKey = projectKey;
        }

        @Override
        public TrackerProjectList listProjects() {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("listProjects must run outside any database transaction");
            }
            return TrackerProjectList.found(List.of(new TrackerProjectRef(projectKey, "PSL Active", null, null)));
        }

        @Override
        public TrackerProjectLookup findProject(String key) {
            throw new AssertionError("unexpected findProject");
        }

        @Override
        public TrackerIssueTypes issueTypes(String key) {
            throw new AssertionError("unexpected issueTypes");
        }

        @Override
        public ChatbotProjectCheck checkChatbotProject(String key) {
            throw new AssertionError("unexpected checkChatbotProject");
        }

        @Override
        public Optional<List<TrackerRole>> projectRoles(String key) {
            throw new AssertionError("unexpected projectRoles");
        }

        @Override
        public Optional<TrackerRoleActors> roleActors(String key, long roleId) {
            throw new AssertionError("unexpected roleActors");
        }
    }
}
