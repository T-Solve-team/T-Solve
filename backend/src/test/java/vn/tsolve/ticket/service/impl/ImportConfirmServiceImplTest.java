package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.ticket.dto.AiFinding;
import vn.tsolve.ticket.dto.ImportResultResponse;
import vn.tsolve.ticket.dto.MessageRef;
import vn.tsolve.ticket.entity.ImportBatch;
import vn.tsolve.ticket.entity.ImportBatchStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.entity.PreviewRowStatus;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsPublishedEvent;
import vn.tsolve.ticket.repository.ImportBatchRepository;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.ProjectAccess;

class ImportConfirmServiceImplTest {

    private static final String PM = "pm@company.vn";
    private static final long PREVIEW = 42L;
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ImportPreviewRepository previews = mock(ImportPreviewRepository.class);
    private final ImportPreviewRowRepository rows = mock(ImportPreviewRowRepository.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketDecisionRepository decisions = mock(TicketDecisionRepository.class);
    private final ImportBatchRepository batches = mock(ImportBatchRepository.class);
    private final ImportBatchRecorder recorder = mock(ImportBatchRecorder.class);
    private final ProjectAccess projects = mock(ProjectAccess.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final List<String> transactions = new ArrayList<>();

    /** Runs the callback like a real transaction would, and records whether it committed or rolled back. */
    private final PlatformTransactionManager txManager = new PlatformTransactionManager() {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            transactions.add("commit");
        }

        @Override
        public void rollback(TransactionStatus status) {
            transactions.add("rollback");
        }
    };

    private final ImportConfirmServiceImpl service = new ImportConfirmServiceImpl(
            previews,
            rows,
            tickets,
            decisions,
            batches,
            recorder,
            projects,
            events,
            txManager,
            mock(vn.tsolve.common.audit.AuditService.class));

    private static ImportPreviewRow row(int rowNo, String ticketId, String author, String date) {
        return new ImportPreviewRow(
                PREVIEW,
                rowNo,
                new ImportPreviewRow.Values(
                        " " + ticketId + " ",
                        " Login fails ",
                        "Long story",
                        author,
                        date,
                        " Error 500 ",
                        "Bad token",
                        "Restart",
                        null,
                        "All users"),
                List.of(),
                ImportType.WITH_SOLUTION);
    }

    @BeforeEach
    void setUp() {
        ImportPreview preview = new ImportPreview(
                PM, PROJECT, TicketSource.CSV, ImportType.WITH_SOLUTION, "tickets.csv", Instant.EPOCH);
        ReflectionTestUtils.setField(preview, "id", PREVIEW);
        when(previews.findByIdAndOwner(eq(PREVIEW), anyString()))
                .thenAnswer(call -> PM.equals(call.getArgument(1)) ? Optional.of(preview) : Optional.empty());
        when(previews.lockByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.of(preview));
        when(projects.managesActive(PM, PROJECT)).thenReturn(true);
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID))
                .thenReturn(List.of(row(1, "T-1", " Anh ", "2026-10-01"), row(3, "T-3", null, null)));
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.ERROR)).thenReturn(2L);
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.REMOVED))
                .thenReturn(1L);
        when(projects.isActive(PROJECT)).thenReturn(true);
        when(tickets.findExistingTicketIds(anyCollection())).thenReturn(Set.of());
        when(batches.save(any(ImportBatch.class))).thenAnswer(call -> {
            ImportBatch b = call.getArgument(0);
            ReflectionTestUtils.setField(b, "id", 7L);
            return b;
        });
        AtomicLong ids = new AtomicLong(100);
        when(tickets.saveAll(anyCollection())).thenAnswer(call -> {
            List<Ticket> saved = new ArrayList<>(call.getArgument(0));
            saved.forEach(t -> ReflectionTestUtils.setField(t, "id", new UUID(0, ids.incrementAndGet())));
            return saved;
        });
    }

    @SuppressWarnings("unchecked")
    private List<Ticket> savedTickets() {
        ArgumentCaptor<List<Ticket>> captor = ArgumentCaptor.forClass(List.class);
        verify(tickets).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void confirmSavesTicketsDecisionsBatchEventMsg32_AC_004_1_AC_004_2_AC_004_3_AC_004_4_AC_004_10_AC_016_1() {
        doAnswer(call -> {
                    transactions.add("event");
                    return null;
                })
                .when(events)
                .publishEvent(any(Object.class));

        ImportResultResponse result = service.confirm(PM, PREVIEW);

        List<Ticket> saved = savedTickets();
        assertThat(saved).extracting(Ticket::getTicketId).containsExactly("T-1", "T-3");
        Ticket first = saved.get(0);
        assertThat(first.getProjectId()).isEqualTo(PROJECT);
        assertThat(first.getSource()).isEqualTo(TicketSource.CSV);
        assertThat(first.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        assertThat(first.getTitle()).isEqualTo("Login fails");
        assertThat(first.getDescription()).isEqualTo("Long story");
        assertThat(first.getWriter()).isEqualTo("Anh");
        assertThat(first.getResolvedDate()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(first.getSolution())
                .isEqualTo(new Ticket.Solution("Error 500", "Bad token", "Restart", null, "All users"));
        assertThat(saved.get(1).getWriter()).isNull();
        assertThat(saved.get(1).getResolvedDate()).isNull();
        assertThat(saved).allMatch(t -> t.getImportBatchId() == 7L);

        ArgumentCaptor<List<TicketDecision>> decisionCaptor = ArgumentCaptor.forClass(List.class);
        verify(decisions).saveAll(decisionCaptor.capture());
        assertThat(decisionCaptor.getValue())
                .extracting(TicketDecision::getTicketId)
                .containsExactly(new UUID(0, 101), new UUID(0, 102));
        assertThat(decisionCaptor.getValue())
                .allMatch(d -> d.getReviewer().equals(PM) && d.getDecision() == TicketDecision.Decision.APPROVED);

        ArgumentCaptor<ImportBatch> batch = ArgumentCaptor.forClass(ImportBatch.class);
        verify(batches).save(batch.capture());
        ImportBatch b = batch.getValue();
        assertThat(b.getStatus()).isEqualTo(ImportBatchStatus.COMPLETED);
        assertThat(b.getProjectId()).isEqualTo(PROJECT);
        assertThat(b.getPerformedBy()).isEqualTo(PM);
        assertThat(b.getSource()).isEqualTo(TicketSource.CSV);
        assertThat(b.getFileName()).isEqualTo("tickets.csv");
        assertThat(b.getPublishedCount()).isEqualTo(2);
        assertThat(b.getErrorCount()).isEqualTo(2);
        assertThat(b.getRemovedCount()).isEqualTo(1);

        assertThat(result.importBatchId()).isEqualTo(7L);
        assertThat(result.created()).isEqualTo(2);
        assertThat(result.skipped()).isEqualTo(3);
        assertThat(result.message()).isEqualTo(new MessageRef("MSG32", Map.of("created", 2, "skipped", 3L)));
        verify(previews).deleteById(PREVIEW);
        verify(events).publishEvent(new TicketsPublishedEvent(List.of(new UUID(0, 101), new UUID(0, 102))));
        verify(rows, never()).countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.NEEDS_SOLUTION);
        assertThat(transactions).containsExactly("event", "commit");
    }

    @Test
    void storesEmptyOptionalSectionsAsNull_AC_002_2() {
        ImportPreviewRow row = new ImportPreviewRow(
                PREVIEW,
                1,
                new ImportPreviewRow.Values(
                        "T-1", "Login fails", null, null, null, "", "Bad token", "Restart", "  ", " \t "),
                List.of(),
                ImportType.WITH_SOLUTION);
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID)).thenReturn(List.of(row));

        service.confirm(PM, PREVIEW);

        assertThat(savedTickets().get(0).getSolution())
                .isEqualTo(new Ticket.Solution(null, "Bad token", "Restart", null, null));
    }

    @Test
    void rejectsPreviewWithoutValidRows_AC_004_5() {
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID)).thenReturn(List.of());

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("MSG30");
        verify(tickets, never()).saveAll(anyCollection());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
    }

    @ParameterizedTest
    @CsvSource({"false, true, CONFLICT, MSG40", "false, false, CONFLICT, MSG40", "true, false, FORBIDDEN, MSG08"})
    void confirmChecksActiveProjectBeforeManagement_AC_004_6_AC_004_11(
            boolean active, boolean managed, HttpStatus status, String code) {
        when(projects.isActive(PROJECT)).thenReturn(active);
        when(projects.managesActive(PM, PROJECT)).thenReturn(managed);

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(status);
        assertThat(e.getCode()).isEqualTo(code);
        verify(tickets, never()).saveAll(anyCollection());
        verify(batches, never()).save(any());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
        assertThat(transactions).isEmpty();
    }

    @Test
    void failsWholeConfirmWhenATicketIdWasTakenMeanwhile_AC_004_7() {
        when(tickets.findExistingTicketIds(anyCollection())).thenReturn(Set.of("T-3"));

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("MSG33");
        verify(tickets, never()).saveAll(anyCollection());
        assertThat(transactions).containsExactly("rollback");
        ArgumentCaptor<String> error = ArgumentCaptor.forClass(String.class);
        verify(recorder).recordFailed(any(ImportPreview.class), any(), error.capture());
        assertThat(error.getValue()).contains("MSG33").doesNotContain("T-3");
    }

    static Stream<Arguments> confirmSaveFailures() {
        return Stream.of(
                Arguments.of(
                        new DataIntegrityViolationException(
                                "uq_ticket_ticket_id", new SQLException("duplicate key value", "23505")),
                        HttpStatus.CONFLICT,
                        "TicketIdTaken: MSG33"),
                Arguments.of(
                        new QueryTimeoutException("statement timeout"),
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "QueryTimeoutException: MSG33"));
    }

    @ParameterizedTest
    @MethodSource("confirmSaveFailures")
    void savingFailureImportsNothingAndRecordsAFailedBatch_AC_004_7_AC_004_8(
            RuntimeException failure, HttpStatus status, String recorded) {
        when(tickets.saveAll(anyCollection())).thenThrow(failure);

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(status);
        assertThat(e.getCode()).isEqualTo("MSG33");
        assertThat(transactions).containsExactly("rollback");
        ArgumentCaptor<ImportBatchRecorder.Counts> counts = ArgumentCaptor.forClass(ImportBatchRecorder.Counts.class);
        ArgumentCaptor<String> error = ArgumentCaptor.forClass(String.class);
        verify(recorder).recordFailed(any(ImportPreview.class), counts.capture(), error.capture());
        assertThat(counts.getValue()).isEqualTo(new ImportBatchRecorder.Counts(2, 1));
        assertThat(error.getValue()).isEqualTo(recorded);
        verify(previews, never()).deleteById(PREVIEW);
    }

    @Test
    void failureToRecordTheFailedBatchStillAnswersMsg33_AC_004_8() {
        when(tickets.saveAll(anyCollection())).thenThrow(new QueryTimeoutException("statement timeout"));
        doThrow(new IllegalStateException("database down")).when(recorder).recordFailed(any(), any(), anyString());

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getCode()).isEqualTo("MSG33");
    }

    @Test
    void rejectsAnotherUsersPreview_AC_004_9() {
        assertThatThrownBy(() -> service.confirm("other@company.vn", PREVIEW)).isInstanceOf(NotFoundException.class);
        verify(tickets, never()).saveAll(anyCollection());
    }

    @Test
    void secondConfirmOfTheSamePreviewIsNotFoundWithoutAFailedBatch_AC_004_12() {
        // the first Confirm held the lock and deleted the preview before this one got it
        when(previews.lockByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirm(PM, PREVIEW)).isInstanceOf(NotFoundException.class);

        verify(tickets, never()).saveAll(anyCollection());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
        assertThat(transactions).containsExactly("rollback");
    }

    @Test
    void validRowsAreReadAgainUnderTheLock_AC_004_12() {
        // a remove-rows that finished while this Confirm waited for the lock leaves no Valid row
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID))
                .thenReturn(List.of(row(1, "T-1", null, null)))
                .thenReturn(List.of());

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getCode()).isEqualTo("MSG30");
        verify(tickets, never()).saveAll(anyCollection());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
    }

    // --- Confirm of a file without Solutions (STORY-014) ---

    /** The preview becomes a file without Solutions; its Error count stays the 2 of setUp unless changed. */
    private void fileWithoutSolutions() {
        ImportPreview preview = new ImportPreview(
                PM, PROJECT, TicketSource.CSV, ImportType.WITHOUT_SOLUTION, "tickets.csv", Instant.EPOCH);
        ReflectionTestUtils.setField(preview, "id", PREVIEW);
        when(previews.findByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.of(preview));
        when(previews.lockByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.of(preview));
    }

    /** The second row has no Valid row left: it is still MSG_NEW_4, not MSG30. */
    @ParameterizedTest
    @CsvSource({"2, 3, 2, 5", "0, 4, 0, 4"})
    void rejectsAFileWithoutSolutionsWhoseRowsAreNotReady_AC_014_1(
            long errors, long needsSolution, int valid, long count) {
        fileWithoutSolutions();
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.ERROR)).thenReturn(errors);
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.NEEDS_SOLUTION))
                .thenReturn(needsSolution);
        List<ImportPreviewRow> validRows = Stream.iterate(1, n -> n + 1)
                .limit(valid)
                .map(n -> row(n, "T-" + n, null, null))
                .toList();
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID)).thenReturn(validRows);

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("MSG_NEW_4");
        assertThat(e.getParams()).containsEntry("count", count);
        verify(tickets, never()).saveAll(anyCollection());
        verify(batches, never()).save(any());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
        assertThat(transactions).isEmpty();
    }

    @Test
    void rowsThatStopBeingReadyWhileWaitingForTheLockAreCaughtAgain_AC_014_1() {
        // a remove or fill finished between the first check and the lock: the check runs again inside
        fileWithoutSolutions();
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.ERROR))
                .thenReturn(0L)
                .thenReturn(1L);
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.NEEDS_SOLUTION))
                .thenReturn(0L);

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getCode()).isEqualTo("MSG_NEW_4");
        verify(tickets, never()).saveAll(anyCollection());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
        assertThat(transactions).containsExactly("rollback");
    }

    @Test
    void aFileWithoutSolutionsWithEveryRowRemovedIsMsg30_AC_014_1() {
        fileWithoutSolutions();
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.ERROR)).thenReturn(0L);
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID)).thenReturn(List.of());

        MessageCodeException e = catchThrowableOfType(() -> service.confirm(PM, PREVIEW), MessageCodeException.class);

        assertThat(e.getCode()).isEqualTo("MSG30");
    }

    @Test
    void importsAFileWithoutSolutionsWhoseRowsAreAllValidOrRemoved_AC_014_2() {
        fileWithoutSolutions();
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.ERROR)).thenReturn(0L);

        ImportResultResponse result = service.confirm(PM, PREVIEW);

        assertThat(result.created()).isEqualTo(2);
        assertThat(savedTickets()).extracting(Ticket::getStatus).containsOnly(TicketStatus.PUBLISHED);
        assertThat(transactions).containsExactly("commit");
    }

    @Test
    void aConfirmThatCommitsBetweenTheReadsOfASecondConfirmMakesIt404_BUG_292() {
        // the first Confirm commits after the second read the preview: its rows and the preview are gone
        ImportPreview preview = previews.findByIdAndOwner(PREVIEW, PM).orElseThrow();
        when(previews.findByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.of(preview), Optional.empty());
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID)).thenReturn(List.of());

        assertThatThrownBy(() -> service.confirm(PM, PREVIEW)).isInstanceOf(NotFoundException.class);
        verify(recorder, never()).recordFailed(any(), any(), anyString());
    }

    // STORY-017: publish one row of a preview of a file without Solutions (KAN-373)

    private static final int ROW = 5;

    private ImportPreviewRow publishable;

    /** A preview of a file without Solutions with one row whose Solution is written. */
    private ImportPreview withoutSolutions(TicketSource source) {
        ImportPreview preview =
                new ImportPreview(PM, PROJECT, source, ImportType.WITHOUT_SOLUTION, "no-solution.csv", Instant.EPOCH);
        ReflectionTestUtils.setField(preview, "id", PREVIEW);
        when(previews.findByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.of(preview));
        when(previews.lockByIdAndOwner(PREVIEW, PM)).thenReturn(Optional.of(preview));
        publishable = new ImportPreviewRow(
                PREVIEW,
                ROW,
                new ImportPreviewRow.Values(
                        " T-5 ", " Printer jam ", "Paper", " Binh ", "2026-10-02", null, null, null, null, null),
                List.of(),
                ImportType.WITHOUT_SOLUTION);
        publishable.fillSolution("Jam", "Roller", "Clean roller", null, "Floor 2");
        when(rows.findById(new ImportPreviewRow.Id(PREVIEW, ROW))).thenReturn(Optional.of(publishable));
        return preview;
    }

    @ParameterizedTest
    @EnumSource(names = {"CSV", "JIRA_IMPORT"})
    void publishesTheRowInItsOwnBatchKeepsPreviewAndPublishesEvent_AC_017_1_AC_017_2_AC_017_3(TicketSource source) {
        withoutSolutions(source);

        ImportResultResponse result = service.publishRow(PM, PREVIEW, ROW);

        Ticket ticket = savedTickets().get(0);
        assertThat(savedTickets()).hasSize(1);
        assertThat(ticket.getTicketId()).isEqualTo("T-5");
        assertThat(ticket.getSource()).isEqualTo(source);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        assertThat(ticket.getWriter()).isEqualTo("Binh");
        assertThat(ticket.getSolution())
                .isEqualTo(new Ticket.Solution("Jam", "Roller", "Clean roller", null, "Floor 2"));
        assertThat(ticket.getImportBatchId()).isEqualTo(7L);
        ArgumentCaptor<ImportBatch> batch = ArgumentCaptor.forClass(ImportBatch.class);
        verify(batches).save(batch.capture());
        assertThat(batch.getValue().getStatus()).isEqualTo(ImportBatchStatus.COMPLETED);
        assertThat(batch.getValue().getSource()).isEqualTo(source);
        assertThat(batch.getValue().getPublishedCount()).isEqualTo(1);
        assertThat(batch.getValue().getErrorCount()).isZero();
        assertThat(batch.getValue().getRemovedCount()).isZero();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TicketDecision>> decision = ArgumentCaptor.forClass(List.class);
        verify(decisions).saveAll(decision.capture());
        assertThat(decision.getValue())
                .singleElement()
                .matches(d -> d.getTicketId().equals(ticket.getId())
                        && d.getReviewer().equals(PM));
        verify(rows).delete(publishable);
        verify(previews, never()).deleteById(any());
        verify(rows, never()).deleteAll(any());
        verify(events).publishEvent(new TicketsPublishedEvent(List.of(new UUID(0, 101))));
        assertThat(result.created()).isEqualTo(1);
        assertThat(result.skipped()).isZero();
        assertThat(result.message()).isEqualTo(new MessageRef("MSG32", Map.of("created", 1, "skipped", 0L)));
        assertThat(transactions).containsExactly("commit");
    }

    /** The row as the AI fill job leaves it, with a finding and not opened. */
    private void aiDraftedRow(TicketSource source) {
        withoutSolutions(source);
        ReflectionTestUtils.setField(publishable, "status", PreviewRowStatus.NEEDS_SOLUTION);
        publishable.storeAiDraft(
                new ImportPreviewRow.Sections("Slow", "Worn belt", "Replace the belt", null, null),
                List.of(new AiFinding("HOST_NAME", "SYMPTOMS", "srv•••", null)),
                true);
        when(rows.findByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.VALID)).thenReturn(List.of(publishable));
        when(rows.countByIdPreviewIdAndStatus(PREVIEW, PreviewRowStatus.ERROR)).thenReturn(0L);
    }

    @SuppressWarnings("unchecked")
    private void assertPublishedAsAnyValidRow() {
        Ticket ticket = savedTickets().get(0);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        assertThat(ticket.getSolution())
                .isEqualTo(new Ticket.Solution("Slow", "Worn belt", "Replace the belt", null, null));
        ArgumentCaptor<List<TicketDecision>> decision = ArgumentCaptor.forClass(List.class);
        verify(decisions).saveAll(decision.capture());
        assertThat(decision.getValue())
                .singleElement()
                .matches(d -> d.getReviewer().equals(PM) && d.getDecision() == TicketDecision.Decision.APPROVED);
    }

    static Stream<Arguments> publications() {
        Consumer<ImportConfirmServiceImpl> confirm = s -> s.confirm(PM, PREVIEW);
        Consumer<ImportConfirmServiceImpl> publishRow = s -> s.publishRow(PM, PREVIEW, ROW);
        return Stream.of(TicketSource.CSV, TicketSource.JIRA_IMPORT)
                .flatMap(source -> Stream.of(Arguments.of(source, confirm), Arguments.of(source, publishRow)));
    }

    @ParameterizedTest
    @MethodSource("publications")
    void confirmFinishAndPublishOneRowSaveAnAiDraftedRowAsAnyValidRow_AC_018_15(
            TicketSource source, Consumer<ImportConfirmServiceImpl> publication) {
        aiDraftedRow(source);

        publication.accept(service);

        assertPublishedAsAnyValidRow();
    }

    @Test
    void rejectsAPreviewOfAFileWithSolutions_AC_017_4() {
        when(rows.findById(new ImportPreviewRow.Id(PREVIEW, 1))).thenReturn(Optional.of(row(1, "T-1", null, null)));

        assertThatThrownBy(() -> service.publishRow(PM, PREVIEW, 1))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verify(tickets, never()).saveAll(anyCollection());
        verify(batches, never()).save(any());
    }

    @Test
    void rejectsARowThatIsNotValid_AC_017_4() {
        withoutSolutions(TicketSource.CSV);
        publishable.remove();

        assertThatThrownBy(() -> service.publishRow(PM, PREVIEW, ROW))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verify(tickets, never()).saveAll(anyCollection());
        verify(batches, never()).save(any());
    }

    @Test
    void rejectsATakenTicketIdWithoutAFailedBatch_AC_017_5() {
        withoutSolutions(TicketSource.CSV);
        when(tickets.findExistingTicketIds(anyCollection())).thenReturn(Set.of("T-5"));

        MessageCodeException e =
                catchThrowableOfType(() -> service.publishRow(PM, PREVIEW, ROW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getCode()).isEqualTo("MSG33");
        verify(batches, never()).save(any());
        verify(recorder, never()).recordFailed(any(), any(), anyString());
        verify(rows, never()).delete(any());
    }

    @ParameterizedTest
    @CsvSource({"false, true, CONFLICT, MSG40", "true, false, FORBIDDEN, MSG08"})
    void publishRowChecksActiveProjectThenManagement_AC_017_6(
            boolean active, boolean managed, HttpStatus status, String code) {
        withoutSolutions(TicketSource.CSV);
        when(projects.isActive(PROJECT)).thenReturn(active);
        when(projects.managesActive(PM, PROJECT)).thenReturn(managed);

        MessageCodeException e =
                catchThrowableOfType(() -> service.publishRow(PM, PREVIEW, ROW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(status);
        assertThat(e.getCode()).isEqualTo(code);
        verify(batches, never()).save(any());
    }

    @Test
    void rejectsAnotherUsersManualOrMissingPreviewOrMissingRow_AC_017_7() {
        withoutSolutions(TicketSource.CSV);

        assertThatThrownBy(() -> service.publishRow("other@company.vn", PREVIEW, ROW))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.publishRow(PM, PREVIEW, 99)).isInstanceOf(NotFoundException.class);

        ImportPreview manual = ImportPreview.manualDraft(PM, PROJECT, Instant.EPOCH);
        ReflectionTestUtils.setField(manual, "id", 88L);
        when(previews.findByIdAndOwner(88L, PM)).thenReturn(Optional.of(manual));
        assertThatThrownBy(() -> service.publishRow(PM, 88L, 1)).isInstanceOf(NotFoundException.class);
        verify(previews, never()).lockByIdAndOwner(88L, PM);
        verify(tickets, never()).saveAll(anyCollection());
    }

    @ParameterizedTest
    @MethodSource("publishRowSaveFailures")
    void publishRowSaveFailureAnswersMsg33WithoutAFailedBatch_AC_017_5(RuntimeException failure, HttpStatus expected) {
        withoutSolutions(TicketSource.CSV);
        when(tickets.saveAll(anyCollection())).thenThrow(failure);

        MessageCodeException e =
                catchThrowableOfType(() -> service.publishRow(PM, PREVIEW, ROW), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(expected);
        assertThat(e.getCode()).isEqualTo("MSG33");
        assertThat(transactions).containsExactly("rollback");
        verify(recorder, never()).recordFailed(any(), any(), anyString());
    }

    static Stream<Arguments> publishRowSaveFailures() {
        return Stream.of(
                Arguments.of(
                        new DataIntegrityViolationException(
                                "uq_ticket_ticket_id", new SQLException("duplicate key value", "23505")),
                        HttpStatus.CONFLICT),
                Arguments.of(
                        new DataIntegrityViolationException(
                                "value too long", new SQLException("value too long", "22001")),
                        HttpStatus.INTERNAL_SERVER_ERROR),
                Arguments.of(new QueryTimeoutException("slow"), HttpStatus.INTERNAL_SERVER_ERROR));
    }
}
