package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.wiki.repository.AccessRepository;

class WikiDocumentTitlesImplTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("55230000-0000-0000-0000-000000000001");
    private static final UUID DOCUMENT_ID = UUID.fromString("55230000-0000-0000-0000-000000000002");

    private final AccessRepository repository = mock(AccessRepository.class);
    private final WikiDocumentTitlesImpl service = new WikiDocumentTitlesImpl(repository);

    @Test
    void answersEmptyForNullArgumentsWithoutQuery_AC_001_13() {
        assertThat(service.viewableTitle(null, DOCUMENT_ID)).isEmpty();
        assertThat(service.viewableTitle(ACCOUNT_ID, null)).isEmpty();
        assertThat(service.viewableTitle(null, null)).isEmpty();

        verifyNoInteractions(repository);
    }

    @Test
    void delegatesToTheViewRule_AC_001_13() {
        when(repository.findViewableTitle(ACCOUNT_ID, DOCUMENT_ID)).thenReturn(Optional.of("VPN Setup Guide"));

        assertThat(service.viewableTitle(ACCOUNT_ID, DOCUMENT_ID)).contains("VPN Setup Guide");

        UUID hiddenDocumentId = UUID.fromString("55230000-0000-0000-0000-000000000003");
        when(repository.findViewableTitle(ACCOUNT_ID, hiddenDocumentId)).thenReturn(Optional.empty());

        assertThat(service.viewableTitle(ACCOUNT_ID, hiddenDocumentId)).isEmpty();
        verify(repository).findViewableTitle(ACCOUNT_ID, DOCUMENT_ID);
        verify(repository).findViewableTitle(ACCOUNT_ID, hiddenDocumentId);
        verifyNoMoreInteractions(repository);
    }
}
