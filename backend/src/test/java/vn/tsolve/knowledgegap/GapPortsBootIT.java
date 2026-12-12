package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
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
import vn.tsolve.integration.KnowledgeGapSolutionLinksAdapter;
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
        private static final UUID INACTIVE_DEPARTMENT = new UUID(552, 2);

        @Autowired
        private ApplicationContext context;

        @Autowired
        private GapPorts ports;

        @Autowired
        private TenantScope scope;

        @BeforeEach
        void seedDepartments() {
            cleanDepartments();
            JdbcTemplate db = TwoTenantDatabases.tenantA();
            db.update(
                    "INSERT INTO department(public_id, name, status) VALUES (?, 'Gap ports active', 'ACTIVE'), (?, 'Gap ports inactive', 'DEACTIVATED')",
                    ACTIVE_DEPARTMENT,
                    INACTIVE_DEPARTMENT);
        }

        @AfterEach
        void cleanDepartments() {
            JdbcTemplate db = TwoTenantDatabases.tenantA();
            db.update("DELETE FROM department WHERE public_id IN (?, ?)", ACTIVE_DEPARTMENT, INACTIVE_DEPARTMENT);
        }

        @Test
        void startsWithoutPortBeansAndUsesFailClosedDefaults_AC_005_3() {
            assertThat(context.getBeansOfType(KnowledgeGapAssignees.class)).isEmpty();
            // KnowledgeGapSolutionLinksAdapter bridges GapSolutionLinks to ticket-repository (Task 23, BUG-444).
            assertThat(context.getBeansOfType(GapSolutionLinks.class).values())
                    .singleElement()
                    .isInstanceOf(KnowledgeGapSolutionLinksAdapter.class);
            assertThat(context.getBeansOfType(GapWikiLinks.class)).isEmpty();
            assertThat(context.getBeansOfType(GapWorkspaceZone.class)).isEmpty();
            assertThat(context.getBeansOfType(GapDepartmentNames.class)).isEmpty();

            assertThat(ports.searchAssignees("a", 20)).isEmpty();
            assertThat(ports.isEligibleAssignee(UUID.randomUUID())).isFalse();
            assertThat(ports.wikiPage(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
            assertThat(ports.workspaceZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
        }

        @Test
        void fallsBackToActiveIdentityDepartmentsWithoutPortBean_AC_003_1() {
            Map<UUID, String> names = scope.runIn(
                    TwoTenantDatabases.ACME,
                    () -> ports.departmentNames(Set.of(ACTIVE_DEPARTMENT, INACTIVE_DEPARTMENT)));

            assertThat(names).containsExactlyEntriesOf(Map.of(ACTIVE_DEPARTMENT, "Gap ports active"));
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

        @Test
        void usesComponentScannedPortImplementationWhenPresent_AC_005_1() {
            assertThat(context.getBean(GapSolutionLinks.class)).isInstanceOf(ComponentScannedGapSolutionLinks.class);

            assertThat(ports.solution(UUID.randomUUID(), UUID.randomUUID()))
                    .contains(ComponentScannedGapSolutionLinks.STUB_TITLE);
            assertThat(ports.wikiPage(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
            assertThat(ports.isEligibleAssignee(UUID.randomUUID())).isFalse();
            assertThat(ports.workspaceZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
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
