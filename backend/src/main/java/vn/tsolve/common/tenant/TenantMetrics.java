package vn.tsolve.common.tenant;

import io.micrometer.core.instrument.Tag;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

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
        String siteName = current.resolveSiteName(workspaceId.get());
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
