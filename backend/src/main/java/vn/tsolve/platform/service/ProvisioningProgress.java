package vn.tsolve.platform.service;

import vn.tsolve.platform.dto.ProvisioningReason;
import vn.tsolve.platform.dto.ProvisioningStep;

/**
 * Receives the progress of one Workspace creation (AC-013.33). Calls are made on the creating thread; a receiver
 * that throws changes nothing about the creation (AC-013.35).
 */
public interface ProvisioningProgress {

    /** The id written as {@code ref=} in the log lines of this creation (AC-013.36). */
    String reference();

    default void started(ProvisioningStep step) {}

    default void done(ProvisioningStep step) {}

    default void failed(ProvisioningStep step, ProvisioningReason reason) {}

    /** A part of the undo failed (AC-013.34). */
    default void leftBehind() {}
}
