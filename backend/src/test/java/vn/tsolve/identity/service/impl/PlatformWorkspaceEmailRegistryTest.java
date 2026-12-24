package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.WorkspaceCatalog;

class PlatformWorkspaceEmailRegistryTest {

    private static final UUID BOUND = UUID.randomUUID();

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final PlatformWorkspaceEmailRegistry registry = new PlatformWorkspaceEmailRegistry(scope, catalog);

    @BeforeEach
    void bind() {
        when(scope.currentWorkspaceId()).thenReturn(BOUND);
    }

    @Test
    void claimsTheTrimmedEmail_AC_005_16() {
        assertThat(registry.claim(BOUND, " ann@acme.test ")).isTrue();
        verify(catalog).claimEmail("ann@acme.test");
    }

    @Test
    void answersFalseForAnEmailOfAnotherWorkspace_AC_005_16() {
        doThrow(new BusinessRuleException("MSG155", Map.of(), "email"))
                .when(catalog)
                .claimEmail("ann@acme.test");
        assertThat(registry.claim(BOUND, "ann@acme.test")).isFalse();
    }

    @Test
    void passesEveryOtherErrorOn_AC_005_16() {
        var refused = new BusinessRuleException("MSG153", Map.of());
        doThrow(refused).when(catalog).claimEmail("ann@acme.test");
        assertThatThrownBy(() -> registry.claim(BOUND, "ann@acme.test")).isSameAs(refused);

        var down = new IllegalStateException("registry down");
        doThrow(down).when(catalog).claimEmail("ann@acme.test");
        assertThatThrownBy(() -> registry.claim(BOUND, "ann@acme.test")).isSameAs(down);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsABlankEmailBeforeTheCatalog_risk_168(String email) {
        assertThatThrownBy(() -> registry.claim(BOUND, email)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(catalog);
    }

    @Test
    void rejectsAWorkspaceThatIsNotBound_AC_005_16() {
        UUID other = UUID.randomUUID();
        assertThatThrownBy(() -> registry.claim(other, "ann@acme.test")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(catalog);
    }

    /** The adapter runs wherever tenant routing does; the backfill in the web process only. */
    @ParameterizedTest
    @CsvSource({
        "jdbc:registry, '',      true,  true",
        "jdbc:registry, worker,  true,  false",
        "jdbc:registry, console, true,  false",
        "jdbc:registry, ops,     true,  false",
        "jdbc:registry, seed,    true,  false",
        "jdbc:registry, dev,     false, false",
        "'',            '',      false, false",
        "'',            worker,  false, false",
    })
    void isWiredWhereRoutingIs_AC_005_16_AC_005_18(String url, String profile, boolean adapter, boolean backfill) {
        new ApplicationContextRunner()
                .withPropertyValues("tsolve.registry.url=" + url, "spring.profiles.active=" + profile)
                .withBean(TenantScope.class, () -> scope)
                .withBean(WorkspaceCatalog.class, () -> catalog)
                .withBean(AccountRepository.class, () -> mock(AccountRepository.class))
                .withUserConfiguration(
                        PlatformWorkspaceEmailRegistry.class,
                        AcceptAllWorkspaceEmailRegistry.class,
                        WorkspaceEmailBackfill.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(WorkspaceEmailRegistry.class);
                    assertThat(context.getBean(WorkspaceEmailRegistry.class))
                            .isInstanceOf(
                                    adapter
                                            ? PlatformWorkspaceEmailRegistry.class
                                            : AcceptAllWorkspaceEmailRegistry.class);
                    assertThat(context.getBeansOfType(WorkspaceEmailBackfill.class))
                            .hasSize(backfill ? 1 : 0);
                });
    }

    @Test
    void stopsTheStartWhenTheWorkspacesCannotBeListed_AC_005_20() {
        when(catalog.findAllIdsOldestFirst()).thenThrow(new IllegalStateException("registry down"));
        var backfill = new WorkspaceEmailBackfill(catalog, scope, mock(AccountRepository.class), registry);
        assertThatThrownBy(backfill::afterSingletonsInstantiated).hasMessage("registry down");
    }
}
