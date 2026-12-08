package vn.tsolve.identity.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.service.JiraMappingService;
import vn.tsolve.identity.service.ProjectCategoryDepartments;

@Service
public class ProjectCategoryDepartmentsImpl implements ProjectCategoryDepartments {
    private final JiraMappingService mapping;

    public ProjectCategoryDepartmentsImpl(JiraMappingService mapping) {
        this.mapping = mapping;
    }

    @Override
    public Optional<UUID> departmentOf(String jiraCategoryId) {
        return mapping.getEffectiveMapping().categories().stream()
                .filter(category -> category.jiraCategoryId().equals(jiraCategoryId))
                .map(category -> category.department().departmentId())
                .findFirst();
    }
}
