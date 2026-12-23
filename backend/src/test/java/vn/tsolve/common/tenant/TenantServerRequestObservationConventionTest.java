package vn.tsolve.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The {@code workspace} label of {@code http.server.requests} when a service, not the site-host Tenant Resolver, binds
 * the Workspace of a request with {@link TenantContext#runIn} (BUG-431: Jira App calls on {@code api.}, filters on
 * {@code login.} and {@code admin.}).
 */
class TenantServerRequestObservationConventionTest {

    private static final UUID A = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-4000-8000-00000000000b");

    private final ThreadLocalTenantContext holder = new ThreadLocalTenantContext(Set.of(A, B)::contains);
    private final TenantServerRequestObservationConvention convention = new TenantServerRequestObservationConvention();
    private final MockHttpServletRequest request =
            new MockHttpServletRequest("POST", "/api/v1/jira-app/events/issue-updated");

    @BeforeEach
    void bindTheRequest() {
        TenantMetrics.install(holder, id -> {
            if (id.equals(A)) {
                return Optional.of("bluefin");
            }
            return id.equals(B) ? Optional.of("coral") : Optional.empty();
        });
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void reset() {
        RequestContextHolder.resetRequestAttributes();
        TenantMetrics.reset();
        assertThat(holder.currentWorkspaceId()).as("binding left on the thread").isEmpty();
    }

    @Test
    @DisplayName("BUG-431 AC-016.1 labels a request with the site name of the Workspace a service binds with runIn")
    void labelsTheWorkspaceAServiceBinds_BUG_431_AC_016_1() {
        holder.runIn(A, () -> {});

        assertThat(workspaceLabel()).isEqualTo("bluefin");
    }

    @Test
    @DisplayName("BUG-431 keeps the site name already set by the Tenant Resolver or by the first binding")
    void keepsTheFirstSiteName_BUG_431() {
        request.setAttribute(TenantMetrics.REQUEST_ATTRIBUTE, "bluefin");
        holder.runIn(B, () -> {});
        assertThat(workspaceLabel()).isEqualTo("bluefin");

        request.removeAttribute(TenantMetrics.REQUEST_ATTRIBUTE);
        holder.runIn(B, () -> {});
        holder.runIn(A, () -> {});
        assertThat(workspaceLabel()).isEqualTo("coral");
    }

    @Test
    @DisplayName("BUG-431 AC-016.7 keeps _none when the bound Workspace has no site name, never its UUID")
    void keepsNoneWithoutASiteName_BUG_431_AC_016_7() {
        TenantMetrics.install(holder, id -> Optional.empty());

        holder.runIn(A, () -> {});

        assertThat(workspaceLabel()).isEqualTo(TenantMetrics.NONE);
    }

    @Test
    @DisplayName("BUG-431 a binding outside a web request, as in a job, touches no request")
    void bindsOutsideAWebRequest_BUG_431() {
        RequestContextHolder.resetRequestAttributes();

        holder.runIn(A, () -> {});

        assertThat(request.getAttribute(TenantMetrics.REQUEST_ATTRIBUTE)).isNull();
    }

    static Stream<Supplier<ServerRequestObservationContext>> fallbackContexts() {
        return Stream.of(
                () -> {
                    var context = new ServerRequestObservationContext(
                            new MockHttpServletRequest(), new MockHttpServletResponse());
                    context.setCarrier(null);
                    return context;
                },
                () -> {
                    var blankAttrRequest = new MockHttpServletRequest("GET", "/api/v1/probe");
                    blankAttrRequest.setAttribute(TenantMetrics.REQUEST_ATTRIBUTE, "   ");
                    return new ServerRequestObservationContext(blankAttrRequest, new MockHttpServletResponse());
                });
    }

    @ParameterizedTest
    @MethodSource("fallbackContexts")
    void labelsNoneWhenRequestMissingOrAttributeBlank(Supplier<ServerRequestObservationContext> contextSupplier) {
        assertThat(workspaceLabel(contextSupplier.get())).isEqualTo(TenantMetrics.NONE);
    }

    private String workspaceLabel() {
        return workspaceLabel(new ServerRequestObservationContext(request, new MockHttpServletResponse()));
    }

    private String workspaceLabel(ServerRequestObservationContext context) {
        return convention.getLowCardinalityKeyValues(context).stream()
                .filter(keyValue -> keyValue.getKey().equals(TenantMetrics.WORKSPACE_TAG))
                .map(KeyValue::getValue)
                .findFirst()
                .orElseThrow();
    }
}
