package vn.tsolve.console.config;

/**
 * Who may call a Console endpoint. An Operator session carries no Role (identity AC-001.29), so the check is on the
 * principal: only an Operator session on {@code admin.} has an {@code OperatorPrincipal}, and a Workspace session on
 * its own site is refused 403 (AC-011.1).
 */
public final class ConsoleAccess {

    public static final String OPERATOR = "principal instanceof T(vn.tsolve.identity.session.OperatorPrincipal)";

    private ConsoleAccess() {}
}
