package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.wiki.service.WikiDocumentTitles;

class KnowledgeGapWikiLinksAdapterTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("55240000-0000-0000-0000-000000000001");
    private static final UUID PAGE_ID = UUID.fromString("55240000-0000-0000-0000-000000000002");

    private final WikiDocumentTitles wikiDocumentTitles = mock(WikiDocumentTitles.class);
    private final KnowledgeGapWikiLinksAdapter adapter = new KnowledgeGapWikiLinksAdapter(wikiDocumentTitles);

    @Test
    void returnsTitleOfAViewableWikiPage_AC_005_1() {
        when(wikiDocumentTitles.viewableTitle(ACCOUNT_ID, PAGE_ID)).thenReturn(Optional.of("VPN Setup Guide"));

        assertThat(adapter.wikiPage(ACCOUNT_ID, PAGE_ID)).contains("VPN Setup Guide");
        verify(wikiDocumentTitles).viewableTitle(ACCOUNT_ID, PAGE_ID);
        verifyNoMoreInteractions(wikiDocumentTitles);
    }

    @Test
    void answersEmptyForAPageTheAccountCannotView_AC_005_3() {
        when(wikiDocumentTitles.viewableTitle(ACCOUNT_ID, PAGE_ID)).thenReturn(Optional.empty());

        assertThat(adapter.wikiPage(ACCOUNT_ID, PAGE_ID)).isEmpty();
        verify(wikiDocumentTitles).viewableTitle(ACCOUNT_ID, PAGE_ID);
        verifyNoMoreInteractions(wikiDocumentTitles);
    }
}
