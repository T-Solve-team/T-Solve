package vn.tsolve.wiki.service;

import java.util.UUID;
import vn.tsolve.wiki.dto.ChooseWikiConfluencePagesRequest;
import vn.tsolve.wiki.dto.LinkWikiConfluenceRequest;
import vn.tsolve.wiki.dto.ReplaceWikiConfluenceCredentialRequest;
import vn.tsolve.wiki.dto.WikiConfluenceLink;
import vn.tsolve.wiki.dto.WikiConfluencePages;

/** A Space's link to a Confluence space (STORY-009), managed by the Space's Knowledge Manager. */
public interface WikiConfluenceService {
    WikiConfluenceLink link(UUID userId, UUID spaceId, LinkWikiConfluenceRequest request);

    WikiConfluenceLink replaceCredential(UUID userId, UUID spaceId, ReplaceWikiConfluenceCredentialRequest request);

    void unlink(UUID userId, UUID spaceId);

    /** The page tree as Confluence has it now, with the saved selection (AC-009.26). */
    WikiConfluencePages listPages(UUID userId, UUID spaceId);

    /** Saves the selection and queues a synchronisation (AC-009.27). */
    void choosePages(UUID userId, UUID spaceId, ChooseWikiConfluencePagesRequest request);

    /** "Sync now" (AC-009.5, AC-009.6). */
    void requestSync(UUID userId, UUID spaceId);

    /** The recurring run for the bound Workspace: reserves and queues every syncable linked Space (AC-009.5). */
    void queueRecurringSyncs();
}
