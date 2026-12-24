package vn.tsolve.workspace.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;

class WorkspaceJiraDirectoryCredentialsTest {

    private static final String SITE = "https://example.atlassian.net";
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String TOKEN = "obviously-fake-app-token";

    static Stream<Arguments> credentialMappings() {
        return Stream.of(
                Arguments.of(
                        Optional.of(new JiraAccount(SITE, CLOUD_ID, TOKEN)),
                        Optional.of(new JiraDirectoryCredential(CLOUD_ID, TOKEN))),
                Arguments.of(Optional.empty(), Optional.empty()));
    }

    @ParameterizedTest
    @MethodSource("credentialMappings")
    void mapsCurrentServiceAccountToDirectoryCredential(
            Optional<JiraAccount> account, Optional<JiraDirectoryCredential> expected) {
        JiraServiceAccount accounts = mock(JiraServiceAccount.class);
        when(accounts.current()).thenReturn(account);
        var credentials = new WorkspaceJiraDirectoryCredentials(accounts);

        assertThat(credentials.current()).isEqualTo(expected);
    }
}
