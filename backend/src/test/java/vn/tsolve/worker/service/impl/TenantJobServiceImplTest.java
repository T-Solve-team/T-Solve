package vn.tsolve.worker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.storage.InMemoryStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.worker.dto.TenantJobRequest;
import vn.tsolve.worker.service.TenantJobHandler;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class TenantJobServiceImplTest {
    private final UUID workspace = UUID.randomUUID();
    private final UUID recordId = UUID.randomUUID();
    private final FixedWorkerTenantService context =
            new FixedWorkerTenantService(Set.of(workspace), Set.of(), new ThreadLocalTenantContext(id -> true));
    private final InMemoryStorageProvider storage = new InMemoryStorageProvider();
    private final JobMapper mapper = new JobMapper(new JacksonJsonMapper());
    private final AtomicInteger calls = new AtomicInteger();
    private final TenantJobHandler businessHandler = new TenantJobHandler() {
        public String handlerType() {
            return "test-record";
        }

        public void execute(UUID id) {
            assertThat(context.currentWorkspaceId()).contains(workspace);
            assertThat(id).isEqualTo(recordId);
            calls.incrementAndGet();
        }
    };
    private final TenantJobRequestHandler handler =
            new TenantJobRequestHandler(new TenantExecutionServiceImpl(context), List.of(businessHandler));

    @AfterEach
    void closeStorage() {
        storage.close();
    }

    @Test
    void persistsCapturedWorkspaceAndRoundTripsPayload_AC_002_1_AC_002_3() {
        storage.setJobMapper(mapper);
        var queue = new TenantJobServiceImpl(context, new JobRequestScheduler(storage), handler);
        context.runIn(workspace, () -> {
            UUID jobId = queue.enqueue("test-record", recordId);
            var job = mapper.deserializeJob(mapper.serializeJob(storage.getJobById(jobId)));
            var request = (TenantJobRequest) job.getJobDetails().getJobParameterValues()[0];
            assertThat(request.workspaceId()).isEqualTo(workspace);
            assertThat(request.recordId()).isEqualTo(recordId);
            assertThat(request.handlerType()).isEqualTo("test-record");
            handler.run(request);
        });
        assertThat(calls).hasValue(1);
        assertThat(context.currentWorkspaceId()).isEmpty();
    }

    @Test
    void rejectsUnboundAndInvalidEnqueueWithoutPersisting_AC_002_2() {
        storage.setJobMapper(mapper);
        var queue = new TenantJobServiceImpl(context, new JobRequestScheduler(storage), handler);
        assertThatThrownBy(() -> queue.enqueue("test-record", recordId)).isInstanceOf(IllegalStateException.class);
        context.runIn(workspace, () -> {
            assertThatThrownBy(() -> queue.enqueue("unknown", recordId)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> queue.enqueue("test-record", null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> queue.enqueue(null, recordId)).isInstanceOf(RuntimeException.class);
        });
        assertThat(storage.getJobStats().getTotal()).isZero();
    }

    @Test
    void enqueueFromRequestBindsTheEnqueueWorkspace_BUG_324() {
        storage.setJobMapper(mapper);
        UUID other = UUID.randomUUID();
        // Two Workspaces, so only the request's bound Workspace can be chosen.
        var holder = new ThreadLocalTenantContext(Set.of(workspace, other)::contains);
        var tenants = new FixedWorkerTenantService(Set.of(workspace, other), Set.of(), holder);
        var queue = new TenantJobServiceImpl(tenants, new JobRequestScheduler(storage), handler);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        try {
            assertThatThrownBy(() -> queue.enqueue("test-record", recordId)).isInstanceOf(IllegalStateException.class);

            UUID jobId = holder.runIn(workspace, () -> queue.enqueueFromRequest("test-record", recordId));

            var request =
                    (TenantJobRequest) storage.getJobById(jobId).getJobDetails().getJobParameterValues()[0];
            assertThat(request.workspaceId()).isEqualTo(workspace);
            assertThat(tenants.currentWorkspaceId()).isEmpty();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
        var unbound = new TenantJobServiceImpl(
                new FixedWorkerTenantService(
                        Set.of(workspace, other), Set.of(), new ThreadLocalTenantContext(id -> true)),
                new JobRequestScheduler(storage),
                handler);
        assertThatThrownBy(() -> unbound.enqueueFromRequest("test-record", recordId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Enqueue requires a bound workspace");
        assertThat(storage.getJobStats().getTotal()).isEqualTo(1);

        // One Active Workspace and nothing bound: the job is queued for it, bound only while enqueuing.
        var single =
                new FixedWorkerTenantService(Set.of(workspace), Set.of(), new ThreadLocalTenantContext(id -> true));
        UUID singleJobId = new TenantJobServiceImpl(single, new JobRequestScheduler(storage), handler)
                .enqueueFromRequest("test-record", recordId);
        var singleRequest = (TenantJobRequest)
                storage.getJobById(singleJobId).getJobDetails().getJobParameterValues()[0];
        assertThat(singleRequest.workspaceId()).isEqualTo(workspace);
        assertThat(single.currentWorkspaceId()).isEmpty();
        assertThat(storage.getJobStats().getTotal()).isEqualTo(2);
    }

    @Test
    void enqueueFromRequestQueuesNoJobForASuspendedBoundWorkspace_BUG_324() {
        storage.setJobMapper(mapper);
        UUID suspended = UUID.randomUUID();
        var holder = new ThreadLocalTenantContext(Set.of(workspace, suspended)::contains);
        var tenants = new FixedWorkerTenantService(Set.of(workspace), Set.of(suspended), holder);
        var queue = new TenantJobServiceImpl(tenants, new JobRequestScheduler(storage), handler);
        holder.runIn(suspended, () -> assertThatThrownBy(() -> queue.enqueueFromRequest("test-record", recordId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Enqueue requires an active workspace"));
        assertThat(storage.getJobStats().getTotal())
                .as("the worker would refuse a Suspended Workspace's job")
                .isZero();
    }

    @Test
    void enqueueFromRequestQueuesNoJobForAnUnlistedBoundWorkspace_BUG_324() {
        storage.setJobMapper(mapper);
        UUID unlisted = UUID.randomUUID();
        // The holder knows the id, so it binds, but the mock lists do not name it.
        var holder = new ThreadLocalTenantContext(Set.of(workspace, unlisted)::contains);
        var tenants = new FixedWorkerTenantService(Set.of(workspace), Set.of(), holder);
        var queue = new TenantJobServiceImpl(tenants, new JobRequestScheduler(storage), handler);
        holder.runIn(unlisted, () -> assertThatThrownBy(() -> queue.enqueueFromRequest("test-record", recordId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Enqueue requires an active workspace"));
        assertThat(storage.getJobStats().getTotal())
                .as("an unlisted Workspace is never queued")
                .isZero();
    }

    @Test
    void rejectsMalformedPersistedJobs_AC_002_15() {
        for (TenantJobRequest request : List.of(
                new TenantJobRequest(null, "test-record", recordId),
                new TenantJobRequest(workspace, "unknown", recordId),
                new TenantJobRequest(workspace, "test-record", null))) {
            assertThatThrownBy(() -> handler.run(request)).isInstanceOf(RuntimeException.class);
        }
        assertThat(calls).hasValue(0);
        assertThat(context.currentWorkspaceId()).isEmpty();
    }

    @Test
    void rechecksWorkspaceStatusAndPreservesFailureForRetry_AC_002_10() {
        WorkerTenantService platform = mock(WorkerTenantService.class);
        when(platform.currentWorkspaceId()).thenAnswer(ignored -> context.currentWorkspaceId());
        when(platform.isWorkspaceActive(workspace)).thenReturn(true, false);
        org.mockito.Mockito.doAnswer(call -> {
                    context.runIn(call.getArgument(0), call.getArgument(1));
                    return null;
                })
                .when(platform)
                .runIn(org.mockito.ArgumentMatchers.eq(workspace), org.mockito.ArgumentMatchers.any());
        var original = new IllegalArgumentException("business failure");
        AtomicInteger attempts = new AtomicInteger();
        TenantJobHandler failing = new TenantJobHandler() {
            public String handlerType() {
                return "fails";
            }

            public void execute(UUID id) {
                attempts.incrementAndGet();
                throw original;
            }
        };
        var dispatcher = new TenantJobRequestHandler(new TenantExecutionServiceImpl(platform), List.of(failing));
        var request = new TenantJobRequest(workspace, "fails", recordId);
        assertThatThrownBy(() -> dispatcher.run(request)).isSameAs(original);
        assertThat(context.currentWorkspaceId()).isEmpty();
        assertThatThrownBy(() -> dispatcher.run(request)).isInstanceOf(IllegalStateException.class);
        assertThat(attempts).hasValue(1);
    }

    @Test
    void rejectsDuplicateNullAndBlankHandlerTypes() {
        var execution = new TenantExecutionServiceImpl(context);
        assertThatThrownBy(() -> new TenantJobRequestHandler(execution, List.of(businessHandler, businessHandler)))
                .isInstanceOf(IllegalArgumentException.class);
        for (String type : java.util.Arrays.asList(null, " ")) {
            var typed = new TenantJobHandler() {
                public String handlerType() {
                    return type;
                }

                public void execute(UUID id) {}
            };
            assertThatThrownBy(() -> new TenantJobRequestHandler(execution, List.of(typed)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
