package vn.tsolve.identity.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.identity.keycloak.KeycloakAdminClient.ClientUris;
import vn.tsolve.identity.keycloak.KeycloakAdminClient.OrganizationRef;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner.ProvisionedObjects;

class KeycloakWorkspaceSignInProvisionerTest {

    private static final UUID WORKSPACE = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String CALLBACK = "https://acme.tsolve.test/api/v1/auth/callback";
    private static final String LOGOUT = "https://acme.tsolve.test/login";

    private KeycloakAdminClient client;
    private ProvisioningLock lock;
    private KeycloakWorkspaceSignInProvisioner provisioner;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        client = mock(KeycloakAdminClient.class);
        lock = mock(ProvisioningLock.class);
        when(lock.runLocked(any())).thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        provisioner = new KeycloakWorkspaceSignInProvisioner(
                client,
                lock,
                new KeycloakProvisioningProperties(
                        "https://login.tsolve.test",
                        "tsolve",
                        "admin-secret",
                        "google-id",
                        "google-secret",
                        "https://{slug}.tsolve.test"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Acme", "-acme", "acme-", "bad_slug"})
    void rejectsInvalidSiteSlugBeforeLocking(String badSlug) {
        assertThatThrownBy(() -> provisioner.provision(WORKSPACE, badSlug, "acme.test"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("site name");
        verifyNoInteractions(lock, client);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsBlankGoogleDomainBeforeLocking(String badDomain) {
        assertThatThrownBy(() -> provisioner.provision(WORKSPACE, "acme", badDomain))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The Google domain is required");
        verifyNoInteractions(lock, client);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"https://tsolve.test"})
    void rejectsMissingOrInvalidSiteOriginTemplate(String badTemplate) {
        var misconfigured = new KeycloakWorkspaceSignInProvisioner(
                client,
                lock,
                new KeycloakProvisioningProperties("https://login.tsolve.test", "tsolve", "", "", "", badTemplate));

        assertThatThrownBy(() -> misconfigured.provision(WORKSPACE, "acme", "acme.test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TSOLVE_SITE_ORIGIN_TEMPLATE");
        verifyNoInteractions(lock, client);
    }

    @Test
    void provisionsFreshWorkspaceCreatingOrganizationIdpAndBothUris() {
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.empty());
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.empty());
        when(client.createOrganization(WORKSPACE, "acme", "acme.test")).thenReturn("org-1");
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.of("acme"))).thenReturn(Optional.empty());
        ClientUris after = new ClientUris(List.of(CALLBACK), List.of(LOGOUT));
        when(client.readWebClientUris()).thenReturn(new ClientUris(List.of(), List.of()), after);

        assertThat(provisioner.provision(WORKSPACE, "acme", "acme.test")).contains("org-1");

        verify(client).createOrganization(WORKSPACE, "acme", "acme.test");
        verify(client).createGoogleIdentityProvider("acme", WORKSPACE, "acme.test", "org-1");
        verify(client).writeWebClientUris(after);
    }

    @ParameterizedTest
    @CsvSource({"true, true, false", "false, true, true", "true, false, true"})
    void handlesExistingWorkspaceWithAllOrPartialUrisPresent(
            boolean hasCallback, boolean hasLogout, boolean writesUris) {
        when(client.findOrganization(WORKSPACE))
                .thenReturn(Optional.of(new OrganizationRef("org-1", "acme", List.of("acme.test"))));
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.of("acme"))).thenReturn(Optional.of("google-acme"));
        ClientUris before =
                new ClientUris(hasCallback ? List.of(CALLBACK) : List.of(), hasLogout ? List.of(LOGOUT) : List.of());
        ClientUris after = new ClientUris(List.of(CALLBACK), List.of(LOGOUT));
        when(client.readWebClientUris()).thenReturn(before, after);

        assertThat(provisioner.provision(WORKSPACE, "acme", "acme.test")).contains("org-1");

        verify(client, never()).createOrganization(any(), anyString(), anyString());
        verify(client, never()).createGoogleIdentityProvider(anyString(), any(), anyString(), anyString());
        verify(client, writesUris ? org.mockito.Mockito.times(1) : never()).writeWebClientUris(after);
    }

    @ParameterizedTest
    @CsvSource({"other, acme.test, 1", "acme, acme.test, 2", "acme, other.test, 1"})
    void rejectsExistingOrganizationWithMismatchedAliasOrDomains(String alias, String domain, int domainCount) {
        List<String> domains = domainCount == 2 ? List.of(domain, "second.test") : List.of(domain);
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.of(new OrganizationRef("org-1", alias, domains)));

        assertThatThrownBy(() -> provisioner.provision(WORKSPACE, "acme", "acme.test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already provisioned");
        verify(client, never()).deleteOrganization(anyString());
    }

    @Test
    void rejectsOrphanIdentityProviderWhenOrganizationIsMissing() {
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.empty());
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.of("google-acme"));

        assertThatThrownBy(() -> provisioner.provision(WORKSPACE, "acme", "acme.test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no Organization");
        verify(client, never()).createOrganization(any(), anyString(), anyString());
    }

    @Test
    void undoesCreatedResourcesInReverseOrderAndRecordsSuppressedUndoFailures() {
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.empty());
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.empty());
        when(client.createOrganization(WORKSPACE, "acme", "acme.test")).thenReturn("org-1");
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.of("acme")))
                .thenReturn(Optional.empty(), Optional.of("google-acme"));
        ClientUris before = new ClientUris(List.of("http://other/cb"), List.of("http://other/out"));
        ClientUris lostBoth = new ClientUris(List.of("http://other/cb"), List.of("http://other/out"));
        ClientUris withOwn = new ClientUris(List.of("http://other/cb", CALLBACK), List.of("http://other/out", LOGOUT));
        when(client.readWebClientUris()).thenReturn(before, lostBoth, withOwn, before);
        RuntimeException undoBoom = new RuntimeException("idp delete failed");
        doThrow(undoBoom).when(client).deleteIdentityProvider("google-acme");

        assertThatThrownBy(() -> provisioner.provision(WORKSPACE, "acme", "acme.test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("tsolve-web lost URIs after the write")
                .satisfies(failure -> assertThat(failure.getSuppressed()).containsExactly(undoBoom));

        var order = inOrder(client);
        order.verify(client).writeWebClientUris(before);
        order.verify(client).deleteIdentityProvider("google-acme");
        order.verify(client).deleteOrganization("org-1");
    }

    @Test
    void skipsWritingWhenOwnUrisAreAlreadyAbsentDuringUndo() {
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.empty());
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.empty());
        when(client.createOrganization(WORKSPACE, "acme", "acme.test")).thenReturn("org-1");
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.of("acme"))).thenReturn(Optional.empty());
        ClientUris empty = new ClientUris(List.of(), List.of());
        when(client.readWebClientUris()).thenReturn(empty);
        doThrow(new RuntimeException("write failed")).when(client).writeWebClientUris(any());

        assertThatThrownBy(() -> provisioner.provision(WORKSPACE, "acme", "acme.test"))
                .hasMessage("write failed");

        verify(client).deleteOrganization("org-1");
    }

    @Test
    void checkHandlesEmptyWorkspaceAndOrphanIdpAlias() {
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.empty());
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.empty());
        assertThat(provisioner.check(WORKSPACE)).isEqualTo(new ProvisionedObjects(false, false, false, false));
        verify(client, never()).readWebClientUris();

        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.of("google-acme"));
        when(client.readWebClientUris()).thenReturn(new ClientUris(List.of(CALLBACK), List.of()));
        assertThat(provisioner.check(WORKSPACE)).isEqualTo(new ProvisionedObjects(false, true, true, false));
    }

    @Test
    void removeHandlesEmptyWorkspaceAndThrowsWhenOwnUriRemovalLosesOtherUris() {
        when(client.findOrganization(WORKSPACE)).thenReturn(Optional.empty());
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.empty())).thenReturn(Optional.empty());
        provisioner.remove(WORKSPACE);
        verify(client, never()).readWebClientUris();

        when(client.findOrganization(WORKSPACE))
                .thenReturn(Optional.of(new OrganizationRef("org-1", "acme", List.of("acme.test"))));
        when(client.findIdentityProviderAlias(WORKSPACE, Optional.of("acme"))).thenReturn(Optional.of("google-acme"));
        ClientUris current = new ClientUris(List.of("http://other/cb", CALLBACK), List.of("http://other/out", LOGOUT));
        when(client.readWebClientUris()).thenReturn(current, new ClientUris(List.of(), List.of()));

        assertThatThrownBy(() -> provisioner.remove(WORKSPACE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("tsolve-web lost URIs while a Workspace was removed");
        verify(client, never()).deleteOrganization("org-1");
    }
}
