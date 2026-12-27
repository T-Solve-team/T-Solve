package vn.tsolve.worker.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.exception.InvalidOutboundEmailException;

public interface EmailOutboxService {
    UUID queue(OutboundEmail email);

    /** The Jobs outbox stores all emails in one transaction or stores none. */
    default void queueAll(List<OutboundEmail> emails) {
        emails.forEach(this::queue);
    }

    /** Only platform and console may send without a Workspace. Tenant-only adapters reject these calls. */
    default UUID queuePlatform(OutboundEmail email) {
        throw new InvalidOutboundEmailException();
    }
}
