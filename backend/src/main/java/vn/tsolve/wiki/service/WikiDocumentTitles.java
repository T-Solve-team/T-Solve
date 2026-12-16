package vn.tsolve.wiki.service;

import java.util.Optional;
import java.util.UUID;

/** Read-only title lookup for a Wiki document under AC-001.8's view rule (AC-001.13). */
public interface WikiDocumentTitles {

    /** Title of the Wiki document when the Account can view it under AC-001.8 (AC-001.13), or empty otherwise. */
    Optional<String> viewableTitle(UUID accountId, UUID documentId);
}
