package vn.tsolve.platform.seed;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.tsolve.platform.service.OperatorAuditTrail;

/** The Operator Audit entry of one ops-script command (AC-013.30, AC-013.31). No email address goes into a field. */
final class OpsAuditRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(OpsAuditRecorder.class);
    private static final int SITE_NAME_LENGTH = 63; // the column's

    private final OperatorAuditTrail trail;

    OpsAuditRecorder(OperatorAuditTrail trail) {
        this.trail = trail;
    }

    /** False when the entry could not be written. A run without a site name has nothing to record. */
    boolean record(String user, String command, String siteName, String result) {
        if (siteName == null || siteName.isBlank()) {
            return true;
        }
        String site = siteName.trim().toLowerCase(Locale.ROOT);
        // A mistyped command can carry an email where the site name goes. A cut prefix could name another Workspace.
        if (site.contains("@") || site.length() > SITE_NAME_LENGTH) {
            site = "(not a site name)";
        }
        try {
            trail.record("ops-script:" + user.replaceFirst("@.*", ""), command, site, result);
            return true;
        } catch (RuntimeException failure) {
            // Only the type: the message can name a connection.
            LOG.error(
                    "The action is not in the Operator Audit: {}",
                    failure.getClass().getSimpleName());
            return false;
        }
    }
}
