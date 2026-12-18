package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;

@WithTSolveUser(roles = Role.ADMIN)
class MetricsLabelPolicyIT extends AbstractMetricsIT {

    private static final Set<String> ALLOWED_TAG_KEYS =
            Set.of("workspace", "status", "sync", "method", "uri", "outcome", "exception", "error");
    private static final Set<String> ALLOWED_SYNC_VALUES = Set.of("users", "projects");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final Pattern UUID_PATTERN =
            Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    @Autowired
    private MeterRegistry registry;

    @Test
    @DisplayName(
            "AC-016.7 every http.server.requests and tsolve.* meter carries only allowed labels and no personal data")
    void carriesOnlyAllowedLabelsAndNoPersonalData_AC_016_7() throws Exception {
        mvc.perform(get("/api/v1/users/" + UUID.randomUUID()).header("Host", HOST_A));
        mvc.perform(get("/api/v1/users").param("email", "jane@example.com").header("Host", HOST_A));
        mvc.perform(get("/api/v1/nonexistent/" + UUID.randomUUID()).header("Host", HOST_A));
        mvc.perform(get("/api/v1/users").header("Host", "zz9." + DOMAIN));
        mvc.perform(get("/actuator/health"));

        List<Meter> meters = registry.getMeters().stream()
                .filter(meter -> {
                    String name = meter.getId().getName();
                    return name.startsWith("http.server.requests") || name.startsWith("tsolve.");
                })
                .toList();

        assertThat(meters).isNotEmpty();

        for (Meter meter : meters) {
            String meterName = meter.getId().getName();
            assertThat(meter.getId().getTag("workspace"))
                    .as("meter %s must carry workspace tag", meterName)
                    .isNotNull();

            for (Tag tag : meter.getId().getTags()) {
                assertThat(ALLOWED_TAG_KEYS)
                        .as("meter %s has disallowed tag key %s", meterName, tag.getKey())
                        .contains(tag.getKey());
                if ("sync".equals(tag.getKey())) {
                    assertThat(ALLOWED_SYNC_VALUES)
                            .as("meter %s has disallowed sync value %s", meterName, tag.getValue())
                            .contains(tag.getValue());
                }
                assertThat(EMAIL_PATTERN.matcher(tag.getValue()).find())
                        .as("meter %s tag %s=%s must not contain an email", meterName, tag.getKey(), tag.getValue())
                        .isFalse();
                assertThat(UUID_PATTERN.matcher(tag.getValue()).find())
                        .as("meter %s tag %s=%s must not contain a UUID", meterName, tag.getKey(), tag.getValue())
                        .isFalse();
            }
        }
    }
}
