package vn.tsolve.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public record JiraMappingOptionsResponse(
        List<Option> projectRoles,
        List<Option> groups,
        List<Option> categories,
        List<DepartmentRefResponse> departments) {
    public record Option(
            String id,
            String name,
            @JsonInclude(JsonInclude.Include.NON_NULL) String projectKey) {
        public Option(String id, String name) {
            this(id, name, null);
        }
    }
}
