package vn.tsolve.identity.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.common.session.lookup.DepartmentLookup;
import vn.tsolve.identity.repository.ScopeAccessRepository;

/** The Department of {@code GET /api/v1/me} (be-foundation AC-003.2); without it /me had none (BUG-576). */
@Service
public class DepartmentLookupImpl implements DepartmentLookup {
    private final ScopeAccessRepository repository;

    public DepartmentLookupImpl(ScopeAccessRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DepartmentRef> findDepartment(UUID userId) {
        return repository.managerDepartment(userId);
    }
}
