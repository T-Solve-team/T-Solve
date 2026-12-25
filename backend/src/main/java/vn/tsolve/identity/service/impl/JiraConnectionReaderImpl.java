package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraConnectionReader;
import vn.tsolve.identity.service.JiraDirectoryCredentials;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class JiraConnectionReaderImpl implements JiraConnectionReader {

    private final TenantScope tenantScope;
    private final JiraDirectoryCredentials credentials;
    private final JiraSyncRunRepository runs;

    public JiraConnectionReaderImpl(
            TenantScope tenantScope, JiraDirectoryCredentials credentials, JiraSyncRunRepository runs) {
        this.tenantScope = tenantScope;
        this.credentials = credentials;
        this.runs = runs;
    }

    @Override
    public boolean isConnected(UUID workspaceId) {
        return tenantScope.runIn(workspaceId, () -> {
            // Both are always read, so a failed read throws even when the other says connected (AC-013.27).
            boolean tokenHeld = credentials.current().isPresent();
            boolean synced = runs.findLatestFinishedAt(Status.SUCCEEDED).isPresent();
            return tokenHeld || synced;
        });
    }
}
