package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.WithTSolveUser;

@WithTSolveUser(roles = Role.ADMIN)
class HttpMetricsLabelIT extends AbstractMetricsIT {

    @Autowired
    private MeterRegistry registry;

    @Test
    @DisplayName("AC-016.3 counts each request under its Workspace with duration, status, and prometheus scrape")
    void countsEachRequestUnderItsWorkspace_AC_016_3() throws Exception {
        double beforeA = countFor("/api/v1/users", "a");
        double beforeB = countFor("/api/v1/users", "b");
        double beforeTimeA = totalTimeNanosFor("/api/v1/users", "a");

        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/v1/users").header("Host", HOST_A)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/users").header("Host", HOST_B)).andExpect(status().isOk());

        assertThat(countFor("/api/v1/users", "a") - beforeA).isEqualTo(3.0);
        assertThat(countFor("/api/v1/users", "b") - beforeB).isEqualTo(1.0);
        assertThat(totalTimeNanosFor("/api/v1/users", "a") - beforeTimeA).isGreaterThan(0.0);
        assertThat(registry.find("http.server.requests")
                        .tag("uri", "/api/v1/users")
                        .tag("workspace", "a")
                        .tag("status", "200")
                        .timers())
                .isNotEmpty();

        String prometheusBody = mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(prometheusBody).contains("http_server_requests_seconds_count{");
        assertThat(prometheusBody).contains("workspace=\"a\"");
    }

    @Test
    @DisplayName("AC-016.1 labels an /actuator/health call with workspace=_none")
    void labelsAHealthCallNone_AC_016_1() throws Exception {
        double before = countFor("/actuator/health", "_none");

        mvc.perform(get("/actuator/health")).andExpect(status().isOk());

        assertThat(countFor("/actuator/health", "_none") - before).isEqualTo(1.0);
    }

    @Test
    @DisplayName("edge 103 counts unknown sites under _none so scanners cannot create label values")
    void countsUnknownSitesUnderNone_edge_103() throws Exception {
        double before = totalCountForWorkspace("_none");

        for (int i = 1; i <= 5; i++) {
            mvc.perform(get("/api/v1/users").header("Host", "zz" + i + "." + DOMAIN))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("MSG151"));
        }

        assertThat(totalCountForWorkspace("_none") - before).isEqualTo(5.0);
        Set<String> workspaceValues = registry.find("http.server.requests").timers().stream()
                .map(timer -> timer.getId().getTag("workspace"))
                .collect(Collectors.toSet());
        assertThat(workspaceValues).isSubsetOf("a", "b", "_none");
    }

    @Test
    @DisplayName("edge 102 keeps the workspace label when the request throws an unhandled exception")
    void keepsTheLabelWhenTheRequestThrows_edge_102() throws Exception {
        double before = countFor("/api/v1/test-metrics-boom", "a");

        mvc.perform(get("/api/v1/test-metrics-boom").header("Host", HOST_A))
                .andExpect(status().isInternalServerError());

        var timers = registry.find("http.server.requests")
                .tag("uri", "/api/v1/test-metrics-boom")
                .tag("workspace", "a")
                .tag("status", "500")
                .tag("outcome", "SERVER_ERROR")
                .timers();
        assertThat(timers).isNotEmpty();
        assertThat(countFor("/api/v1/test-metrics-boom", "a") - before).isEqualTo(1.0);
    }

    @Test
    @DisplayName("BUG-431 AC-016.1 labels a Jira App event on api. with the Workspace its service binds")
    void labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1() throws Exception {
        // issue-created binds through TenantContext, as in production; app-token's TenantScope is replaced by
        // TwoTenantDatabases here, so it is proved in JiraAppTokenServiceImplTest. KAN is no T-Solve Project, so
        // nothing is stored (AC-003.8).
        String uri = "/api/v1/jira-app/events/issue-created";
        double beforeA = countFor(uri, "a");
        double beforeNone = countFor(uri, "_none");
        var caller = new JiraAppAuthentication(
                new JiraAppPrincipal(CLOUD_ID_A, null, "https://api.atlassian.com/ex/jira/" + CLOUD_ID_A),
                List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));

        mvc.perform(post(uri)
                        .header("Host", HOST_API)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"issue\":{\"key\":\"KAN-1\",\"fields\":{\"project\":{\"key\":\"KAN\"},"
                                + "\"labels\":[\"tsolve-asked\"]}}}")
                        .with(authentication(caller)))
                .andExpect(status().isAccepted());

        assertThat(Map.of("a", countFor(uri, "a") - beforeA, "_none", countFor(uri, "_none") - beforeNone))
                .isEqualTo(Map.of("a", 1.0, "_none", 0.0));
    }

    private double countFor(String uri, String workspace) {
        return registry.find("http.server.requests").tag("uri", uri).tag("workspace", workspace).timers().stream()
                .mapToLong(Timer::count)
                .sum();
    }

    private double totalTimeNanosFor(String uri, String workspace) {
        return registry.find("http.server.requests").tag("uri", uri).tag("workspace", workspace).timers().stream()
                .mapToDouble(timer -> timer.totalTime(TimeUnit.NANOSECONDS))
                .sum();
    }

    private double totalCountForWorkspace(String workspace) {
        return registry.find("http.server.requests").tag("workspace", workspace).timers().stream()
                .mapToLong(Timer::count)
                .sum();
    }
}
