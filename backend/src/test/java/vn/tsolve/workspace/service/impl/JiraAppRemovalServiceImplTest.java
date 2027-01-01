package vn.tsolve.workspace.service.impl;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.ApplicationEventPublisher;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.workspace.dto.JiraAppRemoved;
import vn.tsolve.workspace.dto.JiraAppToken;
import vn.tsolve.workspace.entity.WorkspaceInfo;
import vn.tsolve.workspace.exception.JiraAppSiteNotRegisteredException;
import vn.tsolve.workspace.repository.JiraAppTokenStore;
import vn.tsolve.workspace.repository.WorkspaceInfoRepository;

class JiraAppRemovalServiceImplTest {
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String CLOUD = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final Instant NOW = Instant.parse("2027-01-01T03:00:00Z");

    private final JiraWorkspaceLookup lookup = mock(JiraWorkspaceLookup.class);
    private final TenantScope scope = mock(TenantScope.class);
    private final JiraAppTokenStore store = mock(JiraAppTokenStore.class);
    private final WorkspaceInfoRepository repository = mock(WorkspaceInfoRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final JiraAppRemovalServiceImpl service =
            new JiraAppRemovalServiceImpl(lookup, scope, store, repository, events);

    @BeforeEach
    void setUp() {
        when(lookup.workspaceOf(CLOUD)).thenReturn(Optional.of(WORKSPACE));
        when(scope.runIn(any(), any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(1)).get());
        when(store.current(WORKSPACE)).thenReturn(Optional.empty());
        when(repository.findById(WORKSPACE))
                .thenReturn(
                        Optional.of(new WorkspaceInfo(WORKSPACE, "Fake company", "https://fake.atlassian.net", CLOUD)));
    }

    private static JiraAppPrincipal caller(String installation) {
        return new JiraAppPrincipal(CLOUD, null, null, null, "2.31.0", installation);
    }

    private static Optional<JiraAppToken> held(String installation) {
        return Optional.of(new JiraAppToken("fake", CLOUD, NOW, NOW.plusSeconds(60), "2.31.0", installation));
    }

    static Stream<Arguments> removals() {
        return Stream.of(
                Arguments.of(held("one"), "one"),
                Arguments.of(held(null), "one"),
                Arguments.of(held("one"), null),
                Arguments.of(Optional.empty(), "one"));
    }

    @ParameterizedTest
    @MethodSource("removals")
    void dropsTheTokenThenTellsTheAdminsInTheWorkspace_AC_023_5_AC_023_6(
            Optional<JiraAppToken> token, String installation) {
        when(store.current(WORKSPACE)).thenReturn(token);

        service.uninstalling(caller(installation));

        verify(scope).runIn(eq(WORKSPACE), any());
        var order = inOrder(store, events);
        order.verify(store).drop(WORKSPACE);
        order.verify(events).publishEvent(new JiraAppRemoved(WORKSPACE, "fake.atlassian.net", installation));
    }

    @Test
    void keepsTheTokenOfANewerInstallation_AC_023_7() {
        when(store.current(WORKSPACE)).thenReturn(held("two"));

        service.uninstalling(caller("one"));

        verify(store, never()).drop(any());
        verifyNoInteractions(events);
    }

    @Test
    void refusesASiteWithoutAWorkspace_AC_023_8() {
        when(lookup.workspaceOf(CLOUD)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.uninstalling(caller("one")))
                .isInstanceOf(JiraAppSiteNotRegisteredException.class);
        verifyNoInteractions(store, events);
    }

    @Test
    void stillDropsTheTokenWhenTheAdminsCannotBeTold_AC_023_9() {
        doThrow(new IllegalStateException("down")).when(events).publishEvent(any(Object.class));

        assertThatCode(() -> service.uninstalling(caller("one"))).doesNotThrowAnyException();
        verify(store).drop(WORKSPACE);
    }

    @Test
    void onlyReadsTheWorkspaceRow_AC_023_11() {
        service.uninstalling(caller("one"));

        verify(repository).findById(WORKSPACE);
        verifyNoMoreInteractions(repository);
    }
}
