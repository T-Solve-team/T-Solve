package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.list;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;
import vn.tsolve.common.audit.AuditAction;

/** The Audit Log labels and filters only the actions listed in the contract. */
class AuditActionContractTest {

    @Test
    void contractListsEveryRecordedAction_AC_002_17_BUG_617() throws IOException {
        Path path = Path.of("../frontend/openapi/tsolve-api.yaml");
        Map<?, ?> contract = new Yaml().load(Files.readString(path, StandardCharsets.UTF_8));
        Map<?, ?> components = (Map<?, ?>) contract.get("components");
        Map<?, ?> schemas = (Map<?, ?>) components.get("schemas");
        Map<?, ?> action = (Map<?, ?>) schemas.get("AuditAction");
        var names = Arrays.stream(AuditAction.values()).map(AuditAction::name).toList();

        assertThat(action.get("enum")).asInstanceOf(list(String.class)).containsExactlyInAnyOrderElementsOf(names);
    }
}
