package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.testSecurityContext;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.console.config.ConsoleCatalogConfig;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.ConsoleRestClients;
import vn.tsolve.console.controller.ConsoleWorkspaceController;
import vn.tsolve.console.dto.AuditEntryResponse;
import vn.tsolve.console.mapper.OperatorAuditMapperImpl;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.console.service.impl.WorkspaceLoadServiceImpl;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.identity.service.impl.WorkspaceAccountReaderImpl;
import vn.tsolve.identity.session.OperatorPrincipal;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.service.EmailOutboxService;

// Same slice as WorkspaceActionIT so the Spring context is shared.
@WebMvcTest(controllers = ConsoleWorkspaceController.class)
@Import({
    SecurityConfig.class,
    GlobalExceptionHandler.class,
    RegistryDataSourceConfig.class,
    ConsoleConfig.class,
    ConsoleCatalogConfig.class,
    ConsoleRestClients.class,
    OperatorAuditMapperImpl.class,
    WorkspaceLoadServiceImpl.class,
    TwoTenantDatabases.class,
    WorkspaceAccountReaderImpl.class,
    InvitationResendIT.Fixture.class
})
class InvitationResendIT {
    private static final String PATH = "/api/v1/console/workspaces";
    private static final String OPERATOR = "first@tsolve.io.vn";
    private static final String ADMIN = "first-admin@resend.test";
    private static final String URL = PostgresTestBase.emptyDatabase("console_resend");

    @TestConfiguration
    @ImportAutoConfiguration(HibernateJpaAutoConfiguration.class)
    @EntityScan(basePackageClasses = AccountRepository.class)
    @EnableJpaRepositories(basePackageClasses = AccountRepository.class)
    @ComponentScan(
            basePackages = "vn.tsolve.console.service.impl",
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*WorkspaceActionServiceImpl"))
    static class Fixture {
        @Bean
        JpaTransactionManager transactionManager(jakarta.persistence.EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        registry.add("REGISTRY_DB_URL", () -> URL);
        registry.add("REGISTRY_DB_USER", () -> PostgresTestBase.REGISTRY_USER);
        registry.add("REGISTRY_DB_PASSWORD", () -> PostgresTestBase.REGISTRY_PASSWORD);
        registry.add("CATALOG_SECRET_KEY", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        registry.add("CONSOLE_PROMETHEUS_URL", () -> "http://127.0.0.1:1");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    OperatorAuditService audit;

    @MockBean
    TenantContext tenants;

    @SpyBean
    WorkspaceAccountReader accounts;

    @MockBean
    WorkspaceProvisioning provisioning;

    @MockBean
    EmailOutboxService email;

    private final ThreadLocalTenantContext tenantBinding = new ThreadLocalTenantContext(workspaceId -> true);
    private JdbcTemplate jdbc;
    private UUID id;
    private String site;

    @BeforeEach
    void setup(@Autowired BeanFactory factory) {
        jdbc = new JdbcTemplate(factory.getBean("registryDataSource", DataSource.class));
        doReturn(0L).when(accounts).countActiveAccounts(any());
        doAnswer(call -> tenantBinding.runIn(call.getArgument(0), call.getArgument(1, Supplier.class)))
                .when(tenants)
                .runIn(any(), any(Supplier.class));
        doAnswer(call -> {
                    tenantBinding.runIn(call.getArgument(0), call.getArgument(1, Runnable.class));
                    return null;
                })
                .when(tenants)
                .runIn(any(), any(Runnable.class));
    }

    @AfterEach
    void clean() {
        // operator_audit_entry is append-only; history() isolates by this test's site name instead.
        if (id != null) jdbc.update("DELETE FROM tenant_workspace WHERE workspace_id=?", id);
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update(
                    "DELETE FROM user_role WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@resend.test')");
            db.update("DELETE FROM app_user WHERE email LIKE '%@resend.test'");
        }
    }

    /** A Workspace row on the ACME tenant database; the first Admin is recorded and has not signed in. */
    private void seedAcme(String state, boolean firstAdmin) {
        site = "res" + UUID.randomUUID().toString().substring(0, 10).replace("-", "");
        jdbc.update("DELETE FROM tenant_workspace WHERE workspace_id=?", TwoTenantDatabases.ACME);
        jdbc.update(
                "INSERT INTO tenant_workspace (workspace_id, site_name, company_name, status, db_name, db_user, "
                        + "db_password, schema_version, google_domain) VALUES (?, ?, ?, ?, ?, 'u', 'p', 'v', ?)",
                TwoTenantDatabases.ACME,
                site,
                site + " Ltd",
                state,
                "db_" + site,
                site + ".example");
        id = TwoTenantDatabases.ACME;
        UUID admin = account(ADMIN, true, false);
        if (firstAdmin)
            jdbc.update("UPDATE tenant_workspace SET first_admin_account_id=? WHERE workspace_id=?", admin, id);
    }

    private static UUID account(String address, boolean admin, boolean signedIn) {
        var db = TwoTenantDatabases.tenantA();
        UUID user = UUID.randomUUID();
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at,first_sign_in_at) "
                        + "VALUES (?,?,'Test','ACTIVE',now(),"
                        + (signedIn ? "now()" : "NULL") + ")",
                user,
                address);
        if (admin) db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now())", user);
        return user;
    }

    private static RequestPostProcessor operator() {
        return authentication(
                UsernamePasswordAuthenticationToken.authenticated(new OperatorPrincipal(OPERATOR), null, List.of()));
    }

    private ResultActions resend(UUID workspace, RequestPostProcessor who) throws Exception {
        return mvc.perform(
                post(PATH + "/" + workspace + "/invitation").with(csrf()).with(who));
    }

    private List<AuditEntryResponse> history() {
        return audit.list(null, null, id, null, null, null, 0, 50).getContent().stream()
                .filter(entry -> entry.siteName() != null && entry.siteName().equals(site))
                .toList();
    }

    @Test
    @DisplayName("AC-009.2 resend while no admin signed in")
    void resendWhileNoAdminSignedIn() throws Exception {
        seedAcme("ACTIVE", true);
        resend(id, operator())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ADMIN));
        verify(provisioning, times(1)).resendFirstAdminInvitation(site);
        var entries = history();
        assertThat(entries).hasSize(1);
        var entry = entries.get(0);
        assertThat(entry.action()).isEqualTo("INVITATION_RESENT");
        assertThat(entry.actor()).isEqualTo(OPERATOR);
        assertThat(entry.targetType()).isEqualTo("WORKSPACE");
        assertThat(entry.targetId()).isEqualTo(id);
        assertThat(entry.siteName()).isEqualTo(site);
        assertThat(entry.companyName()).isEqualTo(site + " Ltd");
        assertThat(entry.result()).isEqualTo("DONE");
        assertThat(entry.reasonCode()).isNull();
        assertThat(entry.note()).isNull();
        assertThat(entry.shareReason()).isFalse();
        assertThat(jdbc.queryForObject("SELECT status FROM tenant_workspace WHERE workspace_id=?", String.class, id))
                .isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("AC-010.1 audit write fails, nothing sent")
    void auditFailure() throws Exception {
        seedAcme("ACTIVE", true);
        jdbc.execute("ALTER TABLE operator_audit_entry ADD CONSTRAINT fail_resend CHECK (false) NOT VALID");
        try {
            try {
                resend(id, operator()).andExpect(status().is5xxServerError());
            } catch (jakarta.servlet.ServletException failure) {
                assertThat(failure).hasStackTraceContaining("fail_resend");
            }
            verify(provisioning, never()).resendFirstAdminInvitation(any());
        } finally {
            jdbc.execute("ALTER TABLE operator_audit_entry DROP CONSTRAINT fail_resend");
        }
        assertThat(history()).isEmpty();
    }

    @Test
    @DisplayName("AC-009.3 refuse once an admin signed in")
    void refuseOnceSignedIn() throws Exception {
        seedAcme("ACTIVE", true);
        account("second-admin@resend.test", true, true);
        resend(id, operator())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG140"));
        verify(provisioning, never()).resendFirstAdminInvitation(any());
        assertThat(history()).isEmpty();

        // Backstop: the platform refuses although no Admin is marked in this Workspace.
        TwoTenantDatabases.tenantA()
                .update("UPDATE app_user SET first_sign_in_at=NULL WHERE email LIKE '%@resend.test'");
        doThrow(new WorkspaceRuleException("MSG140", "siteName", "signed in"))
                .when(provisioning)
                .resendFirstAdminInvitation(site);
        resend(id, operator())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG140"));
        assertThat(history()).isEmpty();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("edge 1 send failure")
    void sendFailure(CapturedOutput output) throws Exception {
        seedAcme("ACTIVE", true);
        doThrow(new IllegalStateException("queue " + ADMIN)).when(provisioning).resendFirstAdminInvitation(site);
        int offset = output.getAll().length();
        resend(id, operator())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(history()).isEmpty();
        assertThat(output.getAll().substring(offset)).doesNotContain("@resend.test");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("edge 5 identity read fails, 502 MSG06, nothing sent")
    void identityReadFails(CapturedOutput output) throws Exception {
        seedAcme("ACTIVE", true);
        doThrow(new IllegalStateException("db " + ADMIN)).when(accounts).hasAdminSignedIn(id);
        int offset = output.getAll().length();
        resend(id, operator())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(content().string(not(containsString("@resend.test"))));
        verify(provisioning, never()).resendFirstAdminInvitation(any());
        assertThat(history()).isEmpty();
        assertThat(output.getAll().substring(offset)).doesNotContain("@resend.test");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("edge 6 first Admin's Account missing, 502 MSG06, nothing sent")
    void firstAdminAccountMissing(CapturedOutput output) throws Exception {
        seedAcme("ACTIVE", true);
        jdbc.update("UPDATE tenant_workspace SET first_admin_account_id=? WHERE workspace_id=?", UUID.randomUUID(), id);
        int offset = output.getAll().length();
        resend(id, operator())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verify(provisioning, never()).resendFirstAdminInvitation(any());
        assertThat(history()).isEmpty();
        assertThat(output.getAll().substring(offset)).doesNotContain("@resend.test");
    }

    @Test
    @DisplayName("edge 2 unknown workspace id")
    void unknownWorkspace() throws Exception {
        resend(UUID.randomUUID(), operator()).andExpect(status().isNotFound());
        verifyNoInteractions(provisioning);

        // A Workspace with no first Admin recorded: 409 MSG06, never sent.
        seedAcme("ACTIVE", false);
        resend(id, operator())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        verifyNoInteractions(provisioning);
        assertThat(history()).isEmpty();
    }

    @Test
    @DisplayName("edge 3 suspended workspace")
    void suspendedWorkspace() throws Exception {
        seedAcme("SUSPENDED", true);
        resend(id, operator())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ADMIN));
        verify(provisioning, times(1)).resendFirstAdminInvitation(site);
        assertThat(history()).extracting(AuditEntryResponse::action).containsExactly("INVITATION_RESENT");
    }

    @Test
    @WithTSolveUser
    @DisplayName("edge 4 caller not an operator")
    void notAnOperator() throws Exception {
        seedAcme("ACTIVE", true);
        resend(id, anonymous()).andExpect(status().isUnauthorized());
        resend(id, testSecurityContext()).andExpect(status().isForbidden());
        mvc.perform(post(PATH + "/" + id + "/invitation").with(operator())).andExpect(status().isForbidden());
        verifyNoInteractions(provisioning);
        assertThat(history()).isEmpty();
    }
}
