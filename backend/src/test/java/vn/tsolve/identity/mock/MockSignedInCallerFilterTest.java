package vn.tsolve.identity.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.controller.UserListController;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.identity.signin.port.PlatformTenantScope;
import vn.tsolve.identity.signin.port.TenantScope;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = UserListController.class))
@Import({
    SecurityConfig.class,
    GlobalExceptionHandler.class,
    MockIdentityConfiguration.class,
    MockSignedInCallerFilterTest.ScopeConfiguration.class
})
@ActiveProfiles("identity-mock")
class MockSignedInCallerFilterTest {
    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private MockIdentityProperties properties;

    @MockBean
    private MockCallerReader reader;

    @MockBean
    private UserListService service;

    @TestConfiguration(proxyBeanMethods = false)
    static class ScopeConfiguration {
        @Bean
        TenantScope scope() {
            return new PlatformTenantScope(new ThreadLocalTenantContext(id -> true));
        }
    }

    @BeforeEach
    void prepare() {
        when(service.list(any())).thenAnswer(invocation -> {
            assertThat(scope.currentWorkspaceId()).isEqualTo(properties.workspaceId());
            return Page.empty();
        });
    }

    @Test
    void defaultSecurityRepositoryLoadsMockContext_AC_004_17() throws Exception {
        when(reader.read(properties.accountEmail()))
                .thenReturn(Optional.of(
                        new TSolveUser(UUID.randomUUID(), properties.accountEmail(), "Admin", Set.of(Role.ADMIN))));
        mvc.perform(get("/api/v1/users")).andExpect(status().isOk());
        verify(reader).read(properties.accountEmail());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThatThrownBy(scope::currentWorkspaceId).isInstanceOf(NoTenantException.class);
    }

    @Test
    void missingOrDeactivatedCallerStaysAnonymous_AC_004_17() throws Exception {
        when(reader.read(properties.accountEmail())).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
    }

    @Test
    void rereadsRolesForEveryRequest_AC_004_17() throws Exception {
        UUID id = UUID.randomUUID();
        when(reader.read(properties.accountEmail()))
                .thenReturn(
                        Optional.of(new TSolveUser(id, properties.accountEmail(), "Admin", Set.of(Role.ADMIN))),
                        Optional.of(new TSolveUser(id, properties.accountEmail(), "Admin", Set.of(Role.EMPLOYEE))));
        mvc.perform(get("/api/v1/users")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/users")).andExpect(status().isForbidden());
    }

    @Test
    void skipsSignInPaths_KAN_297_Minor_6() {
        var filter = new MockSignedInCallerFilter(scope, reader, properties);
        var health = new MockHttpServletRequest("GET", "/actuator/health");
        health.setRequestURI("/actuator/health");
        var signIn = new MockHttpServletRequest("GET", "/api/v1/auth/sign-in/start");
        signIn.setRequestURI("/api/v1/auth/sign-in/start");
        var callback = new MockHttpServletRequest("GET", "/api/v1/auth/callback");
        callback.setRequestURI("/api/v1/auth/callback");
        var users = new MockHttpServletRequest("GET", "/api/v1/users");
        users.setRequestURI("/api/v1/users");
        assertThat(filter.shouldNotFilter(health)).isTrue();
        assertThat(filter.shouldNotFilter(signIn)).isTrue();
        assertThat(filter.shouldNotFilter(callback)).isTrue();
        assertThat(filter.shouldNotFilter(users)).isFalse();
    }

    @Test
    void restoresPriorSecurityContextAttributeAfterFiltering() throws Exception {
        var filter = new MockSignedInCallerFilter(scope, reader, properties);
        when(reader.read(properties.accountEmail()))
                .thenReturn(Optional.of(
                        new TSolveUser(UUID.randomUUID(), properties.accountEmail(), "Admin", Set.of(Role.ADMIN))));
        var request = new MockHttpServletRequest("GET", "/api/v1/users");
        String attribute = RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME;
        Object previous = new Object();
        request.setAttribute(attribute, previous);

        filter.doFilterInternal(request, new MockHttpServletResponse(), (req, res) -> {
            assertThat(req.getAttribute(attribute)).isNotSameAs(previous);
        });

        assertThat(request.getAttribute(attribute)).isSameAs(previous);
    }

    static Stream<Exception> chainFailures() {
        return Stream.of(new IOException("io boom"), new ServletException("servlet boom"));
    }

    @ParameterizedTest
    @MethodSource("chainFailures")
    void propagatesIoAndServletExceptionsFromFilterChain(Exception failure) {
        var filter = new MockSignedInCallerFilter(scope, reader, properties);
        when(reader.read(properties.accountEmail())).thenReturn(Optional.empty());
        FilterChain failingChain = (req, res) -> {
            if (failure instanceof IOException io) {
                throw io;
            }
            throw (ServletException) failure;
        };

        assertThatThrownBy(() -> filter.doFilterInternal(
                        new MockHttpServletRequest("GET", "/api/v1/users"),
                        new MockHttpServletResponse(),
                        failingChain))
                .isSameAs(failure);
    }

    @Test
    @WithTSolveUser
    void preservesExistingCaller_AC_004_17() throws Exception {
        mvc.perform(get("/api/v1/users")).andExpect(status().isForbidden());
        org.mockito.Mockito.verifyNoInteractions(reader);
    }
}
