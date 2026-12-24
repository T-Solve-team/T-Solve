package vn.tsolve.identity.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.identity.dto.JiraMappingResponse.CategoryMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;

class ReplaceJiraMappingRequestTest {
    private static final UUID SUPPORT_ID = UUID.fromString("00000000-0000-4000-8000-000000000021");
    private static final UUID OPS_ID = UUID.fromString("00000000-0000-4000-8000-000000000022");
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesValidMappingWithRolesGroupsAndCategories() {
        String json = """
                {
                  "projectRoles": [
                    {"jiraRoleId": "10001", "jiraRoleName": "Managers", "projectRole": "PROJECT_MANAGER"},
                    {"jiraRoleId": "10002", "jiraRoleName": "Resolvers", "projectRole": "RESOLVER"}
                  ],
                  "groups": [
                    {"jiraGroupId": "g-1", "jiraGroupName": "Support",
                     "department": {"departmentId": "00000000-0000-4000-8000-000000000021", "name": "Support"}}
                  ],
                  "categories": [
                    {"jiraCategoryId": "c-1", "jiraCategoryName": "Ops",
                     "department": {"departmentId": "00000000-0000-4000-8000-000000000022", "name": "Operations"}}
                  ]
                }
                """;

        ReplaceJiraMappingRequest parsed = ReplaceJiraMappingRequest.parse(json, mapper);

        assertThat(parsed.mapping().projectRoles())
                .containsExactly(
                        new ProjectRoleMapping("10001", "Managers", ProjectRole.PROJECT_MANAGER),
                        new ProjectRoleMapping("10002", "Resolvers", ProjectRole.RESOLVER));
        assertThat(parsed.mapping().groups())
                .containsExactly(new GroupMapping("g-1", "Support", new DepartmentRefResponse(SUPPORT_ID, "Support")));
        assertThat(parsed.mapping().categories())
                .containsExactly(new CategoryMapping("c-1", "Ops", new DepartmentRefResponse(OPS_ID, "Operations")));
    }

    static Stream<String> invalidPayloads() {
        String dept = "\"department\":{\"departmentId\":\"" + SUPPORT_ID + "\",\"name\":\"Support\"}";
        return Stream.of(
                null,
                "{",
                "[]",
                "{\"projectRoles\":[],\"groups\":[],\"categories\":[]} {}",
                "{\"projectRoles\":{},\"groups\":[],\"categories\":[]}",
                "{\"projectRoles\":[],\"groups\":null,\"categories\":[]}",
                "{\"projectRoles\":[],\"groups\":[],\"categories\":\"bad\"}",
                "{\"projectRoles\":[{\"jiraRoleId\":\"1\",\"jiraRoleName\":\"A\",\"projectRole\":\"RESOLVER\"},"
                        + "{\"jiraRoleId\":\"1\",\"jiraRoleName\":\"B\",\"projectRole\":\"PROJECT_MANAGER\"}],"
                        + "\"groups\":[],\"categories\":[]}",
                "{\"projectRoles\":[{\"jiraRoleId\":1,\"jiraRoleName\":\"A\",\"projectRole\":\"RESOLVER\"}],"
                        + "\"groups\":[],\"categories\":[]}",
                "{\"projectRoles\":[{\"jiraRoleId\":\"1\",\"jiraRoleName\":\"A\",\"projectRole\":\"UNKNOWN\"}],"
                        + "\"groups\":[],\"categories\":[]}",
                "{\"projectRoles\":[],\"groups\":[{\"jiraGroupId\":\"g1\",\"jiraGroupName\":\"G\","
                        + "\"department\":{\"departmentId\":\"not-a-uuid\",\"name\":\"S\"}}],\"categories\":[]}",
                "{\"projectRoles\":[],\"groups\":[{\"jiraGroupId\":\"g1\",\"jiraGroupName\":\"G\","
                        + "\"department\":{\"departmentId\":\"1-2-3-4-5\",\"name\":\"S\"}}],\"categories\":[]}",
                "{\"projectRoles\":[],\"groups\":[{\"jiraGroupId\":\"g1\",\"jiraGroupName\":\"G\"," + dept + "},"
                        + "{\"jiraGroupId\":\"g1\",\"jiraGroupName\":\"H\"," + dept + "}],\"categories\":[]}",
                "{\"projectRoles\":[],\"groups\":[],\"categories\":[{\"jiraCategoryId\":\"c1\","
                        + "\"jiraCategoryName\":\"C\",\"department\":{\"departmentId\":\"" + SUPPORT_ID
                        + "\",\"name\":42}}]}");
    }

    @ParameterizedTest
    @MethodSource("invalidPayloads")
    void rejectsMalformedOrDuplicateMapping(String payload) {
        assertThatThrownBy(() -> ReplaceJiraMappingRequest.parse(payload, mapper))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(error.getCode()).isEqualTo("MSG01");
                    assertThat(error.getParams()).isEqualTo(Map.of("field_name", "Jira mapping"));
                    assertThat(error.getField()).isNull();
                });
    }
}
