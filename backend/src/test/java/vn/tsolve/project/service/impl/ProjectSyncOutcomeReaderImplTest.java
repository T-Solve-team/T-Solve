package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.project.dto.ProjectSyncOutcomes;
import vn.tsolve.project.repository.ProjectSyncOutcomeRepository;

@ExtendWith(MockitoExtension.class)
class ProjectSyncOutcomeReaderImplTest {
    private static final UUID WORKSPACE = new UUID(576, 10);

    @Mock
    private TenantContext tenantContext;

    @Mock
    private ProjectSyncOutcomeRepository outcomes;

    @Test
    void readsLatestOutcomesInsideWorkspaceTenantContext_AC_015_9() {
        ProjectSyncOutcomes expected =
                new ProjectSyncOutcomes(Instant.parse("2026-12-14T08:00:00Z"), Instant.parse("2026-12-14T09:00:00Z"));
        doAnswer(invocation -> {
                    Supplier<ProjectSyncOutcomes> action = invocation.getArgument(1);
                    return action.get();
                })
                .when(tenantContext)
                .runIn(eq(WORKSPACE), ArgumentMatchers.<Supplier<ProjectSyncOutcomes>>any());
        given(outcomes.find()).willReturn(expected);

        ProjectSyncOutcomeReaderImpl reader = new ProjectSyncOutcomeReaderImpl(tenantContext, outcomes);

        assertThat(reader.latestOutcomes(WORKSPACE)).isEqualTo(expected);
        verify(outcomes).find();
    }
}
