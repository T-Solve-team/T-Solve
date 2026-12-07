package vn.tsolve.common.tenant;

import io.micrometer.core.instrument.Tag;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Provides the low-cardinality {@code workspace} metric tag for the currently bound Workspace (STORY-016).
 *
 * <p>Lives in {@code common/tenant} so every module can label its metrics without depending on {@code platform};
 * {@code platform} installs the {@link TenantContext} and site-name lookup at startup.
 */
public final class TenantMetrics {

    public static final String WORKSPACE_TAG = "workspace";
    public static final String NONE = "_none";
    public static final String REQUEST_ATTRIBUTE = "tsolve.workspace";

    private static final Logger log = LoggerFactory.getLogger(TenantMetrics.class);
    private static final Tag NONE_TAG = Tag.of(WORKSPACE_TAG, NONE);

    private static volatile Installed installed;

    private TenantMetrics() {}

    public static Tag workspaceTag() {
        Installed current = installed;
        if (current == null) {
            return NONE_TAG;
        }
        Optional<UUID> workspaceId = current.tenantContext().currentWorkspaceId();
        if (workspaceId.isEmpty()) {
            return NONE_TAG;
        }
        String siteName;
        try {
            siteName = current.resolveSiteName(workspaceId.get());
        } catch (RuntimeException e) {
            // A metric label must never fail the work that records it. Nothing is cached, so the next call asks again.
            log.debug("Workspace tag lookup failed; cause={}", e.getClass().getSimpleName());
            return NONE_TAG;
        }
        return siteName == null ? NONE_TAG : Tag.of(WORKSPACE_TAG, siteName);
    }

    public static void install(TenantContext tenantContext, Function<UUID, Optional<String>> siteNameLookup) {
        if (tenantContext == null || siteNameLookup == null) {
            installed = null;
            return;
        }
        installed = new Installed(tenantContext, siteNameLookup, new ConcurrentHashMap<>());
    }

    public static void reset() {
        installed = null;
    }

    private record Installed(
            TenantContext tenantContext,
            Function<UUID, Optional<String>> siteNameLookup,
            ConcurrentHashMap<UUID, String> siteNamesById) {

        private String resolveSiteName(UUID workspaceId) {
            return siteNamesById.computeIfAbsent(workspaceId, id -> siteNameLookup
                    .apply(id)
                    .filter(name -> !name.isBlank())
                    .orElse(null));
        }
    }
}
