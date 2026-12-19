package vn.tsolve.worker.service;

import java.util.UUID;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;

public interface EmailOutboxService {
    UUID queue(OutboundEmail email);

    /** Queues platform and platform-console mail outside any Workspace. */
    default UUID queuePlatform(OutboundEmail email) {
        throw new EmailOutboxUnavailableException();
    }
}
