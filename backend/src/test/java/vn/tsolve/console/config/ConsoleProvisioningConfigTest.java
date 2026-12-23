package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.controller.ConsoleWorkspaceController;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.mapper.OperatorAuditMapper;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.console.service.impl.WorkspaceActionServiceImpl;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.TenantDataSourceConfig;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.platform.tenantdb.TenantDatabaseProvisioner;
import vn.tsolve.platform.tenantdb.TenantMigrator;

class ConsoleProvisioningConfigTest {

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(
            basePackages = {"vn.tsolve.platform.config", "vn.tsolve.console.config"},
            useDefaultFilters = false,
            includeFilters =
                    @ComponentScan.Filter(
                            type = FilterType.REGEX,
                            pattern = ".*\\.(ConsoleCatalogConfig|\\w*ProvisioningConfig)"))
    static class WebConfiguration {}

    @Test
    @DisplayName(
            "AC-013.13 configured Console web context exposes the shared WorkspaceProvisioning service without ops")
    void exposesSharedProvisioning() {
        consoleRunner().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ConsoleCatalogConfig.class);
            assertThat(context).hasSingleBean(TenantDatabaseProvisioner.class);
            assertThat(context).hasSingleBean(WorkspaceProvisioning.class);
            assertThat(context.getBean(WorkspaceProvisioning.class)).isInstanceOf(WorkspaceProvisioningService.class);
        });
    }

    @Test
    void workspaceWebHasNoCreationBeans_AC_013_20_AC_001_61() {
        webRunner().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(WorkspaceProvisioning.class);
            assertThat(context).doesNotHaveBean(TenantDatabaseProvisioner.class);
            for (String key : List.of("admin-client-secret", "google-client-id", "google-client-secret")) {
                assertThat(context.getEnvironment().containsProperty("tsolve.keycloak-provisioning." + key))
                        .isFalse();
            }
        });
    }

    @Test
    void registryFailureBeforeCreationSkipsUndo_AC_013_6() {
        consoleRunner().run(context -> {
            var registry = context.getBean(RegistryRepository.class);
            String email = "admin@acme.test";
            when(registry.emailOwner(email)).thenThrow(new IllegalStateException(email));
            var service = context.getBean(WorkspaceProvisioning.class);
            var failure = catchThrowableOfType(
                    () -> service.create("acme", email, "acme.test", "Acme"), WorkspaceCreationFailedException.class);
            assertThat(failure.step()).isZero();
            assertThat(failure).hasMessageContaining("step 0").hasStackTraceContaining("IllegalStateException");
            assertThat(failure).hasMessageNotContaining(email);
            assertThat(failure.getCause()).hasMessageNotContaining(email).hasNoCause();
            verify(registry, never()).deleteWorkspace(any());
            verify(context.getBean(TenantPoolRegistry.class), never()).evict(any());
        });
    }

    private WebApplicationContextRunner consoleRunner() {
        return webRunner()
                .withPropertyValues(
                        "spring.profiles.active=console",
                        "TENANT_DB_HOST=localhost",
                        "DB_MIGRATION_USER=owner_"
                                + UUID.randomUUID().toString().replace("-", ""),
                        "DB_MIGRATION_PASSWORD=" + UUID.randomUUID())
                .withBean("tenantDataSources", TenantPoolRegistry.class, () -> mock(TenantPoolRegistry.class));
    }

    @Test
    @DisplayName("BUG-524 configured Registry in dev starts and keeps Workspace reads available without routing")
    void startsWithWorkspaceReadsInDevWithoutTenantRouting_BUG_524() {
        WorkspaceLoadService reads = mock(WorkspaceLoadService.class);
        var workspaceLoad = new WorkspaceLoadList(false, Instant.EPOCH, 30, List.of());
        when(reads.list(List.of(), List.of(), null, null)).thenReturn(workspaceLoad);

        webRunner()
                .withPropertyValues("spring.profiles.active=dev")
                .withUserConfiguration(
                        TenantDataSourceConfig.class,
                        ConsoleWorkspaceController.class,
                        WorkspaceActionServiceImpl.class)
                .withBean(WorkspaceLoadService.class, () -> reads)
                .withBean(WorkspaceAccountReader.class, () -> mock(WorkspaceAccountReader.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TenantPoolRegistry.class);
                    assertThat(context).doesNotHaveBean(WorkspaceProvisioning.class);
                    var response =
                            context.getBean(ConsoleWorkspaceController.class).listWorkspaceLoad(null, null, null, null);
                    assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
                    assertThat(response.getBody()).isEqualTo(workspaceLoad);
                });
    }

    private WebApplicationContextRunner webRunner() {
        return new WebApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(WebConfiguration.class)
                .withPropertyValues(
                        "REGISTRY_DB_URL=jdbc:postgresql://localhost/registry",
                        "tsolve.registry.url=${REGISTRY_DB_URL}",
                        "REGISTRY_DB_USER=registry",
                        "REGISTRY_DB_PASSWORD=test",
                        "CATALOG_SECRET_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "CONSOLE_PROMETHEUS_URL=http://127.0.0.1:1")
                .withBean(ConsoleCatalog.JDBC_CLIENT, JdbcClient.class, () -> mock(JdbcClient.class))
                .withBean(
                        ConsoleCatalog.TRANSACTION_MANAGER,
                        PlatformTransactionManager.class,
                        () -> mock(PlatformTransactionManager.class))
                .withBean(OperatorAuditMapper.class, () -> mock(OperatorAuditMapper.class))
                .withBean(WorkspaceCatalog.class, () -> mock(WorkspaceCatalog.class))
                .withBean(TenantMigrator.class, () -> mock(TenantMigrator.class))
                .withBean(RegistryRepository.class, () -> mock(RegistryRepository.class))
                .withBean(PasswordCipher.class, () -> mock(PasswordCipher.class))
                .withBean(WorkspaceSignInProvisioner.class, () -> mock(WorkspaceSignInProvisioner.class))
                .withBean(FirstAdminCreator.class, () -> mock(FirstAdminCreator.class))
                .withBean(InvitationJobQueue.class, () -> mock(InvitationJobQueue.class))
                .withBean(TenantContext.class, () -> mock(TenantContext.class));
    }
}
