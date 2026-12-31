package vn.tsolve.platform.dto;

/** Why a provisioning step failed; a receiver gets this and never an error message (AC-013.33). */
public enum ProvisioningReason {
    DATABASE_CREATE,
    DATABASE_WRITE,
    KEYCLOAK_NO_ANSWER,
    REFUSED,
    UNEXPECTED
}
