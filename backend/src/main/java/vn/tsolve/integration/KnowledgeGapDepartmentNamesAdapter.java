package vn.tsolve.integration;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.DepartmentNames;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;

/**
 * Bridges knowledge-gap's {@link GapDepartmentNames} port (AC-003.1; OD5-A, OD8-A) to identity's
 * {@link DepartmentNames} read (identity AC-015.11), keeping the identity module independent of knowledge-gap.
 */
@Component
public class KnowledgeGapDepartmentNamesAdapter implements GapDepartmentNames {

    private final DepartmentNames departmentNames;

    public KnowledgeGapDepartmentNamesAdapter(DepartmentNames departmentNames) {
        this.departmentNames = departmentNames;
    }

    @Override
    public Map<UUID, String> names(Set<UUID> departmentIds) {
        return departmentNames.names(departmentIds);
    }
}
