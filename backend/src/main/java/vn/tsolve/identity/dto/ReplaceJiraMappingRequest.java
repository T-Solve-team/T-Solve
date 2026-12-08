package vn.tsolve.identity.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.identity.dto.JiraMappingResponse.CategoryMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;

public record ReplaceJiraMappingRequest(JiraMappingResponse mapping) {
    public static ReplaceJiraMappingRequest parse(String json, ObjectMapper mapper) {
        if (json == null) {
            throw invalidMapping();
        }
        try {
            JsonNode body = mapper.reader()
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(json);
            if (!body.isObject()) {
                throw invalidMapping();
            }
            return new ReplaceJiraMappingRequest(new JiraMappingResponse(
                    rows(
                            body.path("projectRoles"),
                            "jiraRoleId",
                            row -> new ProjectRoleMapping(
                                    text(row, "jiraRoleId"),
                                    text(row, "jiraRoleName"),
                                    ProjectRole.valueOf(text(row, "projectRole")))),
                    rows(
                            body.path("groups"),
                            "jiraGroupId",
                            row -> new GroupMapping(
                                    text(row, "jiraGroupId"), text(row, "jiraGroupName"), department(row))),
                    rows(
                            body.path("categories"),
                            "jiraCategoryId",
                            row -> new CategoryMapping(
                                    text(row, "jiraCategoryId"), text(row, "jiraCategoryName"), department(row)))));
        } catch (JsonProcessingException | IllegalArgumentException invalid) {
            throw invalidMapping();
        }
    }

    private static <T> List<T> rows(JsonNode list, String idField, Function<JsonNode, T> read) {
        if (!list.isArray()) {
            throw invalidMapping();
        }
        var ids = new HashSet<String>();
        var rows = new ArrayList<T>();
        for (JsonNode row : list) {
            if (!ids.add(text(row, idField))) {
                throw invalidMapping();
            }
            rows.add(read.apply(row));
        }
        return rows;
    }

    private static DepartmentRefResponse department(JsonNode row) {
        JsonNode ref = row.path("department");
        String id = text(ref, "departmentId");
        UUID departmentId = UUID.fromString(id);
        if (!departmentId.toString().equalsIgnoreCase(id)) {
            throw invalidMapping();
        }
        return new DepartmentRefResponse(departmentId, text(ref, "name"));
    }

    private static String text(JsonNode row, String field) {
        JsonNode value = row.path(field);
        if (!value.isTextual()) {
            throw invalidMapping();
        }
        return value.textValue();
    }

    public static FieldMessageCodeException invalidMapping() {
        return new FieldMessageCodeException(
                HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "Jira mapping"), null);
    }
}
