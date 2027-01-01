package vn.tsolve.workspace.service;

import vn.tsolve.common.security.JiraAppPrincipal;

/** What T-Solve does when a customer removes the Jira App (STORY-023, KAN-731). */
public interface JiraAppRemovalService {

    /**
     * Forgets the app token of the caller's site and tells the Admins (AC-023.5..AC-023.9). The Workspace keeps its
     * data and its link to the site (AC-023.11).
     */
    void uninstalling(JiraAppPrincipal caller);
}
