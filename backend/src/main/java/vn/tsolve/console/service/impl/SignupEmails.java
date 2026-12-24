package vn.tsolve.console.service.impl;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.util.UriUtils;
import vn.tsolve.platform.web.HostClassifier;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

/**
 * Call after the catalog transaction commits. Approval sends only the platform's first-Admin invitation
 * (AC-003.2). Failed provisioning sends no email (AC-003.5).
 */
final class SignupEmails {
    private static final Logger LOG = LoggerFactory.getLogger(SignupEmails.class);
    private final EmailOutboxService outbox;
    private final String baseUrl;

    SignupEmails(EmailOutboxService outbox, String template) {
        this.outbox = outbox;
        this.baseUrl = "https://" + HostClassifier.fromTemplate(template).baseDomain();
    }

    boolean queueCode(String email, String code, String token) {
        return queue(
                "code",
                email,
                code + " is your T-Solve verification code",
                "Your T-Solve verification code is " + code + ".\n\nVerify your email using this link:\n" + baseUrl
                        + "/api/v1/signups/links/" + token);
    }

    boolean queueReceived(String email, String siteName) {
        return queue(
                "received",
                email,
                "We received your sign-up",
                "We received your sign-up for the T-Solve site " + siteName
                        + ". Your request is waiting for approval.");
    }

    boolean queueRejected(String email, String companyName, String reason) {
        String link = baseUrl + "/signup#company=" + UriUtils.encode(companyName, StandardCharsets.UTF_8) + "&email="
                + UriUtils.encode(email, StandardCharsets.UTF_8);
        return queue(
                "rejected",
                email,
                "Your T-Solve sign-up was not approved",
                "Your T-Solve sign-up was not approved for the following reason:\n\n" + reason
                        + "\n\nSign up again using this link:\n" + link);
    }

    private boolean queue(String kind, String email, String subject, String body) {
        try {
            outbox.queuePlatform(new OutboundEmail(email, subject, body, null));
            return true;
        } catch (RuntimeException failure) {
            // The exception message may contain the recipient or verification credentials.
            LOG.warn(
                    "Could not queue T-Solve sign-up email ({}): {}",
                    kind,
                    failure.getClass().getSimpleName());
            return false;
        }
    }
}
