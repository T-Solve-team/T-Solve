package vn.tsolve.platform.dto;

/** The steps of creating a Workspace, in the order they run (AC-013.32). */
public enum ProvisioningStep {
    CHECKS("Checks"),
    DATABASE("Database"),
    TABLES("Tables"),
    WORKSPACE_IDENTITY("Workspace identity"),
    CATALOG_RECORD("Catalog record"),
    SIGN_IN_SETUP("Sign-in setup"),
    FIRST_ADMIN_ACCOUNT("First Admin account"),
    INVITATION_EMAIL("Invitation email");

    private final String label;

    ProvisioningStep(String label) {
        this.label = label;
    }

    /** The declaration order is the number. */
    public int number() {
        return ordinal();
    }

    public String label() {
        return label;
    }
}
