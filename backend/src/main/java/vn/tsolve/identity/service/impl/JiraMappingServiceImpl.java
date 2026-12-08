package vn.tsolve.identity.service.impl;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.CategoryMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.ReplaceJiraMappingRequest;
import vn.tsolve.identity.repository.JiraMappingRepository;
import vn.tsolve.identity.service.JiraDirectoryReader;
import vn.tsolve.identity.service.JiraMappingService;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class JiraMappingServiceImpl implements JiraMappingService {
    private final TenantScope scope;
    private final JiraMappingRepository repository;
    private final AuditService audit;
    private final JiraDirectoryReader directory;

    public JiraMappingServiceImpl(
            TenantScope scope, JiraMappingRepository repository, AuditService audit, JiraDirectoryReader directory) {
        this.scope = scope;
        this.repository = repository;
        this.audit = audit;
        this.directory = directory;
    }

    @Override
    @Transactional(readOnly = true)
    public JiraMappingResponse getMapping() {
        scope.currentWorkspaceId();
        return repository.read(false);
    }

    @Override
    public JiraMappingOptionsResponse getOptions() {
        scope.currentWorkspaceId();
        var options = directory.readOptions();
        return new JiraMappingOptionsResponse(
                options.projectRoles(), options.groups(), options.categories(), repository.findActiveDepartments());
    }

    @Override
    @Transactional(readOnly = true)
    public JiraMappingResponse getEffectiveMapping() {
        scope.currentWorkspaceId();
        return repository.read(true);
    }

    @Override
    @Transactional
    public JiraMappingResponse replaceMapping(ReplaceJiraMappingRequest request) {
        UUID workspaceId = scope.currentWorkspaceId();
        repository.lockReplacement();
        JiraMappingResponse replacement = resolveDepartments(request.mapping());
        JiraMappingResponse before = repository.read(false);
        if (sameMapping(before, replacement)) {
            return before;
        }
        repository.replace(replacement);
        JiraMappingResponse after = repository.read(false);
        audit.record(AuditAction.ROLE_CHANGE, "JIRA_MAPPING", workspaceId, Map.of("before", before, "after", after));
        return after;
    }

    private JiraMappingResponse resolveDepartments(JiraMappingResponse mapping) {
        Set<UUID> ids = new HashSet<>();
        mapping.groups().forEach(row -> ids.add(row.department().departmentId()));
        mapping.categories().forEach(row -> ids.add(row.department().departmentId()));
        var departments = repository.lockActiveDepartments(ids);
        if (departments.size() != ids.size()) {
            throw ReplaceJiraMappingRequest.invalidMapping();
        }
        return new JiraMappingResponse(
                mapping.projectRoles(),
                mapping.groups().stream()
                        .map(row -> new GroupMapping(
                                row.jiraGroupId(),
                                row.jiraGroupName(),
                                departments.get(row.department().departmentId())))
                        .toList(),
                mapping.categories().stream()
                        .map(row -> new CategoryMapping(
                                row.jiraCategoryId(),
                                row.jiraCategoryName(),
                                departments.get(row.department().departmentId())))
                        .toList());
    }

    private static boolean sameMapping(JiraMappingResponse left, JiraMappingResponse right) {
        return Set.copyOf(left.projectRoles()).equals(Set.copyOf(right.projectRoles()))
                && Set.copyOf(left.groups()).equals(Set.copyOf(right.groups()))
                && Set.copyOf(left.categories()).equals(Set.copyOf(right.categories()));
    }
}
