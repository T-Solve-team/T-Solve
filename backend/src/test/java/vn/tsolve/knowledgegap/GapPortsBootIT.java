package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.integration.KnowledgeGapAssigneesAdapter;
import vn.tsolve.integration.KnowledgeGapDepartmentNamesAdapter;
import vn.tsolve.integration.KnowledgeGapSolutionLinksAdapter;
import vn.tsolve.integration.KnowledgeGapWikiLinksAdapter;
import vn.tsolve.integration.KnowledgeGapWorkspaceZoneAdapter;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
import vn.tsolve.knowledgegap.service.impl.GapPorts;

class GapPortsBootIT {

    @Nested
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
    @Import(TwoTenantDatabases.class)
    class WithoutPortBeans {
        private static final UUID ACTIVE_DEPARTMENT = new UUID(552, 1);
        private static final UUID DELETED_DEPARTMENT = new UUID(552, 2);
        private static final UUID ELIGIBLE_ASSIGNEE = new UUID(552, 3);
        private static final UUID EMPLOYEE_ONLY = new UUID(552, 4);

        @Autowired
        private ApplicationContext context;

        @Autowired
        private GapPorts ports;

        @Autowired
        private TenantScope scope;

        @BeforeEach
        void seedFixtures() {
            cleanFixtures();
            JdbcTemplate db = TwoTenantDatabases.tenantA();
            db.update(
                    "INSERT INTO department(public_id, name, status) VALUES (?, 'Gap ports active', 'ACTIVE'), (?, 'Gap ports deleted', 'DELETED')",
                    ACTIVE_DEPARTMENT,
                    DELETED_DEPARTMENT);
            db.update("""
                    INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                        (?, 'eligible@kg-ports-boot-it.test', 'Gap Ports Resolver', 'ACTIVE', now()),
                        (?, 'employee@kg-ports-boot-it.test', 'Gap Ports Employee', 'ACTIVE', now())
                    """, ELIGIBLE_ASSIGNEE, EMPLOYEE_ONLY);
            db.update(
                    "INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'TICKET_RESOLVER', now())",
                    ELIGIBLE_ASSIGNEE);
        }

        @AfterEach
        void cleanFixtures() {
            JdbcTemplate db = TwoTenantDatabases.tenantA();
            db.update("DELETE FROM user_role WHERE user_id IN (?, ?)", ELIGIBLE_ASSIGNEE, EMPLOYEE_ONLY);
            db.update("DELETE FROM app_user WHERE id IN (?, ?)", ELIGIBLE_ASSIGNEE, EMPLOYEE_ONLY);
            db.update("DELETE FROM department WHERE public_id IN (?, ?)", ACTIVE_DEPARTMENT, DELETED_DEPARTMENT);
        }

        @Test
        void startsWithoutPortBeansAndUsesFailClosedDefaults_AC_005_3() {
            // KnowledgeGapAssigneesAdapter bridges KnowledgeGapAssignees to identity (Task 22, OD8-A).
            assertThat(context.getBeansOfType(KnowledgeGapAssignees.class).values())
                    .singleElement()
                    .isInstanceOf(KnowledgeGapAssigneesAdapter.class);
            // KnowledgeGapDepartmentNamesAdapter bridges GapDepartmentNames to identity (Task 22, OD5-A, OD8-A).
            assertThat(context.getBeansOfType(GapDepartmentNames.class).values())
                    .singleElement()
                    .isInstanceOf(KnowledgeGapDepartmentNamesAdapter.class);
            // KnowledgeGapSolutionLinksAdapter bridges GapSolutionLinks to ticket-repository (Task 23, BUG-444).
            assertThat(context.getBeansOfType(GapSolutionLinks.class).values())
                    .singleElement()
                    .isInstanceOf(KnowledgeGapSolutionLinksAdapter.class);
            // KnowledgeGapWikiLinksAdapter bridges GapWikiLinks to wiki (Task 24, OD8-A).
            assertThat(context.getBeansOfType(GapWikiLinks.class).values())
                    .singleElement()
                    .isInstanceOf(KnowledgeGapWikiLinksAdapter.class);
            assertThat(context.getBeansOfType(GapWorkspaceZone.class).values())
                    .singleElement()
                    .isInstanceOf(KnowledgeGapWorkspaceZoneAdapter.class);

            Optional<String> unknownWikiPage =
                    scope.runIn(TwoTenantDatabases.ACME, () -> ports.wikiPage(UUID.randomUUID(), UUID.randomUUID()));
            assertThat(unknownWikiPage).isEmpty();
            assertThat(scope.runIn(TwoTenantDatabases.ACME, ports::workspaceZone))
                    .isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
        }

        @Test
        void findsActiveRoleHoldersAndChecksEligibilityThroughIdentityAdapter_AC_004_4_AC_004_6() {
            AssigneeOption expected =
                    new AssigneeOption(ELIGIBLE_ASSIGNEE, "Gap Ports Resolver", "eligible@kg-ports-boot-it.test");
            List<AssigneeOption> found =
                    scope.runIn(TwoTenantDatabases.ACME, () -> ports.searchAssignees("kg-ports-boot-it", 20));
            boolean eligible = scope.runIn(TwoTenantDatabases.ACME, () -> ports.isEligibleAssignee(ELIGIBLE_ASSIGNEE));
            boolean employee = scope.runIn(TwoTenantDatabases.ACME, () -> ports.isEligibleAssignee(EMPLOYEE_ONLY));
            boolean unknown = scope.runIn(TwoTenantDatabases.ACME, () -> ports.isEligibleAssignee(UUID.randomUUID()));

            assertThat(found).containsExactly(expected);
            assertThat(eligible).isTrue();
            assertThat(employee).isFalse();
            assertThat(unknown).isFalse();
        }

        @Test
        void returnsActiveAndDeletedDepartmentNamesThroughIdentityAdapter_AC_003_1() {
            Set<UUID> requested = Set.of(ACTIVE_DEPARTMENT, DELETED_DEPARTMENT, UUID.randomUUID());
            Map<UUID, String> names = scope.runIn(TwoTenantDatabases.ACME, () -> ports.departmentNames(requested));
            Map<UUID, String> expected =
                    Map.of(ACTIVE_DEPARTMENT, "Gap ports active", DELETED_DEPARTMENT, "Gap ports deleted");

            assertThat(names).containsExactlyInAnyOrderEntriesOf(expected);
        }
    }

    @Nested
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
                "DB_PASSWORD=unused",
                "tsolve.test.knowledge-gap.stub-solution-links=true"
            })
    @AutoConfigureMockMvc
    @Import(TwoTenantDatabases.class)
    class WithComponentScannedSolutionLinks {

        @Autowired
        private ApplicationContext context;

        @Autowired
        private GapPorts ports;

        @Autowired
        private TenantScope scope;

        @Test
        void usesComponentScannedPortImplementationWhenPresent_AC_005_1() {
            assertThat(context.getBean(GapSolutionLinks.class)).isInstanceOf(ComponentScannedGapSolutionLinks.class);

            assertThat(ports.solution(UUID.randomUUID(), UUID.randomUUID()))
                    .contains(ComponentScannedGapSolutionLinks.STUB_TITLE);
            Optional<String> unknownWikiPage =
                    scope.runIn(TwoTenantDatabases.ACME, () -> ports.wikiPage(UUID.randomUUID(), UUID.randomUUID()));
            assertThat(unknownWikiPage).isEmpty();
            assertThat(scope.runIn(TwoTenantDatabases.ACME, ports::workspaceZone))
                    .isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }
}

/** Primary over the production adapter, so GapPorts picks this one. */
@Component
@Primary
@ConditionalOnProperty(name = "tsolve.test.knowledge-gap.stub-solution-links", havingValue = "true")
class ComponentScannedGapSolutionLinks implements GapSolutionLinks {
    static final String STUB_TITLE = "Published Solution from component scan";

    @Override
    public Optional<String> solution(UUID accountId, UUID solutionId) {
        return Optional.of(STUB_TITLE);
    }
}
