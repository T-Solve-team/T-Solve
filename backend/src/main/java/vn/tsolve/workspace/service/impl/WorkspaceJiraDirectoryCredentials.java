package vn.tsolve.workspace.service.impl;

import java.util.Optional;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.service.JiraDirectoryCredentials;
import vn.tsolve.tracker.service.JiraServiceAccount;

@Service
public class WorkspaceJiraDirectoryCredentials implements JiraDirectoryCredentials {
    private final JiraServiceAccount accounts;

    public WorkspaceJiraDirectoryCredentials(JiraServiceAccount accounts) {
        this.accounts = accounts;
    }

    @Override
    public Optional<JiraDirectoryCredential> current() {
        return accounts.current().map(account -> new JiraDirectoryCredential(account.cloudId(), account.apiToken()));
    }
}
