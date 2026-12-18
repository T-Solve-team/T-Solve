package vn.tsolve.identity.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.identity.repository.JiraUserSyncRepository.AccountState;

public interface ProjectHandoverService {
    /** Stages hand-overs in the reconciliation transaction and schedules delivery after its commit. */
    void stage(UUID runId, List<AccountState> before, List<AccountState> after);
}
