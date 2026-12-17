package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

    @Test
    @DisplayName(
            "AC-013.17 edge 71 queues one job of type platform.first-admin-invitation with the Account id while the "
                    + "Workspace is bound")
    void queuesOneJobWithAccountIdWhileWorkspaceIsBound_AC_013_17_edge_71() {
        TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_A::equals);
        List<RecordedJob> recorded = new ArrayList<>();
        WebJobQueue webJobQueue = (type, recordId) -> {
            recorded.add(new RecordedJob(type, recordId, tenantContext.currentWorkspaceId()));
            return UUID.randomUUID();
        };
        JobRunrInvitationJobQueue queue = new JobRunrInvitationJobQueue(webJobQueue, tenantContext);

        queue.queueFirstAdminInvitation(WORKSPACE_A, ACCOUNT_1);

        assertThat(recorded)
                .containsExactly(
                        new RecordedJob("platform.first-admin-invitation", ACCOUNT_1, Optional.of(WORKSPACE_A)));
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();

        queue.queueFirstAdminInvitation(WORKSPACE_A, ACCOUNT_2);

        assertThat(recorded)
                .containsExactly(
                        new RecordedJob("platform.first-admin-invitation", ACCOUNT_1, Optional.of(WORKSPACE_A)),
                        new RecordedJob("platform.first-admin-invitation", ACCOUNT_2, Optional.of(WORKSPACE_A)));
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
        assertThat(FirstAdminInvitationJobHandler.TYPE).isEqualTo("platform.first-admin-invitation");
    }

    @Test
    @DisplayName("edge 96 AC-013.27 two calls for the same pair store two jobs, each with the Account id only")
    void twoCallsForTheSamePairStoreTwoJobs_edge_96() {
        TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_A::equals);
        List<RecordedJob> recorded = new ArrayList<>();
        WebJobQueue webJobQueue = (type, recordId) -> {
            recorded.add(new RecordedJob(type, recordId, tenantContext.currentWorkspaceId()));
            return UUID.randomUUID();
        };
        JobRunrInvitationJobQueue queue = new JobRunrInvitationJobQueue(webJobQueue, tenantContext);

        queue.queueFirstAdminInvitation(WORKSPACE_A, ACCOUNT_1);
        queue.queueFirstAdminInvitation(WORKSPACE_A, ACCOUNT_1);

        RecordedJob job = new RecordedJob("platform.first-admin-invitation", ACCOUNT_1, Optional.of(WORKSPACE_A));
        assertThat(recorded).containsExactly(job, job);
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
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

    @ParameterizedTest(name = "AC-013.15 web-jobs={0}, worker={1} -> present={2}")
    @MethodSource("workerFlags")
    @DisplayName("AC-013.15 the queue bean exists only when web jobs are on and the worker is off")
    void beanExistsOnlyWhenWebJobsOnAndWorkerOff_AC_013_15(
            boolean webJobsEnabled, boolean workerEnabled, boolean expectedPresent) {
        new ApplicationContextRunner()
                .withUserConfiguration(JobRunrInvitationJobQueue.class)
                .withBean(WebJobQueue.class, () -> mock(WebJobQueue.class))
                .withBean(TenantContext.class, () -> mock(TenantContext.class))
                .withPropertyValues(
                        "tsolve.worker.web-jobs-enabled=" + webJobsEnabled, "tsolve.worker.enabled=" + workerEnabled)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    if (expectedPresent) {
                        assertThat(context).hasSingleBean(InvitationJobQueue.class);
                        assertThat(context.getBean(InvitationJobQueue.class))
                                .isInstanceOf(JobRunrInvitationJobQueue.class);
                    } else {
                        assertThat(context).doesNotHaveBean(InvitationJobQueue.class);
                    }
                });
    }

    static Stream<Arguments> workerFlags() {
        return Stream.of(
                Arguments.of(true, false, true),
                Arguments.of(false, false, false),
                Arguments.of(true, true, false),
                Arguments.of(false, true, false));
    }
}
