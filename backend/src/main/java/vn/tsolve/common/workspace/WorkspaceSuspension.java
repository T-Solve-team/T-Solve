package vn.tsolve.common.workspace;

/**
 * Suspended state of the bound Workspace, failing safe to {@code true} when the catalog cannot be read (AC-018.10,
 * AC-018.11). Throws {@link IllegalStateException} when no Workspace is bound (AC-018.3).
 */
public interface WorkspaceSuspension {
    boolean isSuspended();
}
