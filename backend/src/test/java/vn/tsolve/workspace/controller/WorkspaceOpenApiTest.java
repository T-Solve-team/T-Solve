package vn.tsolve.workspace.controller;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.workspace.dto.WorkspaceInfoResponse;
import vn.tsolve.workspace.dto.WorkspaceSetupRequest;
import vn.tsolve.workspace.dto.WorkspaceUpdateRequest;

class WorkspaceOpenApiTest {

    static Stream<Arguments> contractSchemas() {
        return Stream.of(
                Arguments.of(
                        WorkspaceUpdateRequest.class,
                        "WorkspaceUpdateRequest",
                        List.of("companyName", "workingHours"),
                        List.of("companyName"),
                        Map.of("companyName", 100),
                        "update",
                        new Class<?>[] {String.class},
                        "updateWorkspace"),
                Arguments.of(
                        WorkspaceSetupRequest.class,
                        "WorkspaceSetupRequest",
                        List.of("companyName", "jiraSiteUrl", "workingHours"),
                        List.of("companyName", "jiraSiteUrl"),
                        Map.of("companyName", 100, "jiraSiteUrl", 200),
                        "setup",
                        new Class<?>[] {String.class},
                        "setupWorkspace"),
                Arguments.of(
                        WorkspaceInfoResponse.class,
                        "WorkspaceInfo",
                        List.of(
                                "companyName",
                                "jiraSiteUrl",
                                "jiraAppConnected",
                                "jiraAppTokenReceivedAt",
                                "jiraAppVersion",
                                "jiraAppUpdateAvailable",
                                "jiraAppInstallUrl",
                                "workingHours"),
                        List.of(
                                "companyName",
                                "jiraSiteUrl",
                                "jiraAppConnected",
                                "jiraAppTokenReceivedAt",
                                "jiraAppVersion",
                                "jiraAppUpdateAvailable",
                                "jiraAppInstallUrl",
                                "workingHours"),
                        Map.of(),
                        "get",
                        new Class<?>[0],
                        "getWorkspace"));
    }

    @ParameterizedTest
    @MethodSource("contractSchemas")
    @DisplayName(
            "AC-005.1 AC-006.2 AC-006.6 AC-007.1 AC-016.1 OpenAPI describes setup, update and workspace info schemas"
                    + " and operationIds")
    void describesWorkspaceContract(
            Class<?> type,
            String schemaName,
            List<String> properties,
            List<String> required,
            Map<String, Integer> maxLengths,
            String methodName,
            Class<?>[] paramTypes,
            String expectedOperationId)
            throws Exception {
        Schema<?> schema = ModelConverters.getInstance().read(type).get(schemaName);
        assertThat(schema.getProperties()).containsOnlyKeys(properties.toArray(String[]::new));
        assertThat(schema.getRequired()).containsExactlyInAnyOrderElementsOf(required);
        maxLengths.forEach((field, max) ->
                assertThat(schema.getProperties().get(field).getMaxLength()).isEqualTo(max));
        assertThat(WorkspaceController.class
                        .getMethod(methodName, paramTypes)
                        .getAnnotation(Operation.class)
                        .operationId())
                .isEqualTo(expectedOperationId);
    }
}
