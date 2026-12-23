package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.config.ConsoleProvisioningConfig;
import vn.tsolve.platform.config.OpsProvisioningConfig;
import vn.tsolve.platform.config.ProvisioningPortsCheck;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.seed.OpsRunner;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.tenantdb.TenantMigratorConfig;
import vn.tsolve.platform.tenantdb.TenantStartupMigrator;
import vn.tsolve.support.PostgresTestBase;

class ConsoleWorkspaceCreateIT extends AbstractWorkspaceProvisioningIT {

    @Test
    void createsFromConsole_AC_013_13_AC_013_1_AC_013_22_AC_013_24() {
        UUID admin = UUID.randomUUID();
        when(signInProvisioner.provision(any(), eq("acme"), eq("acme.test"))).thenReturn(Optional.of("org-acme"));
        when(firstAdminCreator.createFirstAdmin(any(), eq("admin@acme.test"))).thenReturn(admin);
        doAnswer(invocation -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    assertThat(readRegistryRow(invocation.getArgument(0)).firstAdminAccountId())
                            .isEqualTo(admin);
                    return null;
                })
                .when(invitationJobQueue)
                .queueFirstAdminInvitation(any(), any());

        console().run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(OpsRunner.class);
            var created =
                    context.getBean(WorkspaceProvisioning.class).create("Acme", "Admin@acme.test", "Acme.test", "Acme");

            assertThat(created.status()).isEqualTo(WorkspaceStatus.ACTIVE);
            assertThat(created.siteName()).isEqualTo("acme");
            assertThat(created.keycloakOrganizationId()).contains("org-acme");
            UUID id = created.id();
            assertThat(databaseOwner(expectedDbName(id))).contains(PostgresTestBase.OWNER_USER);
            assertThat(roleExists(expectedDbName(id))).isTrue();
            assertThat(readEmailOwner("admin@acme.test")).contains(id);
            assertThat(readRegistryRow(id).keycloakOrganizationId()).isEqualTo("org-acme");
            verify(signInProvisioner).provision(id, "acme", "acme.test");
            verify(firstAdminCreator).createFirstAdmin(id, "admin@acme.test");
            verify(invitationJobQueue).queueFirstAdminInvitation(id, admin);
            verifyNoMoreInteractions(invitationJobQueue);
        });
    }

    @Test
    void failedSignInUndoesCreation_AC_013_6_AC_013_23() {
        when(signInProvisioner.provision(any(), any(), any())).thenThrow(new IllegalStateException("sign-in failed"));

        console().run(context -> {
            var provisioning = context.getBean(WorkspaceProvisioning.class);
            var failure = catchThrowableOfType(
                    () -> provisioning.create("acme", "admin@acme.test", "acme.test", "Acme"),
                    WorkspaceCreationFailedException.class);

            assertThat(failure.step()).isEqualTo(5);
            var id = ArgumentCaptor.forClass(UUID.class);
            verify(signInProvisioner).provision(id.capture(), eq("acme"), eq("acme.test"));
            verify(signInProvisioner).remove(id.getValue());
            assertThat(registry.findById(id.getValue())).isEmpty();
            assertThat(readEmailOwner("admin@acme.test")).isEmpty();
            assertThat(databaseOwner(expectedDbName(id.getValue()))).isEmpty();
            assertThat(roleExists(expectedDbName(id.getValue()))).isFalse();
            verifyNoInteractions(firstAdminCreator, invitationJobQueue);
        });
    }

    private ApplicationContextRunner console() {
        var server = PostgresTestBase.instance();
        String port = String.valueOf(server.getMappedPort(5432));
        return RoutingRunner.routing(Map.ofEntries(
                        Map.entry("REGISTRY_DB_URL", registryUrl),
                        Map.entry("REGISTRY_DB_USER", PostgresTestBase.REGISTRY_USER),
                        Map.entry("REGISTRY_DB_PASSWORD", PostgresTestBase.REGISTRY_PASSWORD),
                        Map.entry("CATALOG_SECRET_KEY", KEY),
                        Map.entry("TENANT_DB_HOST", server.getHost()),
                        Map.entry("TENANT_DB_PORT", port),
                        Map.entry("TENANT_DB_NAME_PREFIX", DB_PREFIX),
                        Map.entry("TENANT_DB_TEMPLATE", PostgresTestBase.TEMPLATE_DB),
                        Map.entry("DB_MIGRATION_USER", PostgresTestBase.OWNER_USER),
                        Map.entry("DB_MIGRATION_PASSWORD", PostgresTestBase.OWNER_PASSWORD),
                        Map.entry("DB_HOST", server.getHost()),
                        Map.entry("DB_PORT", port),
                        Map.entry("DB_NAME", registryUrl.substring(registryUrl.lastIndexOf('/') + 1)),
                        Map.entry("DB_USER", PostgresTestBase.REGISTRY_USER),
                        Map.entry("DB_PASSWORD", PostgresTestBase.REGISTRY_PASSWORD)))
                .withPropertyValues("spring.profiles.active=console")
                .withUserConfiguration(
                        TenantMigratorConfig.class,
                        TenantStartupMigrator.class,
                        ConsoleProvisioningConfig.class,
                        OpsProvisioningConfig.class,
                        OpsRunner.class,
                        ProvisioningPortsCheck.class)
                .withBean(WorkspaceSignInProvisioner.class, () -> signInProvisioner)
                .withBean(FirstAdminCreator.class, () -> firstAdminCreator)
                .withBean(InvitationJobQueue.class, () -> invitationJobQueue);
    }
}
