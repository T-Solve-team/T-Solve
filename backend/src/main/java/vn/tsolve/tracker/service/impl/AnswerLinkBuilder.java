package vn.tsolve.tracker.service.impl;

import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/**
 * The answer link of a token: {@code <Workspace site origin>/answer/<token>} (TR3), the origin from
 * {@code TSOLVE_SITE_ORIGIN_TEMPLATE} and the bound Workspace's site name. A missing template is a configuration
 * error: nothing is posted and it is logged once (edge row 119).
 */
@Component
class AnswerLinkBuilder {

    private static final Logger log = LoggerFactory.getLogger(AnswerLinkBuilder.class);
    private static final String SLUG = "{slug}";
    private static final String TEMPLATE_ERROR = "TSOLVE_SITE_ORIGIN_TEMPLATE must be set and contain " + SLUG;

    private final ObjectProvider<WorkspaceCatalog> catalogs;
    private final TenantContext tenants;
    private final String template;
    private final AtomicBoolean templateErrorLogged = new AtomicBoolean();

    AnswerLinkBuilder(
            ObjectProvider<WorkspaceCatalog> catalogs,
            TenantContext tenants,
            @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String template) {
        this.catalogs = catalogs;
        this.tenants = tenants;
        this.template = template == null ? "" : template.strip();
    }

    /** The answer page URL of a raw token in the bound Workspace; throws when the site origin cannot be built. */
    String link(String rawToken) {
        return origin() + "/answer/" + rawToken;
    }

    private String origin() {
        if (!template.contains(SLUG)) {
            if (templateErrorLogged.compareAndSet(false, true)) {
                log.error(TEMPLATE_ERROR);
            }
            throw new IllegalStateException(TEMPLATE_ERROR);
        }
        WorkspaceCatalog catalog = catalogs.getIfAvailable();
        if (catalog == null) {
            throw new IllegalStateException("No Workspace catalog for the answer link");
        }
        String site = catalog.findById(tenants.requireWorkspaceId())
                .map(WorkspaceSummary::siteName)
                .filter(name -> !name.isBlank())
                .orElseThrow(() -> new IllegalStateException("No site name for the bound Workspace"));
        return template.replace(SLUG, site.strip()).replaceAll("/+$", "");
    }
}
