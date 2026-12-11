package vn.tsolve.platform.service;

import java.util.Map;

/** Platform's Workspace restore audit port, implemented by dashboard-audit. */
public interface TenantAuditLog {
    /** Records the action in the bound Workspace in a transaction independent of the caller. */
    void record(String action, String actor, Map<String, Object> detail);
}
