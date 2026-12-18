package vn.tsolve.platform.tenantdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class TenantBootstrapCliTest {

    private static final String PASSWORD = "fake-bootstrap-owner-password";

    @ParameterizedTest(name = "edge 14 refuses {0}={1}, names it and prints no password")
    @MethodSource("badValues")
    void refusesMissingOrInvalidVariable_edge_14(String name, String value) {
        Map<String, String> env = validEnv();
        if (value == null) {
            env.remove(name);
        } else {
            env.put(name, value);
        }
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();

        int exit = TenantBootstrapCli.run(new String[0], env, print(out), print(err));

        assertThat(exit).isNotZero();
        assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
        assertThat(err.toString(StandardCharsets.UTF_8)).contains(name).doesNotContain(PASSWORD);
    }

    static Stream<Arguments> badValues() {
        List<Arguments> cases = new ArrayList<>();
        for (String name : validEnv().keySet().stream().sorted().toList()) {
            cases.add(Arguments.of(name, null));
            cases.add(Arguments.of(name, " "));
        }
        cases.add(Arguments.of("TSOLVE_DEMO_WORKSPACE_ID", "not-a-uuid"));
        cases.add(Arguments.of("DB_NAME", "a/b?c"));
        return cases.stream();
    }

    // Port 1 has no server, so a run that wrongly connects fails instead of passing.
    private static Map<String, String> validEnv() {
        Map<String, String> env = new HashMap<>();
        env.put("TENANT_DB_HOST", "127.0.0.1");
        env.put("TENANT_DB_PORT", "1");
        env.put("DB_NAME", "tsolve_t7d_unit");
        env.put("DB_USER", "tsolve_t7d_app");
        env.put("DB_MIGRATION_USER", "tsolve_t7d_owner");
        env.put("DB_MIGRATION_PASSWORD", PASSWORD);
        env.put("TSOLVE_DEMO_WORKSPACE_ID", "11111111-1111-4111-8111-111111111111");
        return env;
    }

    private static PrintStream print(ByteArrayOutputStream bytes) {
        return new PrintStream(bytes, true, StandardCharsets.UTF_8);
    }
}
