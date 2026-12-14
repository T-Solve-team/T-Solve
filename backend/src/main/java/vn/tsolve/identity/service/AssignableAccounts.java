package vn.tsolve.identity.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.identity.dto.DirectoryAccount;

/** Active Accounts holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER in the bound Workspace (AC-015.8). */
public interface AssignableAccounts {

    /** At most {@code limit} such Accounts whose full name or email contains {@code q}, ignoring case, by full name. */
    List<DirectoryAccount> search(String q, int limit);

    /** True exactly when the Account is such an Account. */
    boolean isAssignable(UUID accountId);
}
