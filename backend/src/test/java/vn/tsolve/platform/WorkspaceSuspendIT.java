package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import vn.tsolve.platform.client.TenantInfoClient;
import vn.tsolve.platform.dto.WorkspaceReactivated;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSuspended;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.NewWorkspace;
import vn.tsolve.platform.service.impl.WorkspaceCatalogImpl;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.support.PostgresTestBase;

/**
 * {@code suspend} and {@code reactivate} of the {@code WorkspaceProvisioning} service (Task 9a, STORY-013). They never
 * touch the tenant database, so the Workspaces here are Registry rows inserted directly, not created through the saga.
 */
class WorkspaceSuspendIT extends AbstractWorkspaceProvisioningIT {

    @Test
    @DisplayName("AC-013.7 suspend sets Suspended and publishes one WorkspaceSuspended after the commit")
    void suspendSetsSuspendedAndPublishesOneEventAfterCommit_AC_013_7() {
        UUID id = seedWorkspace("acme", WorkspaceStatus.ACTIVE);
        List<String> statusSeenAtPublish = new CopyOnWriteArrayList<>();
        WorkspaceProvisioningService suspender =
                serviceWith(new DataSourceTransactionManager(registryDataSource), event -> {
                    // A new connection: it reads SUSPENDED only if the transaction has committed.
                    statusSeenAtPublish.add(readRegistryRow(id).status());
                    publishedEvents.add(event);
                });

        // AC-013.7 does not say it, but Q3 = A: the site name is trimmed and lower-cased, as create does.
        suspender.suspend(" Acme ");

        assertThat(readRegistryRow(id).status()).isEqualTo("SUSPENDED");
        assertThat(publishedEvents).containsExactly(new WorkspaceSuspended(id));
        assertThat(statusSeenAtPublish).containsExactly("SUSPENDED");
        // What TenantResolverFilter reads on every request (no cache) before it refuses with MSG150.
        assertThat(catalog().findBySiteName("acme"))
                .get()
                .extracting(summary -> summary.status())
                .isEqualTo(WorkspaceStatus.SUSPENDED);
    }

    @Test
    @DisplayName("AC-013.8 reactivate sets Active and publishes one WorkspaceReactivated after the commit")
    void reactivateSetsActiveAndPublishesOneEventAfterCommit_AC_013_8() {
        UUID id = seedWorkspace("acme", WorkspaceStatus.SUSPENDED);
        List<String> statusSeenAtPublish = new CopyOnWriteArrayList<>();
        WorkspaceProvisioningService reactivator =
                serviceWith(new DataSourceTransactionManager(registryDataSource), event -> {
                    statusSeenAtPublish.add(readRegistryRow(id).status());
                    publishedEvents.add(event);
                });

        reactivator.reactivate(" ACME ");

        assertThat(readRegistryRow(id).status()).isEqualTo("ACTIVE");
        assertThat(publishedEvents).containsExactly(new WorkspaceReactivated(id));
        assertThat(statusSeenAtPublish).containsExactly("ACTIVE");
        assertThat(catalog().findBySiteName("acme"))
                .get()
                .extracting(summary -> summary.status())
                .isEqualTo(WorkspaceStatus.ACTIVE);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noOps")
    @DisplayName("AC-013.9 edge 63 a no-op or an unknown site is refused on siteName, changes nothing and publishes "
            + "nothing")
    void aNoOpOrUnknownSiteChangesNothingAndPublishesNothing_AC_013_9_edge_63(
            String label, WorkspaceStatus seeded, boolean suspend, String site, String ruleFragment) {
        UUID id = seeded == null ? null : seedWorkspace("acme", seeded);
        UUID bystander = seedWorkspace("other", WorkspaceStatus.ACTIVE);

        assertThatThrownBy(() -> {
                    if (suspend) {
                        service.suspend(site);
                    } else {
                        service.reactivate(site);
                    }
                })
                .isInstanceOfSatisfying(WorkspaceRuleException.class, refusal -> {
                    assertThat(refusal.getField()).isEqualTo("siteName");
                    assertThat(refusal.getCode()).isNull();
                    assertThat(refusal.getRule()).containsIgnoringCase(ruleFragment);
                    // The rule never holds the refused value.
                    assertThat(refusal.getRule()).doesNotContainIgnoringCase(site.trim());
                });

        if (id != null) {
            assertThat(readRegistryRow(id).status()).isEqualTo(seeded.name());
        }
        assertThat(readRegistryRow(bystander).status()).isEqualTo("ACTIVE");
        assertThat(publishedEvents).isEmpty();
    }

    static Stream<Arguments> noOps() {
        return Stream.of(
                Arguments.of("suspend a Suspended Workspace", WorkspaceStatus.SUSPENDED, true, "acme", "suspended"),
                Arguments.of("reactivate an Active Workspace", WorkspaceStatus.ACTIVE, false, "acme", "active"),
                Arguments.of("suspend an unknown site", null, true, "nobody", "no Workspace"),
                Arguments.of("reactivate an unknown site", null, false, "nobody", "no Workspace"));
    }

    @Test
    @DisplayName("AC-013.7 a suspend whose commit fails publishes nothing and leaves the Workspace Active")
    void aSuspendWhoseCommitFailsPublishesNothing_AC_013_7() {
        UUID id = seedWorkspace("acme", WorkspaceStatus.ACTIVE);
        WorkspaceProvisioningService failing = serviceWith(
                new DataSourceTransactionManager(registryDataSource) {
                    @Override
                    protected void doCommit(DefaultTransactionStatus status) {
                        throw new IllegalStateException("commit failed (test)");
                    }
                },
                publishedEvents::add);

        assertThatThrownBy(() -> failing.suspend("acme")).isInstanceOf(RuntimeException.class);

        assertThat(readRegistryRow(id).status()).isEqualTo("ACTIVE");
        assertThat(publishedEvents).isEmpty();
    }

    @Test
    @DisplayName("AC-013.9 edge 63 two concurrent suspends of one Workspace publish exactly one event")
    void twoConcurrentSuspendsPublishOneEvent_AC_013_9_edge_63() throws Exception {
        UUID id = seedWorkspace("acme", WorkspaceStatus.ACTIVE);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<Throwable>> outcomes = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                outcomes.add(threads.submit(() -> {
                    start.await();
                    try {
                        service.suspend("acme");
                        return null;
                    } catch (RuntimeException failure) {
                        return failure;
                    }
                }));
            }
            start.countDown();
            List<Throwable> failures = new ArrayList<>();
            for (Future<Throwable> outcome : outcomes) {
                Throwable failure = outcome.get(30, TimeUnit.SECONDS);
                if (failure != null) {
                    failures.add(failure);
                }
            }

            assertThat(failures).hasSize(1).allSatisfy(failure -> assertThat(failure)
                    .isInstanceOf(WorkspaceRuleException.class));
        } finally {
            threads.shutdownNow();
        }
        assertThat(readRegistryRow(id).status()).isEqualTo("SUSPENDED");
        assertThat(publishedEvents).containsExactly(new WorkspaceSuspended(id));
    }

    private UUID seedWorkspace(String siteName, WorkspaceStatus status) {
        UUID id = UUID.randomUUID();
        String dbName = expectedDbName(id);
        registry.insert(new NewWorkspace(
                id,
                siteName,
                "Company " + siteName,
                status,
                dbName,
                dbName,
                cipher.encrypt(id, "unused-runtime-password"),
                "1",
                siteName + ".test",
                "admin@" + siteName + ".test"));
        return id;
    }

    private WorkspaceProvisioningService serviceWith(
            PlatformTransactionManager transactions, Consumer<Object> publisher) {
        ApplicationEventPublisher events = publisher::accept;
        return new WorkspaceProvisioningService(
                dbProvisioner,
                migrator,
                registry,
                cipher,
                poolRegistry,
                signInProvisioner,
                firstAdminCreator,
                invitationJobQueue,
                tenantContext,
                transactions,
                events);
    }

    private WorkspaceCatalogImpl catalog() {
        // A separate catalog on the same Registry: what a request reads, with no state shared with the service.
        var separateDataSource = new DriverManagerDataSource(
                registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD);
        return new WorkspaceCatalogImpl(
                new RegistryRepository(JdbcClient.create(separateDataSource)),
                tenantContext,
                mock(TenantInfoClient.class));
    }
}
