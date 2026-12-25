package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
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
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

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
    WorkspaceActionIT.Fixture.class
})
class WorkspaceActionIT {
    private static final String PATH = "/api/v1/console/workspaces";
    private static final String FIRST = "first@tsolve.io.vn";
    private static final String SECOND = "second@tsolve.io.vn";
    private static final String URL = PostgresTestBase.emptyDatabase("console_actions");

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
        // Only the routed tenant databases carry the account schema in this MVC slice.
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
    ObjectMapper mapper;

    @Autowired
    OperatorAuditService audit;

    @MockBean
    TenantContext tenants;

    @SpyBean
    WorkspaceAccountReader accounts;

    @Autowired
    TwoTenantDatabases.RoutingTenantScope routingScope;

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
        // The provisioning port performs a real catalog write on the caller's connection.
        doAnswer(call -> change(call.getArgument(0), "SUSPENDED"))
                .when(provisioning)
                .suspend(anyString());
        doAnswer(call -> change(call.getArgument(0), "ACTIVE"))
                .when(provisioning)
                .reactivate(anyString());
    }

    private Object change(String name, String target) {
        assertThat(jdbc.update("UPDATE tenant_workspace SET status=? WHERE site_name=?", target, name))
                .isOne();
        return null;
    }

    private int seed(String state) throws Exception {
        site = "act" + UUID.randomUUID().toString().substring(0, 10).replace("-", "");
        id = jdbc.queryForObject(
                "INSERT INTO tenant_workspace (site_name, company_name, status, db_name, db_user, db_password, "
                        + "schema_version, google_domain) VALUES (?, ?, ?, ?, 'u', 'p', 'v', ?) RETURNING workspace_id",
                UUID.class,
                site,
                site + " Ltd",
                state,
                "db_" + site,
                site + ".example");
        return version(state);
    }

    private int version(String state) throws Exception {
        assertThat(jdbc.queryForObject("SELECT status FROM tenant_workspace WHERE workspace_id=?", String.class, id))
                .isEqualTo(state);
        var response = mvc.perform(get(PATH).param("q", site).with(operator(FIRST)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loadAvailable").value(false))
                .andExpect(jsonPath("$.rows[0].workspaceId").value(id.toString()))
                .andExpect(jsonPath("$.rows[0].status").value(state))
                .andReturn();
        JsonNode value =
                mapper.readTree(response.getResponse().getContentAsString()).at("/rows/0/version");
        assertThat(value.isIntegralNumber()).isTrue();
        return value.intValue();
    }

    private static RequestPostProcessor operator(String actor) {
        return authentication(
                UsernamePasswordAuthenticationToken.authenticated(new OperatorPrincipal(actor), null, List.of()));
    }

    private ResultActions request(
            String action, int version, String reason, String note, boolean share, RequestPostProcessor who)
            throws Exception {
        var body = mapper.createObjectNode().put("version", version).put("shareReason", share);
        if (reason != null) body.put("reasonCode", reason);
        if (note != null) body.put("note", note);
        return mvc.perform(post(PATH + "/" + id + "/" + action)
                .with(csrf())
                .with(who)
                .contentType("application/json")
                .content(mapper.writeValueAsBytes(body)));
    }

    private ResultActions act(String action, int version, String actor) throws Exception {
        return request(action, version, "SECURITY", "incident", false, operator(actor));
    }

    private List<AuditEntryResponse> history() {
        return audit.list(null, null, id, null, null, null, 0, 50).getContent();
    }

    private AuditEntryResponse success(
            ResultActions response, int before, String target, String actor, String reason, String note, boolean share)
            throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.status").value(target));
        int after = version(target);
        assertThat(after).isNotEqualTo(before);
        response.andExpect(jsonPath("$.version").value(after));
        if (target.equals("ACTIVE")) {
            verify(provisioning).reactivate(site);
        } else {
            verify(provisioning).suspend(site);
        }
        var entries = history();
        assertThat(entries).hasSize(1);
        var entry = entries.get(0);
        assertThat(entry.action()).isEqualTo(target.equals("ACTIVE") ? "WORKSPACE_REACTIVATED" : "WORKSPACE_SUSPENDED");
        assertThat(entry.actor()).isEqualTo(actor);
        assertThat(entry.at()).isNotNull();
        assertThat(entry.targetType()).isEqualTo("WORKSPACE");
        assertThat(entry.targetId()).isEqualTo(id);
        assertThat(entry.siteName()).isEqualTo(site);
        assertThat(entry.companyName()).isEqualTo(site + " Ltd");
        assertThat(entry.reasonCode()).isEqualTo(reason);
        assertThat(entry.note()).isEqualTo(note);
        assertThat(entry.shareReason()).isEqualTo(share);
        assertThat(entry.result()).isNotBlank().doesNotStartWith("FAILED").doesNotStartWith("REFUSED");
        return entry;
    }

    @Test
    @DisplayName("AC-008.1 suspend an active workspace")
    void suspend() throws Exception {
        for (String reason : List.of("LOAD", "SECURITY", "COMPANY_REQUEST", "TERMS", "OTHER")) {
            int before = seed("ACTIVE");
            String note = "x".repeat(500);
            var response = request("suspend", before, reason, note, true, operator(FIRST));
            success(response, before, "SUSPENDED", FIRST, reason, note, true);
        }
    }

    @Test
    @DisplayName("AC-008.2 reactivate a suspended workspace")
    void reactivate() throws Exception {
        int before = seed("SUSPENDED");
        success(act("reactivate", before, FIRST), before, "ACTIVE", FIRST, "SECURITY", "incident", false);
    }

    private static final String ADMIN = "primary@actions.test";
    private static final String OTHER = "other@actions.test";

    private int withAdmins(String state) throws Exception {
        int before = seed(state);
        jdbc.update("UPDATE tenant_workspace SET workspace_id=? WHERE workspace_id=?", TwoTenantDatabases.ACME, id);
        id = TwoTenantDatabases.ACME;
        account(TwoTenantDatabases.tenantA(), ADMIN, "ACTIVE", true);
        account(TwoTenantDatabases.tenantA(), OTHER, "ACTIVE", true);
        account(TwoTenantDatabases.tenantA(), "inactive@actions.test", "DEACTIVATED", true);
        account(TwoTenantDatabases.tenantA(), "ordinary@actions.test", "ACTIVE", false);
        account(TwoTenantDatabases.tenantB(), "foreign@actions.test", "ACTIVE", true);
        return before;
    }

    private static void account(JdbcTemplate db, String address, String state, boolean admin) {
        UUID user = UUID.randomUUID();
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at) VALUES (?,?,'Test',?,now())",
                user,
                address,
                state);
        if (admin) db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now())", user);
    }

    @AfterEach
    void clearAdmins() {
        if (!TwoTenantDatabases.ACME.equals(id)) return;
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update(
                    "DELETE FROM user_role WHERE user_id IN (SELECT id FROM app_user WHERE email LIKE '%@actions.test')");
            db.update("DELETE FROM app_user WHERE email LIKE '%@actions.test'");
        }
        jdbc.update("DELETE FROM tenant_workspace WHERE workspace_id=?", id);
    }

    private List<OutboundEmail> messages(int count) {
        var sent = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(email, times(count)).queuePlatform(sent.capture());
        verify(email, never()).queue(any());
        return sent.getAllValues();
    }

    private void assertCommittedAction(String target, int previousEntries) throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            var independent = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            assertThat(independent.queryForObject(
                            "SELECT status FROM tenant_workspace WHERE workspace_id=?", String.class, id))
                    .isEqualTo(target);
            assertThat(independent.queryForObject(
                            "SELECT count(*) FROM operator_audit_entry WHERE target_id=?", Integer.class, id))
                    .isEqualTo(previousEntries + 1);
        }
    }

    private void observeAdminLookup(String target, int previousEntries) {
        doAnswer(call -> {
                    assertThat(call.<UUID>getArgument(0)).isEqualTo(id);
                    assertCommittedAction(target, previousEntries);
                    return call.callRealMethod();
                })
                .when(accounts)
                .activeAdminEmails(any());
    }

    private void assertUnboundEnqueue(String target, int previousEntries) throws Exception {
        assertThat(tenantBinding.currentWorkspaceId()).isEmpty();
        assertThatThrownBy(routingScope::currentWorkspaceId)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no Workspace is bound to this thread");
        assertCommittedAction(target, previousEntries);
    }

    private void observeEnqueue(String target, int previousEntries) {
        doAnswer(call -> {
                    assertUnboundEnqueue(target, previousEntries);
                    return UUID.randomUUID();
                })
                .when(email)
                .queuePlatform(any());
    }

    @Test
    @DisplayName("AC-008.3 notify only active admins after commit")
    void activeAdminsAfterCommit() throws Exception {
        int before = withAdmins("ACTIVE");
        int previousEntries = history().size();
        observeAdminLookup("SUSPENDED", previousEntries);
        observeEnqueue("SUSPENDED", previousEntries);
        var response = act("suspend", before, FIRST);
        response.andExpect(status().isOk()).andExpect(jsonPath("$.emailQueued").value(true));
        verify(accounts).activeAdminEmails(id);
        assertThat(messages(2)).extracting(OutboundEmail::recipient).containsExactlyInAnyOrder(ADMIN, OTHER);
    }

    @Test
    @DisplayName("AC-008.3 share reason and note")
    void sharedReason() throws Exception {
        checkContent(true);
    }

    @Test
    @DisplayName("AC-008.3 withhold private details")
    void privateReason() throws Exception {
        checkContent(false);
    }

    private void checkContent(boolean share) throws Exception {
        int before = withAdmins("ACTIVE");
        String note = "restricted note 551";
        for (String action : List.of("suspend", "reactivate")) {
            String target = action.equals("suspend") ? "SUSPENDED" : "ACTIVE";
            int previousEntries = history().size();
            observeAdminLookup(target, previousEntries);
            observeEnqueue(target, previousEntries);
            var result = request(action, before, "SECURITY", note, share, operator(FIRST))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.emailQueued").value(true))
                    .andReturn();
            before = mapper.readTree(result.getResponse().getContentAsString())
                    .get("version")
                    .asInt();
            verify(accounts).activeAdminEmails(id);
            String suffix = action.equals("suspend") ? " was suspended" : " is active again";
            var queued = messages(2);
            assertThat(queued).extracting(OutboundEmail::recipient).containsExactlyInAnyOrder(ADMIN, OTHER);
            for (var message : queued) {
                assertThat(message.subject()).isEqualTo("Your T-Solve workspace " + site + suffix);
                String body = message.bodyText() + " " + message.bodyHtml();
                assertThat(body)
                        .containsPattern("[0-9]{1,2}:[0-9]{2}")
                        .contains("Contact your T-Solve representative for assistance.");
                if (share) {
                    assertThat(body).containsIgnoringCase("security").contains(note);
                } else {
                    assertThat(body).contains("for operational reasons");
                    assertThat(message.subject() + body)
                            .doesNotContainIgnoringCase("security")
                            .doesNotContain(note);
                }
            }
            clearInvocations(accounts, email);
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("AC-008.7 survive queue failure")
    void queueFailure(CapturedOutput output) throws Exception {
        int before = withAdmins("ACTIVE");
        int previousEntries = history().size();
        observeAdminLookup("SUSPENDED", previousEntries);
        doAnswer(call -> {
                    assertUnboundEnqueue("SUSPENDED", previousEntries);
                    throw new IllegalStateException("queue rejected " + ADMIN);
                })
                .when(email)
                .queuePlatform(any());
        int offset = output.getAll().length();
        var response = act("suspend", before, FIRST);
        int after = version("SUSPENDED");
        assertThat(after).isNotEqualTo(before);
        response.andExpect(status().isOk()).andExpect(jsonPath("$.version").value(after));
        assertThat(history())
                .filteredOn(entry -> site.equals(entry.siteName()))
                .extracting(AuditEntryResponse::action)
                .containsExactly("WORKSPACE_SUSPENDED");
        response.andExpect(jsonPath("$.emailQueued").value(false));
        verify(accounts).activeAdminEmails(id);
        verify(email, atLeastOnce()).queuePlatform(any());
        verify(email, never()).queue(any());
        assertThat(output.getAll().substring(offset))
                .containsPattern("(?i)(mail|queue|notif)")
                .doesNotContain("@actions.test");
    }

    private void unchanged(String state, int before) throws Exception {
        assertThat(version(state)).isEqualTo(before);
        assertThat(history()).isEmpty();
        verifyNoInteractions(email);
    }

    @Test
    @DisplayName("AC-008.5 reject invalid fields")
    void invalidFields() throws Exception {
        for (String action : List.of("suspend", "reactivate")) {
            String state = action.equals("suspend") ? "ACTIVE" : "SUSPENDED";
            int before = seed(state);
            request(action, before, null, "ok", false, operator(FIRST))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("reasonCode"));
            for (String note : new String[] {null, "x".repeat(501)}) {
                request(action, before, "OTHER", note, true, operator(FIRST))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("note"));
            }
            unchanged(state, before);
        }
        verifyNoInteractions(provisioning);
    }

    private void conflict(ResultActions response, AuditEntryResponse winner) throws Exception {
        var result = response.andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.params.operator").value(winner.actor()))
                .andReturn();
        String at = mapper.readTree(result.getResponse().getContentAsString())
                .at("/params/at")
                .asText();
        assertThat(Instant.parse(at)).isEqualTo(winner.at());
    }

    @Test
    @DisplayName("AC-008.6 refuse stale version and same status")
    void refuseConflict() throws Exception {
        int before = seed("ACTIVE");
        var winner = success(act("suspend", before, FIRST), before, "SUSPENDED", FIRST, "SECURITY", "incident", false);
        int current = version("SUSPENDED");
        org.mockito.Mockito.clearInvocations(email);
        conflict(act("reactivate", before, SECOND), winner);
        conflict(act("suspend", current, SECOND), winner);
        assertThat(version("SUSPENDED")).isEqualTo(current);
        assertThat(history()).containsExactly(winner);
        verifyNoMoreInteractions(provisioning);
        verifyNoInteractions(email);
    }

    @Test
    @DisplayName("AC-008.6 serialize two competing operators")
    void competingOperators() throws Exception {
        int before = seed("ACTIVE");
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return act("suspend", before, FIRST);
            });
            var second = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return act("suspend", before, SECOND);
            });
            var a = first.get(30, TimeUnit.SECONDS);
            var b = second.get(30, TimeUnit.SECONDS);
            boolean firstWon = a.andReturn().getResponse().getStatus() == 200;
            var winner = success(
                    firstWon ? a : b, before, "SUSPENDED", firstWon ? FIRST : SECOND, "SECURITY", "incident", false);
            conflict(firstWon ? b : a, winner);
            verifyNoMoreInteractions(provisioning);
        }
    }

    @Test
    @DisplayName("AC-008.6 handle provisioning failure")
    void provisioningFailure() throws Exception {
        doThrow(new IllegalStateException("failed")).when(provisioning).suspend(anyString());
        doThrow(new IllegalStateException("failed")).when(provisioning).reactivate(anyString());
        for (String action : List.of("suspend", "reactivate")) {
            String state = action.equals("suspend") ? "ACTIVE" : "SUSPENDED";
            int before = seed(state);
            act(action, before, FIRST).andExpect(status().isBadGateway());
            unchanged(state, before);
        }
    }

    @Test
    @DisplayName("AC-010.1 roll back on audit failure")
    void auditFailure() throws Exception {
        int before = seed("ACTIVE");
        jdbc.execute("ALTER TABLE operator_audit_entry ADD CONSTRAINT fail_insert CHECK (false) NOT VALID");
        try {
            try {
                act("suspend", before, FIRST).andExpect(status().is5xxServerError());
            } catch (jakarta.servlet.ServletException failure) {
                assertThat(failure).hasStackTraceContaining("fail_insert");
            }
            verify(provisioning).suspend(site);
            unchanged("ACTIVE", before);
        } finally {
            jdbc.execute("ALTER TABLE operator_audit_entry DROP CONSTRAINT fail_insert");
        }
    }

    @Test
    @WithTSolveUser
    @DisplayName("edge 1 deny unauthenticated and unauthorized action requests")
    void accessDenied() throws Exception {
        for (String action : List.of("suspend", "reactivate")) {
            String state = action.equals("suspend") ? "ACTIVE" : "SUSPENDED";
            int before = seed(state);
            request(action, before, "LOAD", null, false, anonymous()).andExpect(status().isUnauthorized());
            request(
                            action,
                            before,
                            "LOAD",
                            null,
                            false,
                            org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                                    .testSecurityContext())
                    .andExpect(status().isForbidden());
            unchanged(state, before);
        }
        verifyNoInteractions(provisioning);
    }
}
