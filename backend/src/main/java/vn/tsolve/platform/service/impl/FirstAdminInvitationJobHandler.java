package vn.tsolve.platform.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.AccountEmailLookup;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.service.TenantJobHandler;

/**
 * Runs the first-Admin invitation job for the worker (AC-013.17, AC-013.18): the worker calls it inside the new
 * Workspace with the Admin's Account id, and it queues one email to the Admin in the shared outbox, which sends and
 * retries it. The queue call is the last step, so a failure earlier queues nothing and a retry normally does not send
 * twice. Delivery is at-least-once: if JobRunr fails to record the success after the outbox insert, the job runs again
 * and a second email can be queued. A failure is thrown and JobRunr retries the job; JobRunr stores the exception
 * message, so no message or cause carries the address, and the logs hold the two ids only. Exists only in the worker
 * context, where {@link EmailOutboxService} is a bean.
 */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class FirstAdminInvitationJobHandler implements TenantJobHandler {

    public static final String TYPE = "platform.first-admin-invitation";

    private static final Logger log = LoggerFactory.getLogger(FirstAdminInvitationJobHandler.class);

    private static final String SLUG = "{slug}";
    private static final String SUBJECT_PREFIX = "Your T-Solve Workspace ";
    private static final String SUBJECT_SUFFIX = " is ready";
    /** The outbox refuses a longer subject (EmailAddressRules). */
    private static final int MAX_SUBJECT_LENGTH = 255;

    private final TenantContext tenantContext;
    private final AccountEmailLookup emails;
    private final WorkspaceCatalog catalog;
    private final EmailOutboxService outbox;
    private final String siteOriginTemplate;

    public FirstAdminInvitationJobHandler(
            TenantContext tenantContext,
            AccountEmailLookup emails,
            WorkspaceCatalog catalog,
            EmailOutboxService outbox,
            @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String siteOriginTemplate) {
        this.tenantContext = tenantContext;
        this.emails = emails;
        this.catalog = catalog;
        this.outbox = outbox;
        this.siteOriginTemplate = siteOriginTemplate;
    }

    @Override
    public String handlerType() {
        return TYPE;
    }

    @Override
    public void execute(UUID recordId) {
        UUID workspaceId = tenantContext.requireWorkspaceId();
        WorkspaceSummary workspace = catalog.findById(workspaceId)
                .orElseThrow(() -> new IllegalStateException("the Workspace is not in the catalog"));
        String siteAddress = siteAddress(workspace.siteName());
        String adminEmail = emails.emailOf(workspaceId, recordId);

        OutboundEmail message = compose(adminEmail, workspace.companyName(), siteAddress);
        try {
            outbox.queue(message);
        } catch (RuntimeException failure) {
            log.warn(
                    "First-Admin invitation for Workspace {} and Account {} not queued ({})",
                    workspaceId,
                    recordId,
                    failure.getClass().getSimpleName());
            // Only the type travels on: the cause's message may hold the address. JobRunr retries this job.
            throw new InvitationNotQueuedException(failure.getClass().getSimpleName());
        }
        log.info("First-Admin invitation queued for Workspace {} and Account {}", workspaceId, recordId);
    }

    private String siteAddress(String siteName) {
        if (siteOriginTemplate == null || siteOriginTemplate.isBlank() || !siteOriginTemplate.contains(SLUG)) {
            throw new IllegalStateException("TSOLVE_SITE_ORIGIN_TEMPLATE must be set and contain " + SLUG);
        }
        return siteOriginTemplate.strip().replace(SLUG, siteName.strip()).replaceAll("/+$", "");
    }

    private static OutboundEmail compose(String adminEmail, String companyName, String siteAddress) {
        String subject = SUBJECT_PREFIX + subjectName(companyName) + SUBJECT_SUFFIX;
        String bodyText = "Hello,\n\n"
                + "The T-Solve Workspace \"" + companyName
                + "\" has been created for you, and you are its first Admin.\n"
                + "Open the Workspace site: " + siteAddress + "\n"
                + "Sign in with Google, using this email address.\n";
        String address = HtmlUtils.htmlEscape(siteAddress);
        String bodyHtml = "<p>Hello,</p>\n"
                + "<p>The T-Solve Workspace \"" + HtmlUtils.htmlEscape(companyName)
                + "\" has been created for you, and you are its first Admin.</p>\n"
                + "<p>Open the Workspace site: <a href=\"" + address + "\">" + address + "</a></p>\n"
                + "<p>Sign in with Google, using this email address.</p>\n";
        return new OutboundEmail(adminEmail, subject, bodyText, bodyHtml);
    }

    /**
     * The company name for the one-line subject (edge 71e): control characters and line breaks become one space, and the
     * name is cut so the whole subject stays within the outbox limit. The bodies keep the full name.
     */
    private static String subjectName(String companyName) {
        String name = companyName.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}\\s]+", " ").strip();
        int room = MAX_SUBJECT_LENGTH - SUBJECT_PREFIX.length() - SUBJECT_SUFFIX.length();
        if (name.length() > room) {
            int end = room;
            if (Character.isHighSurrogate(name.charAt(end - 1))) {
                end--; // do not leave half of a surrogate pair
            }
            name = name.substring(0, end).strip();
        }
        return name;
    }

    /** The queue call failed; JobRunr retries the job (AC-013.18). Holds no address. */
    public static final class InvitationNotQueuedException extends RuntimeException {
        InvitationNotQueuedException(String reason) {
            super("First-Admin invitation email not queued: " + reason, null, false, false);
        }
    }
}
