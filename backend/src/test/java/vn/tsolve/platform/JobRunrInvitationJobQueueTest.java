package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.impl.FirstAdminInvitationJobHandler;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.worker.service.WebJobQueue;

class JobRunrInvitationJobQueueTest {

    private static final UUID WORKSPACE_A = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID WORKSPACE_B = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID ACCOUNT_1 = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID ACCOUNT_2 = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");

    private record RecordedJob(String type, UUID recordId, Optional<UUID> boundWorkspaceId) {}

    @ParameterizedTest(name = "{0}")
    @MethodSource("queuedAccountPairs")
    @DisplayName("AC-013.17 AC-013.27 edge 71 edge 96 queues one job per call with the Account id while the "
            + "Workspace is bound")
    void queuesFirstAdminInvitationJobsWhileWorkspaceIsBound_AC_013_17_AC_013_27_edge_71_edge_96(
            String label, UUID firstAccount, UUID secondAccount) {
        TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_A::equals);
        List<RecordedJob> recorded = new ArrayList<>();
        WebJobQueue webJobQueue = (type, recordId) -> {
            recorded.add(new RecordedJob(type, recordId, tenantContext.currentWorkspaceId()));
            return UUID.randomUUID();
        };
        JobRunrInvitationJobQueue queue = new JobRunrInvitationJobQueue(webJobQueue, tenantContext);

        queue.queueFirstAdminInvitation(WORKSPACE_A, firstAccount);
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
        queue.queueFirstAdminInvitation(WORKSPACE_A, secondAccount);

        assertThat(recorded)
                .containsExactly(
                        new RecordedJob("platform.first-admin-invitation", firstAccount, Optional.of(WORKSPACE_A)),
                        new RecordedJob("platform.first-admin-invitation", secondAccount, Optional.of(WORKSPACE_A)));
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
        assertThat(FirstAdminInvitationJobHandler.TYPE).isEqualTo("platform.first-admin-invitation");
    }

    static Stream<Arguments> queuedAccountPairs() {
        return Stream.of(
                Arguments.of("distinct Accounts", ACCOUNT_1, ACCOUNT_2),
                Arguments.of("repeated Account pair", ACCOUNT_1, ACCOUNT_1));
    }

    @Test
    @DisplayName("AC-013.18 a WebJobQueue failure reaches the caller and the binding is released")
    void propagatesWebJobQueueFailureAndReleasesBinding_AC_013_18() {
        TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_A::equals);
        IllegalStateException failure = new IllegalStateException("Jobs database unreachable");
        WebJobQueue webJobQueue = (type, recordId) -> {
            throw failure;
        };
        JobRunrInvitationJobQueue queue = new JobRunrInvitationJobQueue(webJobQueue, tenantContext);

        assertThatThrownBy(() -> queue.queueFirstAdminInvitation(WORKSPACE_A, ACCOUNT_1))
                .isSameAs(failure);
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
    }

    @Test
    @DisplayName(
            "edge 71b AC-013.18 a caller that has already bound another Workspace is refused and nothing is queued")
    void refusesWhenAnotherWorkspaceIsAlreadyBound_edge_71b_AC_013_18() {
        TenantContext tenantContext =
                new ThreadLocalTenantContext(id -> WORKSPACE_A.equals(id) || WORKSPACE_B.equals(id));
        WebJobQueue webJobQueue = mock(WebJobQueue.class);
        JobRunrInvitationJobQueue queue = new JobRunrInvitationJobQueue(webJobQueue, tenantContext);

        tenantContext.runIn(WORKSPACE_B, () -> {
            assertThatThrownBy(() -> queue.queueFirstAdminInvitation(WORKSPACE_A, ACCOUNT_1))
                    .isInstanceOf(IllegalStateException.class);
            verifyNoInteractions(webJobQueue);
            assertThat(tenantContext.currentWorkspaceId()).contains(WORKSPACE_B);
        });

        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
    }

    @ParameterizedTest(name = "AC-013.15 web-jobs={0}, worker={1}")
    @MethodSource("workerFlags")
    @DisplayName("AC-013.15 the queue bean exists only when web jobs are on and the worker is off")
    void beanExistsOnlyWhenWebJobsOnAndWorkerOff_AC_013_15(
            boolean webJobsEnabled, boolean workerEnabled, Consumer<AssertableApplicationContext> assertion) {
        new ApplicationContextRunner()
                .withUserConfiguration(JobRunrInvitationJobQueue.class)
                .withBean(WebJobQueue.class, () -> mock(WebJobQueue.class))
                .withBean(TenantContext.class, () -> mock(TenantContext.class))
                .withPropertyValues(
                        "tsolve.worker.web-jobs-enabled=" + webJobsEnabled, "tsolve.worker.enabled=" + workerEnabled)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertion.accept(context);
                });
    }

    static Stream<Arguments> workerFlags() {
        Consumer<AssertableApplicationContext> present = context -> {
            assertThat(context).hasSingleBean(InvitationJobQueue.class);
            assertThat(context.getBean(InvitationJobQueue.class)).isInstanceOf(JobRunrInvitationJobQueue.class);
        };
        Consumer<AssertableApplicationContext> absent =
                context -> assertThat(context).doesNotHaveBean(InvitationJobQueue.class);
        return Stream.of(
                Arguments.of(true, false, present),
                Arguments.of(false, false, absent),
                Arguments.of(true, true, absent),
                Arguments.of(false, true, absent));
    }
}
