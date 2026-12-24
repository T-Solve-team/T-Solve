package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.CategoryMapping;
import vn.tsolve.identity.service.JiraMappingService;

class ProjectCategoryDepartmentsImplTest {

    @Test
    void resolvesMappedCategoryDepartmentAndReturnsEmptyForUnknownCategory() {
        UUID departmentId = UUID.randomUUID();
        JiraMappingService mapping = mock(JiraMappingService.class);
        when(mapping.getEffectiveMapping())
                .thenReturn(new JiraMappingResponse(
                        List.of(),
                        List.of(),
                        List.of(new CategoryMapping(
                                "cat-1", "Support", new DepartmentRefResponse(departmentId, "Support")))));
        var service = new ProjectCategoryDepartmentsImpl(mapping);

        assertThat(service.departmentOf("cat-1")).contains(departmentId);
        assertThat(service.departmentOf("cat-unknown")).isEmpty();
    }
}
