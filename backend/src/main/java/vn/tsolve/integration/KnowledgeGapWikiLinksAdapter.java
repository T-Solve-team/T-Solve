package vn.tsolve.integration;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.wiki.service.WikiDocumentTitles;

/**
 * Bridges knowledge-gap's {@link GapWikiLinks} port (AC-005.1, AC-005.3; OD8-A) to wiki's {@link WikiDocumentTitles}
 * read (wiki AC-001.13, AC-001.8), keeping the wiki module independent of knowledge-gap.
 */
@Component
public class KnowledgeGapWikiLinksAdapter implements GapWikiLinks {

    private final WikiDocumentTitles wikiDocumentTitles;

    public KnowledgeGapWikiLinksAdapter(WikiDocumentTitles wikiDocumentTitles) {
        this.wikiDocumentTitles = wikiDocumentTitles;
    }

    @Override
    public Optional<String> wikiPage(UUID accountId, UUID pageId) {
        return wikiDocumentTitles.viewableTitle(accountId, pageId);
    }
}
