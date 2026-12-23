package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.wiki.service.WikiDocumentTitles;

class KnowledgeGapWikiLinksAdapterTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("55240000-0000-0000-0000-000000000001");
    private static final UUID PAGE_ID = UUID.fromString("55240000-0000-0000-0000-000000000002");

    private final WikiDocumentTitles wikiDocumentTitles = mock(WikiDocumentTitles.class);
    private final KnowledgeGapWikiLinksAdapter adapter = new KnowledgeGapWikiLinksAdapter(wikiDocumentTitles);

    @ParameterizedTest
    @MethodSource("wikiTitles")
    void delegatesViewableWikiTitleOrEmpty_AC_005_1_AC_005_3(Optional<String> expected) {
        when(wikiDocumentTitles.viewableTitle(ACCOUNT_ID, PAGE_ID)).thenReturn(expected);

        assertThat(adapter.wikiPage(ACCOUNT_ID, PAGE_ID)).isEqualTo(expected);
        verify(wikiDocumentTitles).viewableTitle(ACCOUNT_ID, PAGE_ID);
        verifyNoMoreInteractions(wikiDocumentTitles);
    }

    private static Stream<Optional<String>> wikiTitles() {
        return Stream.of(Optional.of("VPN Setup Guide"), Optional.empty());
    }
}
