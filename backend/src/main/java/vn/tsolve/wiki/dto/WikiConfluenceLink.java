package vn.tsolve.wiki.dto;

import java.time.Instant;

/** A Space's Confluence link as the Knowledge Manager sees it (AC-009.13); never the API token. */
public record WikiConfluenceLink(
        String spaceKey,
        String email,
        Instant linkedAt,
        String linkedBy,
        boolean pagesChosen,
        Instant lastSyncAt,
        String lastSyncResult,
        String lastSyncErrorCode) {}
