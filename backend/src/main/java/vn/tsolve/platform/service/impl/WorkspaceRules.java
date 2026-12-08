package vn.tsolve.platform.service.impl;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DuplicateKeyException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryRepository;

/** What {@code create} refuses (STORY-013): before step 1, and when a race is lost at the Registry insert. */
public class WorkspaceRules {

    private static final String LABEL = "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern SITE_NAME = Pattern.compile(LABEL);
    private static final Pattern DOMAIN = Pattern.compile(LABEL + "(\\." + LABEL + ")+");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final Set<String> RESERVED = Set.of("admin", "login", "api", "www", "grafana", "staging");
    private static final int MAX_EMAIL = 320;
    private static final int MAX_DOMAIN = 253;
    private static final int MAX_COMPANY_NAME = 200;

    private final RegistryRepository registry;

    public WorkspaceRules(RegistryRepository registry) {
        this.registry = registry;
    }

    /** Takes the values as the caller sent them and refuses the first bad one, one field at a time. */
    public void check(String siteName, String adminEmail, String googleDomain, String companyName) {
        checkSiteName(normalize(siteName));
        checkEmail(normalize(adminEmail));
        checkGoogleDomain(normalize(googleDomain));
        checkCompanyName(companyName == null ? "" : companyName.trim());
    }

    /** The refusal for a creation that another one overtook; empty when the duplicate is of some other key. */
    static Optional<WorkspaceRuleException> lostRace(DuplicateKeyException failure) {
        if (!(failure.getMostSpecificCause() instanceof PSQLException cause) || cause.getServerErrorMessage() == null) {
            return Optional.empty();
        }
        return switch (String.valueOf(cause.getServerErrorMessage().getConstraint())) {
            case "uq_tenant_workspace_site_name" -> Optional.of(siteNameTaken());
            case "workspace_email_pkey" -> Optional.of(emailTaken());
            case "uq_tenant_workspace_google_domain" -> Optional.of(googleDomainTaken());
            default -> Optional.empty();
        };
    }

    private void checkSiteName(String siteName) {
        if (!SITE_NAME.matcher(siteName).matches()) {
            throw new WorkspaceRuleException(
                    null,
                    "siteName",
                    "The site name must be an RFC 1123 label: 1 to 63 letters, digits or hyphens, "
                            + "with no hyphen first or last.");
        }
        if (RESERVED.contains(siteName)) {
            throw new WorkspaceRuleException(null, "siteName", "The site name is reserved.");
        }
        if (registry.findBySiteName(siteName).isPresent()) {
            throw siteNameTaken();
        }
    }

    private void checkEmail(String email) {
        if (email.length() > MAX_EMAIL || !EMAIL.matcher(email).matches()) {
            throw new WorkspaceRuleException(null, "email", "The email is missing or not a valid email address.");
        }
        if (registry.emailOwner(email).isPresent()) {
            throw emailTaken();
        }
    }

    private void checkGoogleDomain(String domain) {
        if (domain.length() > MAX_DOMAIN || !DOMAIN.matcher(domain).matches()) {
            throw new WorkspaceRuleException(
                    null, "googleDomain", "The Google domain is missing or not a valid domain name.");
        }
        if (registry.findByGoogleDomain(domain).isPresent()) {
            throw googleDomainTaken();
        }
    }

    private void checkCompanyName(String companyName) {
        // Code points, as char_length counts them in the column's check.
        if (companyName.isBlank() || companyName.codePointCount(0, companyName.length()) > MAX_COMPANY_NAME) {
            throw new WorkspaceRuleException(
                    null, "companyName", "The company name must have 1 to 200 characters after trimming.");
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static WorkspaceRuleException siteNameTaken() {
        return new WorkspaceRuleException(null, "siteName", "The site name is taken by another Workspace.");
    }

    private static WorkspaceRuleException emailTaken() {
        return new WorkspaceRuleException("MSG155", "email", "The email belongs to another Workspace (GBR-16).");
    }

    private static WorkspaceRuleException googleDomainTaken() {
        return new WorkspaceRuleException("MSG138", "googleDomain", "The Google domain belongs to another Workspace.");
    }
}
