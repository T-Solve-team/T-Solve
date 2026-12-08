package vn.tsolve.identity.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.identity.dto.DirectoryAccount;

public interface AccountDirectory {
    /** Looks up an Account in the bound Workspace, including Deactivated Accounts. */
    Optional<DirectoryAccount> findById(UUID accountId);
}
