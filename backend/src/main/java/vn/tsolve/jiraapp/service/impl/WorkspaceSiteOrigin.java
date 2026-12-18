package vn.tsolve.jiraapp.service.impl;

import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** The Workspace site origin of a Jira site, for the panel's links to the web app (jira-app AC-015.1, AC-015.2). */
@Component
class WorkspaceSiteOrigin {

    private static final String SLUG = "{slug}";

    private final ObjectProvider<WorkspaceCatalog> catalogs;
    private final String template;

    WorkspaceSiteOrigin(
            ObjectProvider<WorkspaceCatalog> catalogs, @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String template) {
        this.catalogs = catalogs;
        this.template = template;
    }

    /** Empty when there is no catalog, no Workspace for the site or no usable template: the panel shows no link. */
    Optional<String> of(String cloudId) {
        WorkspaceCatalog catalog = catalogs.getIfAvailable();
        if (catalog == null || template == null || !template.contains(SLUG)) {
            return Optional.empty();
        }
        return catalog.findByCloudId(cloudId)
                .map(WorkspaceSummary::siteName)
                .filter(site -> !site.isBlank())
                .map(site -> template.replace(SLUG, site.strip()).replaceAll("/+$", ""));
    }
}
