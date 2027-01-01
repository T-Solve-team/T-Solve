package vn.tsolve.workspace.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.workspace.dto.JiraAppToken;

/** The Jira App's app token per Workspace (STORY-014, KAN-349). */
public interface JiraAppTokenService {

    /**
     * Holds the token the Jira App sent for the site of a verified FIT (AC-014.1..AC-014.5),
     * with the version and the installation of the app (AC-023.1).
     *
     * @param caller the site, the API base, the version and the installation the FIT names
     * @param token the {@code x-forge-oauth-system} header
     */
    void receive(JiraAppPrincipal caller, String token);

    /** The held, unexpired token of the Workspace, if any. */
    Optional<JiraAppToken> current(UUID workspaceId);
}
