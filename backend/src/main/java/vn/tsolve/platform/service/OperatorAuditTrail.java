package vn.tsolve.platform.service;

/**
 * Records an ops-script action in the Operator Audit (AC-013.30). Declared here, implemented by platform-console
 * (its AC-010.8 to AC-010.10).
 */
public interface OperatorAuditTrail {

    /**
     * Appends one entry in its own transaction on the catalog database. The actor is {@code ops-script:<os user>}, the
     * action the ops command name, the result {@code DONE}, {@code REFUSED: <rule>} or {@code FAILED: <step>}; no email
     * address in clear.
     *
     * @throws IllegalArgumentException when an argument is blank; nothing is stored
     * @throws RuntimeException when the entry cannot be written; nothing is stored (AC-013.31)
     */
    void record(String actor, String action, String siteName, String result);
}
