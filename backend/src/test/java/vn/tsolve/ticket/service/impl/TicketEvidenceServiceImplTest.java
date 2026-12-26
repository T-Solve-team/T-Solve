package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.platform.service.FileStorage;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketEvidence;
import vn.tsolve.ticket.exception.StorageUnavailableException;
import vn.tsolve.ticket.repository.TicketEvidenceRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;

class TicketEvidenceServiceImplTest {

    private static final UUID CALLER = UUID.randomUUID();
    private static final UUID TICKET = UUID.randomUUID();
    private static final UUID FILE = UUID.randomUUID();

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketOpenAccess access = mock(TicketOpenAccess.class);
    private final TicketEvidenceRepository evidence = mock(TicketEvidenceRepository.class);
    private final FileStorage storage = mock(FileStorage.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<FileStorage> provider = mock(ObjectProvider.class);

    private final TicketEvidenceServiceImpl service =
            new TicketEvidenceServiceImpl(tickets, access, evidence, provider);

    @ParameterizedTest
    @CsvSource({"screen.PNG, image/png", "trace.log, text/plain", "legacy.bin, application/octet-stream"})
    void AC_008_12_BUG_625_usesExtensionOverStoredType(String name, String type) {
        allowFile(name, "key");
        byte[] bytes = {1, 2, 3};
        when(provider.getIfAvailable()).thenReturn(storage);
        when(storage.read("key")).thenReturn(new ByteArrayInputStream(bytes));

        var file = service.download(CALLER, TICKET, FILE);

        assertThat(file.fileName()).isEqualTo(name);
        assertThat(file.contentType()).isEqualTo(type);
        assertThat(file.content()).containsExactly(bytes);
    }

    @Test
    void AC_008_13_BUG_625_deniesBeforeEvidenceLookup() {
        Ticket ticket = mock(Ticket.class);
        when(tickets.findForReviewDetail(TICKET)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.download(CALLER, TICKET, FILE)).isInstanceOf(AccessDeniedException.class);
        verify(access).mayOpen(CALLER, ticket);
        verifyNoInteractions(evidence, provider, storage);
    }

    @Test
    void AC_008_13_BUG_625_unknownTicket() {
        assertNotFound();
        verifyNoInteractions(access, evidence, provider, storage);
    }

    @Test
    void AC_008_13_BUG_625_otherTicketsEvidence() {
        allowTicket();
        when(evidence.findByIdAndTicketId(FILE, TICKET)).thenReturn(Optional.empty());

        assertNotFound();
        verify(evidence).findByIdAndTicketId(FILE, TICKET);
        verifyNoInteractions(provider, storage);
    }

    @Test
    void AC_008_14_BUG_625_missingStorage() {
        allowFile("file.pdf", "key");
        assertUnavailable();
    }

    @Test
    void AC_008_14_BUG_625_missingKey() {
        allowFile("file.pdf", null);
        when(provider.getIfAvailable()).thenReturn(storage);
        assertUnavailable();
        verifyNoInteractions(storage);
    }

    @Test
    void AC_008_14_BUG_625_failedReadClosesStream() throws IOException {
        allowFile("file.pdf", "key");
        when(provider.getIfAvailable()).thenReturn(storage);
        InputStream stream = mock(InputStream.class);
        when(storage.read("key")).thenReturn(stream);
        when(stream.readAllBytes()).thenThrow(new IOException());

        assertUnavailable();
        verify(stream).close();
    }

    private void allowTicket() {
        Ticket ticket = mock(Ticket.class);
        when(ticket.getId()).thenReturn(TICKET);
        when(tickets.findForReviewDetail(TICKET)).thenReturn(Optional.of(ticket));
        when(access.mayOpen(CALLER, ticket)).thenReturn(true);
    }

    private void allowFile(String name, String key) {
        allowTicket();
        when(evidence.findByIdAndTicketId(FILE, TICKET))
                .thenReturn(Optional.of(TicketEvidence.of(TICKET, name, "text/html", 3, key)));
    }

    private void assertNotFound() {
        var error = catchThrowableOfType(() -> service.download(CALLER, TICKET, FILE), NotFoundException.class);
        assertThat(error.getCode()).isEqualTo("MSG04");
    }

    private void assertUnavailable() {
        var error =
                catchThrowableOfType(() -> service.download(CALLER, TICKET, FILE), StorageUnavailableException.class);
        assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(error.getCode()).isEqualTo("MSG06");
    }
}
