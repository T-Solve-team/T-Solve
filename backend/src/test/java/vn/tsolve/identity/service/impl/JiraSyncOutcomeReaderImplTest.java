package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.dto.JiraSyncOutcomes;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.signin.port.TenantScope;

class JiraSyncOutcomeReaderImplTest {

    @Test
    void readsLatestSucceededAndFailedTimestampsInsideWorkspaceScope() {
        UUID workspaceId = UUID.randomUUID();
        Instant succeededAt = Instant.parse("2026-12-10T09:00:00Z");
        JiraSyncRunRepository runs = mock(JiraSyncRunRepository.class);
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.of(succeededAt));
        when(runs.findLatestFinishedAt(Status.FAILED)).thenReturn(Optional.empty());
        TenantScope scope = new TenantScope() {
            @Override
            public UUID currentWorkspaceId() {
                return workspaceId;
            }

            @Override
            public <T> T runIn(UUID id, Supplier<T> work) {
                assertThat(id).isEqualTo(workspaceId);
                return work.get();
            }
        };

        JiraSyncOutcomes outcomes = new JiraSyncOutcomeReaderImpl(scope, runs).latestOutcomes(workspaceId);

        assertThat(outcomes).isEqualTo(new JiraSyncOutcomes(succeededAt, null));
    }
}
