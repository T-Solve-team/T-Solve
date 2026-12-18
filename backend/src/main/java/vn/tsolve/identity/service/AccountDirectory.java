package vn.tsolve.identity.service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import vn.tsolve.identity.dto.DirectoryAccount;

public interface AccountDirectory {
    /** Looks up an Account in the bound Workspace, including Deactivated Accounts. */
    Optional<DirectoryAccount> findById(UUID accountId);

    /** Looks up Accounts by id in the bound Workspace, including Deactivated Accounts. */
    default Map<UUID, DirectoryAccount> findByIds(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, DirectoryAccount> found = new LinkedHashMap<>();
        for (UUID id : ids) {
            if (id != null && !found.containsKey(id)) {
                findById(id).ifPresent(account -> found.put(id, account));
            }
        }
        return Map.copyOf(found);
    }
}
