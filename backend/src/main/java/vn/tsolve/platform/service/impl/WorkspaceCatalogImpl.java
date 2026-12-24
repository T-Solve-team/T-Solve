package vn.tsolve.platform.service.impl;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.client.TenantInfoClient;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** {@link WorkspaceCatalog} over the Registry database; registered only inside {@code RegistryDataSourceConfig}. */
public class WorkspaceCatalogImpl implements WorkspaceCatalog {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceCatalogImpl.class);
    private static final Pattern NUMERIC_HOST = Pattern.compile("[0-9.]+");
    private static final String JIRA_SITE_FIELD = "jiraSiteUrl";

    private final RegistryRepository registry;
    private final TenantContext tenantContext;
    private final TenantInfoClient tenantInfo;

    public WorkspaceCatalogImpl(RegistryRepository registry, TenantContext tenantContext, TenantInfoClient tenantInfo) {
        this.registry = registry;
        this.tenantContext = tenantContext;
        this.tenantInfo = tenantInfo;
    }

    @Override
    public Optional<WorkspaceSummary> findById(UUID workspaceId) {
        return registry.findById(workspaceId);
    }

    @Override
    public Optional<WorkspaceSummary> findBySiteName(String siteName) {
        return registry.findBySiteName(siteName);
    }

    @Override
    public Optional<WorkspaceSummary> findByCloudId(String cloudId) {
        return registry.findByCloudId(cloudId);
    }

    @Override
    public List<WorkspaceSummary> findActive() {
        return registry.findByStatus(WorkspaceStatus.ACTIVE);
    }

    @Override
    public List<WorkspaceSummary> findAll() {
        return registry.findAll();
    }

    @Override
    public List<UUID> findAllIdsOldestFirst() {
        return registry.findAllIdsOldestFirst();
    }

    @Override
    public Map<WorkspaceStatus, Long> countByStatus() {
        return registry.countByStatus();
    }

    @Override
    public WorkspaceSummary linkJiraSite(String siteUrl) {
        UUID workspaceId = tenantContext.requireWorkspaceId();
        URI site = normalizeSite(siteUrl);
        String normalisedSite = site.toString();
        WorkspaceSummary workspace = registry.findById(workspaceId).orElseThrow(JiraSiteLinkRefusedException::new);
        if (workspace.jiraSiteUrl().filter(normalisedSite::equals).isPresent()) {
            return workspace;
        }
        if (workspace.jiraCloudId().isPresent() || workspace.jiraSiteUrl().isPresent()) {
            throw new JiraSiteLinkRefusedException();
        }

        String cloudId;
        try {
            cloudId = tenantInfo.readCloudId(site);
        } catch (TenantInfoClient.InvalidHostException failure) {
            throw invalidSite();
        } catch (TenantInfoClient.UnreadableException failure) {
            log.warn("Jira tenant information unreadable: host={}", site.getHost());
            throw new JiraSiteLinkRefusedException();
        }

        try {
            return registry.linkJiraSite(workspaceId, normalisedSite, cloudId)
                    .or(() -> registry.findById(workspaceId).filter(winner -> winner.jiraSiteUrl()
                            .filter(normalisedSite::equals)
                            .isPresent()))
                    .orElseThrow(JiraSiteLinkRefusedException::new);
        } catch (DuplicateKeyException failure) {
            throw new BusinessRuleException("MSG153", Map.of("tracker_name", "Jira"), JIRA_SITE_FIELD);
        }
    }

    private static URI normalizeSite(String siteUrl) {
        if (siteUrl == null) {
            throw invalidSite();
        }
        try {
            URI site = new URI(siteUrl.trim());
            String host = site.getHost();
            if (!"https".equalsIgnoreCase(site.getScheme())
                    || host == null
                    || host.indexOf(':') >= 0
                    || NUMERIC_HOST.matcher(host).matches()
                    || !host.equals(site.getRawAuthority())
                    || site.getRawQuery() != null
                    || site.getRawFragment() != null
                    || !(site.getRawPath().isEmpty() || "/".equals(site.getRawPath()))) {
                throw invalidSite();
            }
            return URI.create("https://" + host.toLowerCase(Locale.ROOT));
        } catch (URISyntaxException failure) {
            throw invalidSite();
        }
    }

    private static BusinessRuleException invalidSite() {
        return new BusinessRuleException("MSG156", Map.of(), JIRA_SITE_FIELD);
    }

    @Override
    public void claimEmail(String email) {
        UUID workspaceId = tenantContext.requireWorkspaceId();
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        registry.insertEmailIfAbsent(normalized, workspaceId);
        UUID owner = registry.emailOwner(normalized).orElseThrow();
        if (!workspaceId.equals(owner)) {
            throw new BusinessRuleException("MSG155", Map.of(), "email");
        }
    }
}
