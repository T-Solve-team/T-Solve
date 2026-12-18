package vn.tsolve.knowledgegap.service;

import java.util.Optional;
import java.util.UUID;

public interface GapWikiLinks {
    /** Title of a Wiki page the Account may view (wiki AC-001.8 rules). */
    Optional<String> wikiPage(UUID accountId, UUID pageId);
}
