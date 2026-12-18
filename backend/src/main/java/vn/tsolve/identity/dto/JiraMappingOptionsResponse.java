package vn.tsolve.identity.dto;

import java.util.List;

public record JiraMappingOptionsResponse(
        List<Option> projectRoles,
        List<Option> groups,
        List<Option> categories,
        List<DepartmentRefResponse> departments) {
    public record Option(String id, String name) {}
}
