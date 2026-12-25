package vn.tsolve.platform;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/**
 * Shared context for Task 31 metrics ITs: reuses {@link TwoTenantDatabases} and the shared Redis container, enables
 * observability export, and provides Workspaces {@code a} and {@code b} plus a throwing test endpoint.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability
@Import({TwoTenantDatabases.class, SessionTestFixtures.Beans.class, AbstractMetricsIT.TestMetricsConfig.class})
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.tsolve.test",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
abstract class AbstractMetricsIT {

    static final String DOMAIN = "tsolve.test";
    static final String HOST_A = "a." + DOMAIN;
    static final String HOST_B = "b." + DOMAIN;
    static final String HOST_API = "api." + DOMAIN;
    /** The Jira site of Workspace {@code a}. */
    static final String CLOUD_ID_A = "0a0a0a0a-0000-4000-8000-00000000000a";

    @Autowired
    protected MockMvc mvc;

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        SessionTestFixtures.registerRedis(registry);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestMetricsConfig {

        private static final WorkspaceSummary WORKSPACE_A = new WorkspaceSummary(
                TwoTenantDatabases.ACME,
                "a",
                "Acme",
                WorkspaceStatus.ACTIVE,
                "a.example",
                Optional.empty(),
                Optional.empty(),
                Optional.empty());

        private static final WorkspaceSummary WORKSPACE_B = new WorkspaceSummary(
                TwoTenantDatabases.BETA,
                "b",
                "Beta",
                WorkspaceStatus.ACTIVE,
                "b.example",
                Optional.empty(),
                Optional.empty(),
                Optional.empty());

        @Bean
        WorkspaceCatalog testMetricsWorkspaceCatalog() {
            return new WorkspaceCatalog() {
                @Override
                public Optional<WorkspaceSummary> findById(UUID workspaceId) {
                    if (TwoTenantDatabases.ACME.equals(workspaceId)) {
                        return Optional.of(WORKSPACE_A);
                    }
                    if (TwoTenantDatabases.BETA.equals(workspaceId)) {
                        return Optional.of(WORKSPACE_B);
                    }
                    return Optional.empty();
                }

                @Override
                public Optional<WorkspaceSummary> findBySiteName(String siteName) {
                    if ("a".equals(siteName)) {
                        return Optional.of(WORKSPACE_A);
                    }
                    if ("b".equals(siteName)) {
                        return Optional.of(WORKSPACE_B);
                    }
                    return Optional.empty();
                }

                @Override
                public Optional<WorkspaceSummary> findByCloudId(String cloudId) {
                    return CLOUD_ID_A.equals(cloudId) ? Optional.of(WORKSPACE_A) : Optional.empty();
                }

                @Override
                public List<WorkspaceSummary> findActive() {
                    return List.of(WORKSPACE_A, WORKSPACE_B);
                }

                @Override
                public List<UUID> findAllIdsOldestFirst() {
                    return List.of(WORKSPACE_A.id(), WORKSPACE_B.id());
                }

                @Override
                public List<WorkspaceSummary> findAll() {
                    return List.of(WORKSPACE_A, WORKSPACE_B);
                }

                @Override
                public Map<WorkspaceStatus, Long> countByStatus() {
                    return Map.of(WorkspaceStatus.ACTIVE, 2L, WorkspaceStatus.SUSPENDED, 0L);
                }

                @Override
                public WorkspaceSummary linkJiraSite(String siteUrl) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void claimEmail(String email) {}
            };
        }

        @Bean
        FilterRegistrationBean<Filter> tenantScopeBridge(
                TenantContext tenantContext, TwoTenantDatabases.RoutingTenantScope scope) {
            var registration = new FilterRegistrationBean<Filter>((request, response, chain) -> {
                Optional<UUID> id = tenantContext.currentWorkspaceId();
                if (id.isPresent()) {
                    try {
                        scope.runIn(id.get(), () -> {
                            try {
                                chain.doFilter(request, response);
                                return null;
                            } catch (IOException e) {
                                throw new UncheckedIOException(e);
                            } catch (ServletException e) {
                                throw new RuntimeException(e);
                            }
                        });
                    } catch (UncheckedIOException e) {
                        throw e.getCause();
                    } catch (RuntimeException e) {
                        if (e.getCause() instanceof ServletException se) {
                            throw se;
                        }
                        throw e;
                    }
                } else {
                    chain.doFilter(request, response);
                }
            });
            registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER - 5);
            return registration;
        }

        @RestController
        static class ThrowingMetricsTestController {

            @GetMapping("/api/v1/test-metrics-boom")
            @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
            String boom() {
                throw new RuntimeException("test-metrics-boom");
            }
        }
    }
}
