package vn.tsolve.workspace.dto;

import java.time.Instant;

/**
 * The T-Solve Jira App's app system token held for a Workspace (STORY-014, KAN-349): the token, the site it belongs to,
 * when it arrived and when it expires; and the version and the installation of the app that sent it, each null when
 * unknown (AC-023.1). {@link #toString()} leaves the token out (AC-014.6).
 */
public record JiraAppToken(
        String token, String cloudId, Instant receivedAt, Instant expiresAt, String appVersion, String installationId) {

    public JiraAppToken(String token, String cloudId, Instant receivedAt, Instant expiresAt) {
        this(token, cloudId, receivedAt, expiresAt, null, null);
    }

    @Override
    public String toString() {
        return "JiraAppToken[cloudId=" + cloudId + ", receivedAt=" + receivedAt + ", expiresAt=" + expiresAt
                + ", appVersion=" + appVersion + "]";
    }
}
