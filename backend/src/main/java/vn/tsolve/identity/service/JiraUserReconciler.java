package vn.tsolve.identity.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;

public interface JiraUserReconciler {
    /**
     * Applies a complete snapshot in the bound Workspace. The run coordinator can join this write transaction
     * to record success and must record FAILED separately if reconciliation throws.
     */
    Result reconcile(JiraUserSnapshot snapshot);

    /** Uses the run coordinator's ID as the origin of new hand-overs. */
    Result reconcile(UUID runId, JiraUserSnapshot snapshot);

    record Result(
            int created,
            int updated,
            int deactivated,
            int reactivated,
            List<SkippedUser> skipped,
            List<String> warnings) {
        public Result {
            skipped = List.copyOf(skipped);
            warnings = List.copyOf(warnings);
        }
    }
}
