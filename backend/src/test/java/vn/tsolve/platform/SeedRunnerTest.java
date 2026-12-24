package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.config.OpsProvisioningConfig;
import vn.tsolve.platform.config.ProvisioningPortsCheck;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.seed.OpsRunner;
import vn.tsolve.platform.seed.SeedRunner;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.platform.tenantdb.TenantMigratorConfig;
import vn.tsolve.platform.tenantdb.TenantStartupMigrator;
import vn.tsolve.worker.config.WebJobsConfiguration;

@ExtendWith(OutputCaptureExtension.class)
class SeedRunnerTest {
    private static final String DEMO = "../infra/seed/demo-workspaces.json";
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final WorkspaceProvisioning provisioning = mock(WorkspaceProvisioning.class);
    private final MockEnvironment env = new MockEnvironment().withProperty("TSOLVE_SEED_FILE", DEMO);

    private int run(String environment) {
        if (environment != null) {
            env.setProperty("TSOLVE_ENVIRONMENT", environment);
        }
        var exits = new ArrayList<Integer>();
        new SeedRunner(provisioning, catalog, new ObjectMapper(), env, exits::add)
                .run(new DefaultApplicationArguments());
        assertThat(exits).hasSize(1);
        return exits.getFirst();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"production", "prod", " ", "DEV", "dev ", "test"})
    void AC_012_3_refusesBeforeReadingOrProvisioning(String environment, CapturedOutput output) {
        env.setProperty("TSOLVE_SEED_FILE", "missing.json");
        assertThat(run(environment)).isNotZero();
        assertThat(output).contains("TSOLVE_ENVIRONMENT").doesNotContain("TSOLVE_SEED_FILE");
        verifyNoInteractions(catalog, provisioning);
    }

    @Test
    void AC_012_3_abortsSpringBeforeDatabaseBeansAreCreated() {
        new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=seed", "TSOLVE_ENVIRONMENT=production")
                .withUserConfiguration(SeedRunner.class)
                .withBean(javax.sql.DataSource.class, () -> {
                    throw new AssertionError("database initialized");
                })
                .run(context -> assertThat(context.getStartupFailure()).hasMessageContaining("TSOLVE_ENVIRONMENT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "staging"})
    void AC_012_1_provisionsBothDemoWorkspaces(String environment, CapturedOutput output) {
        assertThat(run(environment)).isZero();
        verify(provisioning).create("bluefin-demo", "admin@bluefin-demo.io.vn", "bluefin-demo.io.vn", "Bluefin demo");
        verify(provisioning)
                .create("northwind-demo", "admin@northwind-demo.io.vn", "northwind-demo.io.vn", "Northwind demo");
        verifyNoMoreInteractions(provisioning);
        assertThat(output).doesNotContain("@");
    }

    @Test
    void AC_012_5_skipsBothExistingWorkspaces(CapturedOutput output) {
        when(catalog.findBySiteName(anyString())).thenReturn(Optional.of(mock(WorkspaceSummary.class)));
        assertThat(run("dev")).isZero();
        verifyNoInteractions(provisioning);
        assertThat(output)
                .contains("bluefin-demo already exists, skipped", "northwind-demo already exists, skipped")
                .doesNotContain("@");
    }

    @Test
    void AC_012_6_namesTheRefusedWorkspaceAndStops(CapturedOutput output) {
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new WorkspaceRuleException("MSG155", "email", "the email rule"));
        assertThat(run("staging")).isNotZero();
        verify(provisioning).create("bluefin-demo", "admin@bluefin-demo.io.vn", "bluefin-demo.io.vn", "Bluefin demo");
        verifyNoMoreInteractions(provisioning);
        assertThat(output).contains("bluefin-demo refused: the email rule").doesNotContain("northwind-demo", "@");
    }

    @Test
    void AC_012_6_badFileDoesNotEchoItsContents(@TempDir Path dir, CapturedOutput output) throws IOException {
        Path file = Files.writeString(dir.resolve("broken.json"), "secret admin@example.test");
        env.setProperty("TSOLVE_SEED_FILE", file.toString());
        assertThat(run("dev")).isNotZero();
        verifyNoInteractions(catalog, provisioning);
        assertThat(output).contains("TSOLVE_SEED_FILE").doesNotContain("secret", "@");
    }

    @Test
    void AC_012_4_productionConfigurationHasNoSeedReference() throws IOException {
        for (String dir : List.of("..", "../infra", "../.github/workflows")) {
            try (var files = Files.list(Path.of(dir))) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String name = file.getFileName().toString();
                    if (name.matches("(?i).*\\bprod(uction)?\\b.*\\.(ya?ml|example|template|sample)")) {
                        assertThat(Files.readString(file)).as(name).doesNotContainIgnoringCase("seed");
                    }
                }
            }
        }
    }

    @Test
    void AC_012_1_seedLoadsTheKeycloakProvisioningKeys_BUG_591() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=seed", "KEYCLOAK_ADMIN_CLIENT_SECRET=seed-test-secret")
                .run(context -> assertThat(context.getEnvironment()
                                .getProperty("tsolve.keycloak-provisioning.admin-client-secret"))
                        .isEqualTo("seed-test-secret"));
    }

    @Test
    void AC_012_1_seedQueuesInvitationsWithoutWebServerWorkerOrOpsAudit() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues(
                        "spring.profiles.active=seed",
                        "TSOLVE_ENVIRONMENT=dev",
                        "tsolve.worker.jdbc-url=jdbc:postgresql://127.0.0.1:1/unused",
                        "tsolve.registry.url=jdbc:postgresql://127.0.0.1:1/unused",
                        "tsolve.registry.liquibase.enabled=false",
                        "tsolve.registry.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "tsolve.tenant-db.host=localhost",
                        "tsolve.tenant-db.owner-user=owner",
                        "tsolve.tenant-db.owner-password=unused")
                .withUserConfiguration(
                        SeedRunner.class,
                        OpsRunner.class,
                        OpsProvisioningConfig.class,
                        ProvisioningPortsCheck.class,
                        WebJobsConfiguration.class,
                        JobRunrInvitationJobQueue.class,
                        RegistryDataSourceConfig.class,
                        TenantMigratorConfig.class,
                        TenantStartupMigrator.class)
                .withBean("tenantDataSources", TenantPoolRegistry.class, () -> mock(TenantPoolRegistry.class))
                .withBean(ObjectMapper.class, () -> new ObjectMapper())
                .withBean(TenantContext.class, () -> mock(TenantContext.class))
                .withBean(WorkspaceSignInProvisioner.class, () -> mock(WorkspaceSignInProvisioner.class))
                .withBean(FirstAdminCreator.class, () -> mock(FirstAdminCreator.class))
                .run(context -> {
                    assertThat(context)
                            .hasNotFailed()
                            .hasSingleBean(ProvisioningPortsCheck.class)
                            .hasSingleBean(InvitationJobQueue.class)
                            .hasSingleBean(WorkspaceProvisioning.class)
                            .hasSingleBean(SeedRunner.class)
                            .doesNotHaveBean(OpsRunner.class)
                            .doesNotHaveBean(TenantStartupMigrator.class);
                    var env = context.getEnvironment();
                    assertThat(env.getProperty("spring.main.web-application-type"))
                            .isEqualTo("none");
                    assertThat(env.getProperty("spring.liquibase.enabled")).isEqualTo("false");
                    assertThat(env.getProperty("tsolve.worker.enabled")).isEqualTo("false");
                });
    }
}
