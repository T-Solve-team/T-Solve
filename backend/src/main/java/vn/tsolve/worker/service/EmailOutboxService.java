package vn.tsolve.worker.service;

import java.util.UUID;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.exception.InvalidOutboundEmailException;

public interface EmailOutboxService {
    UUID queue(OutboundEmail email);

    /** Only platform and console may send without a Workspace. Tenant-only adapters reject these calls. */
    default UUID queuePlatform(OutboundEmail email) {
        throw new InvalidOutboundEmailException();
    }
}
