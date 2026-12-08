package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.dto.JiraSyncOutcomes;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraSyncOutcomeReader;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class JiraSyncOutcomeReaderImpl implements JiraSyncOutcomeReader {

    private final TenantScope tenantScope;
    private final JiraSyncRunRepository runs;

    public JiraSyncOutcomeReaderImpl(TenantScope tenantScope, JiraSyncRunRepository runs) {
        this.tenantScope = tenantScope;
        this.runs = runs;
    }

    @Override
    public JiraSyncOutcomes latestOutcomes(UUID workspaceId) {
        return tenantScope.runIn(
                workspaceId,
                () -> new JiraSyncOutcomes(
                        runs.findLatestFinishedAt(Status.SUCCEEDED).orElse(null),
                        runs.findLatestFinishedAt(Status.FAILED).orElse(null)));
    }
}
