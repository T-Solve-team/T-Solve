package vn.tsolve.console.service;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import vn.tsolve.console.dto.AuditEntryResponse;
import vn.tsolve.console.dto.OperatorAuditRecord;

/** The Operator Audit of the Platform Console (STORY-010). */
public interface OperatorAuditService {

    /** The page size of the list, and its largest allowed value (AC-010.4, AC-010.7). */
    int PAGE_SIZE = 50;

    /**
     * Appends one entry in the caller's catalog transaction, so that it commits or rolls back with the action's state
     * change (AC-010.1). Call it only for an action that took effect (AC-010.3).
     */
    void record(OperatorAuditRecord entry);

    /**
     * Entries newest first, filtered by action, actor, Workspace or Sign-up (not both) and time range [from, to).
     *
     * @throws vn.tsolve.common.exception.FieldMessageCodeException 400 on the field: a range that ends before it
     *     starts, a page size above 50 or below 1, a negative page, or both a Workspace and a Sign-up (AC-010.7)
     */
    Page<AuditEntryResponse> list(
            String action, String actor, UUID workspaceId, UUID signupId, Instant from, Instant to, int page, int size);
}
