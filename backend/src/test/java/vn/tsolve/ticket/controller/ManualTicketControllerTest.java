package vn.tsolve.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.dto.DraftSavedResponse;
import vn.tsolve.ticket.dto.EvidenceUpload;
import vn.tsolve.ticket.dto.ImportResultResponse;
import vn.tsolve.ticket.dto.ManualTicketDraft;
import vn.tsolve.ticket.dto.ManualTicketRequest;
import vn.tsolve.ticket.dto.MessageRef;
import vn.tsolve.ticket.service.ManualTicketService;

class ManualTicketControllerTest {

    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final TSolveUser PM = new TSolveUser(
            UUID.fromString("00000000-0000-0000-0000-000000000010"),
            "pm@example.test",
            "An",
            Set.of(Role.PROJECT_MANAGER));
    private static final String ENTRY_JSON =
            "{\"projectId\":\"" + PROJECT_ID + "\",\"ticketId\":\"ITSUP-1\",\"title\":\"Login fails\"}";

    private final ManualTicketService manualTickets = mock(ManualTicketService.class);
    private final ManualTicketController controller = new ManualTicketController(manualTickets, new ObjectMapper());

    @Test
    @SuppressWarnings("unchecked")
    void createManualTicketParsesEntryAndFilesAndReturns201() {
        ImportResultResponse expected =
                new ImportResultResponse(7L, 1, 0, new MessageRef("MSG32", Map.of("created", 1, "skipped", 0)), null);
        when(manualTickets.create(eq(PM), any(ManualTicketRequest.class), any()))
                .thenReturn(expected);
        MultipartFile file = new MockMultipartFile("files", "screen.png", "image/png", new byte[] {1, 2, 3});

        var response = controller.createManualTicket(ENTRY_JSON, List.of(file), PM, new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isEqualTo(expected);
        ArgumentCaptor<ManualTicketRequest> req = ArgumentCaptor.forClass(ManualTicketRequest.class);
        ArgumentCaptor<List<EvidenceUpload>> uploads = ArgumentCaptor.forClass(List.class);
        verify(manualTickets).create(eq(PM), req.capture(), uploads.capture());
        assertThat(req.getValue().projectId()).isEqualTo(PROJECT_ID);
        assertThat(req.getValue().ticketId()).isEqualTo("ITSUP-1");
        assertThat(uploads.getValue()).singleElement().satisfies(upload -> {
            assertThat(upload.fileName()).isEqualTo("screen.png");
            assertThat(upload.contentType()).isEqualTo("image/png");
            assertThat(upload.size()).isEqualTo(3L);
        });
    }

    @Test
    void createManualTicketPassesEmptyUploadsWhenFilesAreOmitted() {
        ImportResultResponse expected =
                new ImportResultResponse(7L, 1, 0, new MessageRef("MSG32", Map.of("created", 1, "skipped", 0)), null);
        when(manualTickets.create(eq(PM), any(ManualTicketRequest.class), eq(List.of())))
                .thenReturn(expected);

        var response = controller.createManualTicket(ENTRY_JSON, null, PM, new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verify(manualTickets).create(eq(PM), any(ManualTicketRequest.class), eq(List.of()));
    }

    @Test
    void saveManualTicketDraftDelegatesAndReturns200() {
        DraftSavedResponse expected = new DraftSavedResponse(42L, Instant.EPOCH, new MessageRef("MSG41", Map.of()));
        when(manualTickets.saveDraft(eq(PM), any(ManualTicketRequest.class), eq(List.of())))
                .thenReturn(expected);

        var response = controller.saveManualTicketDraft(ENTRY_JSON, null, PM, new MockHttpServletRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(expected);
    }

    @Test
    void getManualTicketDraftDelegatesAndReturns200() {
        ManualTicketDraft draft = new ManualTicketDraft(
                42L,
                PROJECT_ID,
                "ITSUP-1",
                "Title",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                Instant.EPOCH,
                List.of());
        when(manualTickets.getDraft(PM, 42L)).thenReturn(draft);

        var response = controller.getManualTicketDraft(42L, PM);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(draft);
    }

    static Stream<Arguments> unreadableEntries() {
        BiConsumer<ManualTicketController, String> create =
                (c, json) -> c.createManualTicket(json, null, PM, new MockHttpServletRequest());
        BiConsumer<ManualTicketController, String> saveDraft =
                (c, json) -> c.saveManualTicketDraft(json, null, PM, new MockHttpServletRequest());
        return Stream.of(
                Arguments.of(create, "null"),
                Arguments.of(create, "{invalid"),
                Arguments.of(saveDraft, "null"),
                Arguments.of(saveDraft, "{invalid"));
    }

    @ParameterizedTest
    @MethodSource("unreadableEntries")
    void rejectsNullOrMalformedEntryJsonWithoutCallingService(
            BiConsumer<ManualTicketController, String> call, String json) {
        assertThatThrownBy(() -> call.accept(controller, json)).isInstanceOf(HttpMessageNotReadableException.class);
        verifyNoInteractions(manualTickets);
    }
}
