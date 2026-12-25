package vn.tsolve.platform.service;

import java.util.Set;
import java.util.regex.Pattern;

/** What a site name must look like and which names are kept back; shared by Workspace creation and sign-up. */
public final class SiteNameRule {

    /** An RFC 1123 label: 1 to 63 lower-case letters, digits or hyphens, no hyphen first or last. */
    public static final String LABEL = "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?";

    private static final Pattern SITE_NAME = Pattern.compile(LABEL);
    private static final Set<String> RESERVED = Set.of("admin", "login", "api", "www", "grafana", "staging");

    private SiteNameRule() {}

    public static boolean isValid(String siteName) {
        return SITE_NAME.matcher(siteName).matches();
    }

    public static boolean isReserved(String siteName) {
        return RESERVED.contains(siteName);
    }
}
