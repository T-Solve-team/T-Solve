package vn.tsolve.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.JiraAppSecurityConfig;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.config.TenantFilterConfig;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

@WebMvcTest(
        controllers = JiraAppWorkspaceGuardTest.Probe.class,
        properties = "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.example.test")
@Import({
    JiraAppSecurityConfig.class,
    SecurityConfig.class,
    TenantFilterConfig.class,
    JiraAppWorkspaceGuardTest.Probe.class
})
class JiraAppWorkspaceGuardTest {

    private static final String PANEL = "/api/v1/jira-app/issues/ABC-1/panel";
    private static final String EVENT = "/api/v1/jira-app/events/issue-created";
    private static final String CLOUD = "verified-site";
    private static final String HOST = "api.example.test";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JwtDecoder fitJwtDecoder;

    @MockBean
    private WorkspaceCatalog catalog;

    @MockBean
    private ThreadLocalTenantContext holder;

    @Test
    void refusesSuspendedUserBeforeTheHandler_AC_006_4_BUG_546() throws Exception {
        linked(WorkspaceStatus.SUSPENDED);

        mvc.perform(panel())
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG150"))
                .andExpect(result -> assertThat(result.getHandler()).isNull());
    }

    @Test
    void refusesSuspendedEventBeforeRecordingOrQueueing_AC_006_5_BUG_546() throws Exception {
        linked(WorkspaceStatus.SUSPENDED);

        mvc.perform(event().header("X-Cloud-Id", "other").param("cloudId", "other"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG150"))
                .andExpect(result -> assertThat(result.getHandler()).isNull());
        verify(catalog).findByCloudId(CLOUD);
    }

    @Test
    void letsTheActiveHandlerBindItsWorkspace_AC_006_4() throws Exception {
        linked(WorkspaceStatus.ACTIVE);

        mvc.perform(panel()).andExpect(status().isOk()).andExpect(content().string(CLOUD));
        verify(catalog).findByCloudId(CLOUD);
        verifyNoInteractions(holder);
    }

    @Test
    void leavesUnlinkedEventsToTheHandler_AC_006_5() throws Exception {
        when(catalog.findByCloudId(CLOUD)).thenReturn(Optional.empty());

        mvc.perform(event()).andExpect(status().isAccepted());
        verify(catalog).findByCloudId(CLOUD);
    }

    @Test
    void missingFitStillGets401WithoutALookup_AC_006_4() throws Exception {
        mvc.perform(get(PANEL).servletPath(PANEL).header("Host", HOST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(catalog);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void lookupFailureStopsTheEventAndLogsOnlyTheExceptionType_AC_006_5(CapturedOutput output) throws Exception {
        when(catalog.findByCloudId(CLOUD)).thenThrow(new IllegalStateException("private-registry-url"));

        mvc.perform(event())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(result -> assertThat(result.getHandler()).isNull());
        assertThat(output.getAll()).contains("IllegalStateException").doesNotContain("private-registry-url", CLOUD);
    }

    private void linked(WorkspaceStatus status) {
        when(catalog.findByCloudId(CLOUD))
                .thenReturn(Optional.of(new WorkspaceSummary(
                        UUID.randomUUID(),
                        "acme",
                        "Acme",
                        status,
                        "acme.example",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(CLOUD))));
    }

    private MockHttpServletRequestBuilder panel() {
        when(fitJwtDecoder.decode("user-fit"))
                .thenReturn(fit("user-fit").claim("principal", "account").build());
        return get(PANEL).servletPath(PANEL).header("Host", HOST).header("Authorization", "Bearer user-fit");
    }

    private MockHttpServletRequestBuilder event() {
        when(fitJwtDecoder.decode("event-fit")).thenReturn(fit("event-fit").build());
        return post(EVENT).servletPath(EVENT).header("Host", HOST).header("Authorization", "Bearer event-fit");
    }

    private static Jwt.Builder fit(String token) {
        return Jwt.withTokenValue(token).header("alg", "RS256").claim("context", Map.of("cloudId", CLOUD));
    }

    @RestController
    static class Probe {
        @GetMapping(PANEL)
        String panel(@AuthenticationPrincipal JiraAppPrincipal caller) {
            return caller.cloudId();
        }

        @PostMapping(EVENT)
        @ResponseStatus(HttpStatus.ACCEPTED)
        void event() {}
    }
}
