package vn.tsolve.identity.dev;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EmptySource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.identity.dev.DevAccounts.DevAccount;
import vn.tsolve.identity.signin.port.PlatformWorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;

/** Task 23a: the dev Workspaces lookup and the dev accounts. No Docker. */
class DevWorkspaceLookupTest {

    private final DevWorkspaceLookup lookup = new DevWorkspaceLookup();

    static Stream<Arguments> devWorkspaces() {
        return Stream.of(
                Arguments.of(
                        "acme.localhost",
                        DevAccounts.ACME_ID,
                        DevAccounts.ACME_SLUG,
                        "acme.test",
                        DevAccounts.ACME_ORGANIZATION_ID),
                Arguments.of(
                        "beta.localhost",
                        DevAccounts.BETA_ID,
                        DevAccounts.BETA_SLUG,
                        "beta.test",
                        DevAccounts.BETA_ORGANIZATION_ID));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("devWorkspaces")
    @DisplayName("edge 125 resolves acme.localhost and beta.localhost to their distinct dev Workspaces")
    void resolvesDevWorkspaces_edge125(
            String host, UUID expectedId, String expectedSlug, String expectedDomain, String expectedOrgId) {
        Optional<WorkspaceRef> found = lookup.findBySiteHost(host);

        assertThat(found).isPresent();
        WorkspaceRef workspace = found.get();
        assertThat(workspace.id()).isEqualTo(expectedId);
        assertThat(workspace.slug()).isEqualTo(expectedSlug);
        assertThat(workspace.siteHost()).isEqualTo(host);
        assertThat(workspace.googleDomain()).isEqualTo(expectedDomain);
        assertThat(workspace.organizationId()).isNotBlank().isEqualTo(expectedOrgId);
        assertThat(workspace.status()).isEqualTo(WorkspaceRef.Status.ACTIVE);
        assertThat(lookup.findById(expectedId)).contains(workspace);
        assertThat(new DevWorkspaceLookup().findBySiteHost(host)).contains(workspace);
        assertThat(DevAccounts.BETA_ID).isNotEqualTo(DevAccounts.ACME_ID);
        assertThat(DevAccounts.BETA_ORGANIZATION_ID).isNotEqualTo(DevAccounts.ACME_ORGANIZATION_ID);
    }

    @ParameterizedTest(name = "[{index}] host=[{0}]")
    @EmptySource
    @ValueSource(
            strings = {
                "localhost",
                "acme",
                "login.localhost",
                "admin.localhost",
                "api.localhost",
                "gamma.localhost",
                "acme.tsolve.io.vn",
                "acme.localhost.evil.example",
                "xacme.localhost",
                "acme-localhost"
            })
    @DisplayName("edge 126 answers nothing for a host that is no dev Workspace")
    void answersNothingForUnknownHost_edge126(String host) {
        assertThat(lookup.findBySiteHost(host)).isEmpty();
    }

    @Test
    @DisplayName("edge 126 answers nothing for an id that is no dev Workspace")
    void answersNothingForUnknownId_edge126() {
        assertThat(lookup.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("edge 127 every dev account belongs to a dev Workspace of its email's domain")
    void devAccountsAgreeWithDevWorkspaces_edge127() {
        List<DevAccount> accounts = DevAccounts.all();

        assertThat(accounts).isNotEmpty();
        assertThat(accounts).extracting(DevAccount::workspaceId).contains(DevAccounts.ACME_ID, DevAccounts.BETA_ID);
        assertThat(accounts).extracting(DevAccount::email).doesNotHaveDuplicates();
        for (DevAccount account : accounts) {
            Optional<WorkspaceRef> workspace = lookup.findById(account.workspaceId());
            assertThat(workspace).as("workspace of %s", account.email()).isPresent();
            String domain =
                    account.email().substring(account.email().indexOf('@') + 1).toLowerCase();
            assertThat(domain)
                    .as("domain of %s", account.email())
                    .isEqualTo(workspace.get().googleDomain());
        }
    }

    @Test
    @DisplayName("edge 128 in the dev profile the WorkspaceLookup is DevWorkspaceLookup")
    void devProfileUsesDevWorkspaceLookup_edge128() {
        new ApplicationContextRunner()
                .withUserConfiguration(PlatformWorkspaceLookup.class, DevWorkspaceLookup.class)
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(WorkspaceLookup.class);
                    assertThat(context.getBean(WorkspaceLookup.class)).isInstanceOf(DevWorkspaceLookup.class);
                    assertThat(context.getBean(WorkspaceLookup.class).findBySiteHost("acme.localhost"))
                            .isPresent();
                });
    }

    @ParameterizedTest(name = "[{index}] profile=[{0}]")
    @ValueSource(strings = {"", "test"})
    @DisplayName(
            "edge 128 outside the dev profile there is no DevWorkspaceLookup and acme.localhost resolves to nothing")
    void noDevWorkspaceLookupOutsideDevProfile_edge128(String profile) {
        new ApplicationContextRunner()
                .withUserConfiguration(PlatformWorkspaceLookup.class, DevWorkspaceLookup.class)
                .withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(DevWorkspaceLookup.class);
                    assertThat(context.getBean(WorkspaceLookup.class)).isInstanceOf(PlatformWorkspaceLookup.class);
                    assertThat(context.getBean(WorkspaceLookup.class).findBySiteHost("acme.localhost"))
                            .isEmpty();
                });
    }
}
