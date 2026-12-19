package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.ticket.csv.RowError;
import vn.tsolve.ticket.dto.AiFillState;
import vn.tsolve.ticket.dto.AiFinding;
import vn.tsolve.ticket.dto.FillSolutionRequest;
import vn.tsolve.ticket.dto.ImportPreviewResponse;
import vn.tsolve.ticket.dto.ImportPreviewRowResponse;
import vn.tsolve.ticket.dto.ImportPreviewRowSummary;
import vn.tsolve.ticket.dto.MessageRef;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.entity.PreviewRowStatus;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.mapper.ImportPreviewMapperImpl;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.service.ProjectAccess;

class ImportPreviewServiceImplTest {

    private static final String PM = "pm@company.vn";
    private static final long ID = 42L;
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ImportPreviewRepository previews = mock(ImportPreviewRepository.class);
    private final ImportPreviewRowRepository rows = mock(ImportPreviewRowRepository.class);
    private final ProjectAccess projects = mock(ProjectAccess.class);
    private final ImportPreviewServiceImpl service =
            new ImportPreviewServiceImpl(previews, rows, new ImportPreviewMapperImpl(), projects);

    private static ImportPreviewRow row(int rowNo, String symptoms, List<RowError> errors) {
        return new ImportPreviewRow(
                ID,
                rowNo,
                new ImportPreviewRow.Values(
                        "T-" + rowNo, "Login fails", "Long story", "Anh", null, symptoms, "b", "c", null, "d"),
                errors,
                ImportType.WITH_SOLUTION);
    }

    @BeforeEach
    void setUp() {
        ImportPreview preview = new ImportPreview(
                PM, PROJECT, TicketSource.CSV, ImportType.WITH_SOLUTION, "tickets.csv", Instant.EPOCH);
        ReflectionTestUtils.setField(preview, "id", ID);
        when(previews.findByIdAndOwner(eq(ID), any()))
                .thenAnswer(call -> PM.equals(call.getArgument(1)) ? Optional.of(preview) : Optional.empty());
        when(previews.lockByIdAndOwner(eq(ID), any()))
                .thenAnswer(call -> PM.equals(call.getArgument(1)) ? Optional.of(preview) : Optional.empty());
        when(projects.managesActive(PM, PROJECT)).thenReturn(true);
    }

    @Test
    void listsRowsPageByPageWithSnippets_AC_002_8() {
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row(1, "x".repeat(300), List.of())), PageRequest.of(0, 20), 41));

        PagedModel<ImportPreviewRowSummary> page = service.rows(PM, ID, null, PageRequest.of(0, 20));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).symptoms()).hasSize(200);
        assertThat(page.getMetadata().totalElements()).isEqualTo(41);
    }

    @Test
    void capsThePageSizeAtOneHundred_AC_002_8() {
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        service.rows(PM, ID, null, PageRequest.of(2, 500));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(rows).findByIdPreviewIdOrderByIdRowNo(eq(ID), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(100);
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
    }

    @Test
    void filtersRowsByResult_AC_002_11() {
        when(rows.findByIdPreviewIdAndStatusOrderByIdRowNo(eq(ID), eq(PreviewRowStatus.ERROR), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row(3, "a", List.of(new RowError("MSG01", "title", Map.of()))))));

        PagedModel<ImportPreviewRowSummary> page = service.rows(PM, ID, PreviewRowStatus.ERROR, PageRequest.of(0, 20));

        assertThat(page.getContent())
                .extracting(ImportPreviewRowSummary::status)
                .containsOnly(PreviewRowStatus.ERROR);
    }

    @Test
    void summaryCountsNeedsSolutionRows_AC_012_7() {
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.NEEDS_SOLUTION))
                .thenReturn(4L);
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        ImportPreviewResponse response = service.preview(PM, ID);

        assertThat(response.needsSolutionCount()).isEqualTo(4);
        assertThat(response.importType()).isEqualTo(ImportType.WITH_SOLUTION);
    }

    @Test
    void listsOnlyNeedsSolutionRowsWhenFiltered_AC_012_7() {
        when(rows.findByIdPreviewIdAndStatusOrderByIdRowNo(
                        eq(ID), eq(PreviewRowStatus.NEEDS_SOLUTION), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.rows(PM, ID, PreviewRowStatus.NEEDS_SOLUTION, PageRequest.of(0, 20));

        verify(rows)
                .findByIdPreviewIdAndStatusOrderByIdRowNo(
                        eq(ID), eq(PreviewRowStatus.NEEDS_SOLUTION), any(Pageable.class));
    }

    @Test
    void removesValidAndErrorRows_AC_003_1() {
        ImportPreviewRow valid = row(1, "a", List.of());
        ImportPreviewRow error = row(2, "a", List.of(new RowError("MSG01", "title", Map.of())));
        when(rows.findAllById(any())).thenReturn(List.of(valid, error));
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.VALID)).thenReturn(3L);
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.ERROR)).thenReturn(1L);
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.REMOVED)).thenReturn(2L);
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        ImportPreviewResponse response = service.removeRows(PM, ID, List.of(1, 2, 99));

        assertThat(valid.getStatus()).isEqualTo(PreviewRowStatus.REMOVED);
        assertThat(error.getStatus()).isEqualTo(PreviewRowStatus.REMOVED);
        assertThat(response.validCount()).isEqualTo(3);
        assertThat(response.errorCount()).isEqualTo(1);
        assertThat(response.removedCount()).isEqualTo(2);
        assertThat(response.message()).isEqualTo(new MessageRef("MSG30", Map.of("count", 1L)));
    }

    @Test
    void removeWaitsForTheLockAndChangesNoRowOfAPreviewConfirmedMeanwhile_BUG_152() {
        // the lock Fill solution and Confirm take: a Confirm that ran first has deleted the preview
        when(previews.lockByIdAndOwner(ID, PM)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.removeRows(PM, ID, List.of(1))).isInstanceOf(NotFoundException.class);
        verify(previews).lockByIdAndOwner(ID, PM);
        verify(rows, never()).findAllById(any());
    }

    @Test
    void rejectsAnotherUsersPreview_AC_003_2() {
        assertThatThrownBy(() -> service.removeRows("other@company.vn", ID, List.of(1)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.rows("other@company.vn", ID, null, PageRequest.of(0, 20)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.row("other@company.vn", ID, 1)).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(rows);
    }

    @Test
    void rejectsAPreviewThatNoLongerExists_AC_003_2() {
        when(previews.findByIdAndOwner(anyLong(), anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.removeRows(PM, 7L, List.of(1))).isInstanceOf(NotFoundException.class);
    }

    @Test
    void rejectsARowNumberNotInThePreview_AC_003_2() {
        when(rows.findById(new ImportPreviewRow.Id(ID, 99))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.row(PM, ID, 99)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void returnsOneRowInFull_AC_003_3() {
        String longSymptoms = "x".repeat(5_000);
        when(rows.findById(new ImportPreviewRow.Id(ID, 1))).thenReturn(Optional.of(row(1, longSymptoms, List.of())));

        ImportPreviewRowResponse row = service.row(PM, ID, 1);

        assertThat(row.rowNo()).isEqualTo(1);
        assertThat(row.symptoms()).isEqualTo(longSymptoms);
        assertThat(row.description()).isEqualTo("Long story");
        assertThat(row.status()).isEqualTo(PreviewRowStatus.VALID);
    }

    @Test
    void callerWhoNoLongerManagesTheProjectCannotReadOrChangeRows_AC_003_4() {
        when(projects.managesActive(PM, PROJECT)).thenReturn(false);

        for (Runnable call : List.<Runnable>of(
                () -> service.rows(PM, ID, null, PageRequest.of(0, 20)),
                () -> service.row(PM, ID, 1),
                () -> service.removeRows(PM, ID, List.of(1)))) {
            MessageCodeException e = catchThrowableOfType(call::run, MessageCodeException.class);
            assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(e.getCode()).isEqualTo("MSG08");
        }
        verifyNoInteractions(rows);
    }

    @Test
    void readsTheCallersPreviewWithCountsMessageAndFirstPage_AC_007_1() {
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.VALID)).thenReturn(3L);
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.ERROR)).thenReturn(1L);
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.REMOVED)).thenReturn(2L);
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(row(1, "a", List.of()))));

        ImportPreviewResponse response = service.preview(PM, ID);

        assertThat(response.previewId()).isEqualTo(ID);
        assertThat(response.projectId()).isEqualTo(PROJECT);
        assertThat(response.fileName()).isEqualTo("tickets.csv");
        assertThat(response.validCount()).isEqualTo(3);
        assertThat(response.errorCount()).isEqualTo(1);
        assertThat(response.removedCount()).isEqualTo(2);
        assertThat(response.message()).isEqualTo(new MessageRef("MSG30", Map.of("count", 1L)));
        assertThat(response.rows().getContent()).hasSize(1);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(rows).findByIdPreviewIdOrderByIdRowNo(eq(ID), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(CsvImportServiceImpl.FIRST_PAGE_SIZE);
    }

    @Test
    void rejectsReadingAnotherUsersOrAGonePreview_AC_007_2() {
        assertThatThrownBy(() -> service.preview("other@company.vn", ID)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.preview(PM, 7L)).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(rows);
    }

    @Test
    void rejectsReadingWhenTheCallerNoLongerManagesTheActiveProject_AC_007_3() {
        when(projects.managesActive(PM, PROJECT)).thenReturn(false);

        MessageCodeException e = catchThrowableOfType(() -> service.preview(PM, ID), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(e.getCode()).isEqualTo("MSG08");
        verifyNoInteractions(rows);
    }

    @Test
    void rejectsReadingWhenTheProjectIsNoLongerActive_AC_007_3() {
        // The real stub, with the PM's Project listed as inactive: the other half of AC-007.3.
        ProjectAccess inactive = new StubProjectAccess(PM + ":" + PROJECT, PROJECT.toString());
        ImportPreviewServiceImpl withInactiveProject =
                new ImportPreviewServiceImpl(previews, rows, new ImportPreviewMapperImpl(), inactive);

        MessageCodeException e =
                catchThrowableOfType(() -> withInactiveProject.preview(PM, ID), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(e.getCode()).isEqualTo("MSG08");
        verifyNoInteractions(rows);
    }

    // --- Fill solution (STORY-013) ---

    private static FillSolutionRequest solution(List<Integer> rowNumbers, String symptoms) {
        return new FillSolutionRequest(rowNumbers, symptoms, " Bad token ", "Restart", null, "All users");
    }

    /** A preview of a file without Solutions, found and lockable by its owner. */
    private void fileWithoutSolutions() {
        ImportPreview preview = new ImportPreview(
                PM, PROJECT, TicketSource.CSV, ImportType.WITHOUT_SOLUTION, "tickets.csv", Instant.EPOCH);
        ReflectionTestUtils.setField(preview, "id", ID);
        when(previews.findByIdAndOwner(ID, PM)).thenReturn(Optional.of(preview));
        when(previews.lockByIdAndOwner(ID, PM)).thenReturn(Optional.of(preview));
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
    }

    private static ImportPreviewRow needsSolution(int rowNo) {
        return new ImportPreviewRow(
                ID,
                rowNo,
                new ImportPreviewRow.Values(
                        "T-" + rowNo, "Login fails", null, null, null, null, null, null, null, null),
                List.of(),
                ImportType.WITHOUT_SOLUTION);
    }

    @Test
    void storesATrimmedCopyOfTheSolutionInEachRowAndMarksThemValid_AC_013_1() {
        fileWithoutSolutions();
        ImportPreviewRow first = needsSolution(1);
        ImportPreviewRow second = needsSolution(2);
        when(rows.findAllById(any())).thenReturn(List.of(first, second));
        when(rows.countByIdPreviewIdAndStatus(ID, PreviewRowStatus.VALID)).thenReturn(2L);

        ImportPreviewResponse response = service.fillSolution(PM, ID, solution(List.of(1, 2, 2), "  Error 500 "));

        for (ImportPreviewRow row : List.of(first, second)) {
            assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.VALID);
            assertThat(row.getValues().symptoms()).isEqualTo("Error 500");
            assertThat(row.getValues().rootCause()).isEqualTo("Bad token");
            assertThat(row.getValues().workaround()).isNull();
            assertThat(row.getValues().title()).isEqualTo("Login fails");
        }
        assertThat(response.validCount()).isEqualTo(2);
        assertThat(response.importType()).isEqualTo(ImportType.WITHOUT_SOLUTION);
        // a number given twice is looked up and saved once (edge case 45)
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Iterable<ImportPreviewRow.Id>> ids = ArgumentCaptor.forClass(Iterable.class);
        verify(rows).findAllById(ids.capture());
        assertThat(ids.getValue())
                .containsExactlyInAnyOrder(new ImportPreviewRow.Id(ID, 1), new ImportPreviewRow.Id(ID, 2));
    }

    @Test
    void acceptsASolutionOfExactlyTenThousandCharacters_AC_013_2() {
        fileWithoutSolutions();
        ImportPreviewRow row = needsSolution(1);
        when(rows.findAllById(any())).thenReturn(List.of(row));
        // "Bad token" + "Restart" + "All users" = 25 characters; emoji count once (code points)
        String symptoms = "😀".repeat(10_000 - 25);

        service.fillSolution(PM, ID, solution(List.of(1), symptoms));

        assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.VALID);
    }

    @Test
    void rejectsASolutionOverTenThousandCharactersAndChangesNoRow_AC_013_2() {
        fileWithoutSolutions();

        MessageCodeException e = catchThrowableOfType(
                () -> service.fillSolution(PM, ID, solution(List.of(1), "x".repeat(10_000 - 25 + 1))),
                MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(e.getCode()).isEqualTo("MSG02");
        assertThat(e.getParams()).containsEntry("field_name", "Solution").containsEntry("max_length", 10_000);
        verifyNoInteractions(rows);
    }

    @Test
    void rejectsAFileWithSolutions_AC_013_3() {
        Optional<ImportPreview> withSolutions = previews.findByIdAndOwner(ID, PM); // the preview of setUp
        when(previews.lockByIdAndOwner(ID, PM)).thenReturn(withSolutions);

        BusinessRuleException e = catchThrowableOfType(
                () -> service.fillSolution(PM, ID, solution(List.of(1), "Error 500")), BusinessRuleException.class);

        assertThat(e.getCode()).isEqualTo("MSG06");
        verify(rows, never()).findAllById(any());
    }

    @Test
    void rejectsAnErrorOrRemovedRowAndChangesNoRow_AC_013_3() {
        fileWithoutSolutions();
        ImportPreviewRow fillable = needsSolution(1);
        ImportPreviewRow error = new ImportPreviewRow(
                ID,
                2,
                new ImportPreviewRow.Values("T-2", null, null, null, null, null, null, null, null, null),
                List.of(new RowError("MSG01", "title", Map.of())),
                ImportType.WITHOUT_SOLUTION);
        ImportPreviewRow removed = needsSolution(3);
        removed.remove();

        for (ImportPreviewRow bad : List.of(error, removed)) {
            when(rows.findAllById(any())).thenReturn(List.of(fillable, bad));

            BusinessRuleException e = catchThrowableOfType(
                    () -> service.fillSolution(PM, ID, solution(List.of(1, bad.getRowNo()), "Error 500")),
                    BusinessRuleException.class);

            assertThat(e.getCode()).isEqualTo("MSG06");
            assertThat(fillable.getStatus()).isEqualTo(PreviewRowStatus.NEEDS_SOLUTION);
            assertThat(fillable.getValues().symptoms()).isNull();
        }
    }

    @Test
    void rejectsARowNumberNotInThePreviewAndChangesNoRow_AC_013_4() {
        fileWithoutSolutions();
        ImportPreviewRow fillable = needsSolution(1);
        when(rows.findAllById(any())).thenReturn(List.of(fillable));

        assertThatThrownBy(() -> service.fillSolution(PM, ID, solution(List.of(1, 99), "Error 500")))
                .isInstanceOf(NotFoundException.class);
        assertThat(fillable.getStatus()).isEqualTo(PreviewRowStatus.NEEDS_SOLUTION);
    }

    @Test
    void rejectsAnotherUsersOrAGonePreview_AC_013_4() {
        assertThatThrownBy(() -> service.fillSolution("other@company.vn", ID, solution(List.of(1), "Error 500")))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.fillSolution(PM, 7L, solution(List.of(1), "Error 500")))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(rows);
    }

    @Test
    void rejectsAPreviewConfirmedWhileWaitingForTheLock_AC_013_4() {
        fileWithoutSolutions();
        when(previews.lockByIdAndOwner(ID, PM)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.fillSolution(PM, ID, solution(List.of(1), "Error 500")))
                .isInstanceOf(NotFoundException.class);
        verify(rows, never()).findAllById(any());
    }

    @Test
    void rejectsWhenTheCallerNoLongerManagesTheActiveProject_AC_013_5() {
        fileWithoutSolutions();
        when(projects.managesActive(PM, PROJECT)).thenReturn(false);

        MessageCodeException e = catchThrowableOfType(
                () -> service.fillSolution(PM, ID, solution(List.of(1), "Error 500")), MessageCodeException.class);

        assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(e.getCode()).isEqualTo("MSG08");
        verify(rows, never()).findAllById(any());
    }

    @Test
    void replacesTheSolutionOfAValidRow_AC_013_6() {
        fileWithoutSolutions();
        ImportPreviewRow row = needsSolution(1);
        row.fillSolution("Old", "Old", "Old", "Old", "Old");
        when(rows.findAllById(any())).thenReturn(List.of(row));

        service.fillSolution(PM, ID, solution(List.of(1), "New"));

        assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.VALID);
        assertThat(row.getValues().symptoms()).isEqualTo("New");
        assertThat(row.getValues().workaround()).isNull();
    }

    private static final AiFinding FINDING = new AiFinding("PASSWORD", "ROOT_CAUSE", "pass•••", null);

    private ImportPreview jiraPreview() {
        ImportPreview preview = ImportPreview.jira(PM, PROJECT, null, null, false, Instant.EPOCH);
        ReflectionTestUtils.setField(preview, "id", ID);
        when(previews.findByIdAndOwner(ID, PM)).thenReturn(Optional.of(preview));
        when(previews.lockByIdAndOwner(ID, PM)).thenReturn(Optional.of(preview));
        return preview;
    }

    private static ImportPreviewRow aiDraftedRow() {
        ImportPreviewRow row = ImportPreviewRow.jiraIssue(
                ID,
                5,
                new ImportPreviewRow.Values("T-5", "VPN", null, null, null, null, null, null, null, null),
                null,
                List.of());
        row.markDrafting();
        row.storeAiDraft(new ImportPreviewRow.Sections(null, "a", "b", null, null), List.of(FINDING), false);
        return row;
    }

    @Test
    void thePreviewHoldsItsAiFill_AC_018_14() {
        when(rows.findByIdPreviewIdOrderByIdRowNo(eq(ID), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(aiDraftedRow())));
        ImportPreview preview = jiraPreview();

        assertThat(service.preview(PM, ID).aiFill()).isNull();

        preview.startAiFill(UUID.randomUUID(), 7);
        preview.aiFillRowDone(Instant.EPOCH);
        when(rows.countAiDraftedNotOpened(ID)).thenReturn(1L);
        when(rows.countAiFillEligible(ID)).thenReturn(3L);

        ImportPreviewResponse response = service.preview(PM, ID);

        assertThat(response.aiFill()).isEqualTo(new AiFillState(AiFillStatus.RUNNING, 1, 7));
        assertThat(response.aiDraftedNotOpenedCount()).isEqualTo(1);
        assertThat(response.aiFillEligibleCount()).isEqualTo(3);
        ImportPreviewRowSummary row = response.rows().getContent().get(0);
        assertThat(row.aiFillStatus()).isNull();
        assertThat(row.aiDrafted()).isTrue();
        assertThat(row.opened()).isFalse();
        assertThat(row.findingCount()).isEqualTo(1);
    }

    @Test
    void openingARowMarksItOpenedAndShowsItsFindings_AC_018_13_AC_018_14() {
        jiraPreview();
        ImportPreviewRow drafted = aiDraftedRow();
        when(rows.findById(new ImportPreviewRow.Id(ID, 5))).thenReturn(Optional.of(drafted));

        ImportPreviewRowResponse response = service.row(PM, ID, 5);

        assertThat(drafted.isOpened()).isTrue();
        assertThat(response.opened()).isTrue();
        assertThat(response.aiDrafted()).isTrue();
        assertThat(response.findings()).containsExactly(FINDING);
        assertThat(response.findingCount()).isEqualTo(1);
        assertThat(response.aiChecked()).isFalse();
    }

    @Test
    void aRowWithoutAnAiDraftHasNoAiMarks_AC_018_14() {
        jiraPreview();
        ImportPreviewRow failed = ImportPreviewRow.jiraIssue(
                ID,
                6,
                new ImportPreviewRow.Values("T-6", "VPN", null, null, null, null, null, null, null, null),
                null,
                List.of());
        failed.markAiFailed();
        when(rows.findById(new ImportPreviewRow.Id(ID, 6))).thenReturn(Optional.of(failed));

        ImportPreviewRowResponse response = service.row(PM, ID, 6);

        assertThat(response.aiFillStatus()).isEqualTo(AiFillRowStatus.FAILED);
        assertThat(response.aiDrafted()).isFalse();
        assertThat(response.opened()).isFalse();
        assertThat(response.findings()).isEmpty();
        assertThat(response.aiChecked()).isNull();
    }
}
