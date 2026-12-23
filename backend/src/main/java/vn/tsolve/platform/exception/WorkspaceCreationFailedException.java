package vn.tsolve.platform.exception;

/** Technical creation failure after any required undo. Step zero identifies the checks before creation. */
public final class WorkspaceCreationFailedException extends RuntimeException {
    private final int step;

    public WorkspaceCreationFailedException(int step, Throwable cause) {
        super("Workspace provisioning failed at step " + step, cause);
        this.step = step;
    }

    public int step() {
        return step;
    }
}
