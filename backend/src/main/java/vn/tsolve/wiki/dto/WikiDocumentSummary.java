package vn.tsolve.wiki.dto;

import java.time.Instant;
import java.util.UUID;
import vn.tsolve.wiki.entity.WikiDocument.IndexStatus;
import vn.tsolve.wiki.entity.WikiDocumentSource;
import vn.tsolve.wiki.entity.WikiDocumentType;

public record WikiDocumentSummary(
        UUID documentId,
        String title,
        UUID spaceId,
        String spaceName,
        UUID folderId,
        String folderName,
        String visibility,
        WikiDocumentType documentType,
        String owner,
        Instant updatedAt,
        IndexStatus indexStatus,
        String indexError,
        WikiDocumentSource source,
        String sourceUrl,
        boolean notAtSource) {}
