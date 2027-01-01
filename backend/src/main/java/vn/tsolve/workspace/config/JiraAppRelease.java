package vn.tsolve.workspace.config;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The released Jira App (KAN-731): Forge has no API that tells it, so both values are configured at each release.
 *
 * @param latestMajor the newest major version ({@code JIRA_APP_LATEST_MAJOR}); null when not configured
 * @param installUrl the install link ({@code JIRA_APP_INSTALL_URL}); null when blank or not https (AC-023.4)
 */
@ConfigurationProperties("tsolve.workspace.jira-app")
public record JiraAppRelease(Integer latestMajor, String installUrl) {

    private static final Pattern MAJOR = Pattern.compile("(\\d{1,9})(\\..*)?");

    public JiraAppRelease {
        installUrl = installUrl != null && installUrl.strip().startsWith("https://") ? installUrl.strip() : null;
    }

    /** Whether an installed version waits for a newer major one (AC-023.3); false when either is unknown. */
    public boolean isNewerThan(String installedVersion) {
        if (latestMajor == null || installedVersion == null) {
            return false;
        }
        Matcher installed = MAJOR.matcher(installedVersion.strip());
        return installed.matches() && Integer.parseInt(installed.group(1)) < latestMajor;
    }
}
