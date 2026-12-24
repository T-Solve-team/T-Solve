package vn.tsolve.ticket.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.ticket.dto.AiFinding;

/** The AI fill rules held by the preview entities (STORY-018, design "Change 2026-12-12"). */
class ImportPreviewRowTest {

    private static final ImportPreviewRow.Values ISSUE = new ImportPreviewRow.Values(
            "ITSUP-1", "Wi-Fi drops", "It drops every hour", "Bảo", "2026-10-01", null, null, null, null, null);
    private static final AiFinding FINDING = new AiFinding("INTERNAL_IP", "RESOLUTION_STEPS", "10.0.•••.•••", null);

    private static ImportPreviewRow needsSolution() {
        return ImportPreviewRow.jiraIssue(1L, 1, ISSUE, "https://acme.atlassian.net/browse/ITSUP-1", List.of());
    }

    private static ImportPreviewRow drafting() {
        ImportPreviewRow row = needsSolution();
        row.markDrafting();
        return row;
    }

    @Nested
    class Row {

        @Test
        void aNeedsSolutionRowIsEligibleUntilDraftingOrDrafted_AC_018_1() {
            ImportPreviewRow row = needsSolution();
            assertThat(row.isAiFillEligible()).isTrue();
            assertThat(row.isDrafting()).isFalse();

            row.markDrafting();
            assertThat(row.isAiFillEligible()).isFalse();
            assertThat(row.isDrafting()).isTrue();
            assertThat(row.getAiFillStatus()).isEqualTo(AiFillRowStatus.DRAFTING);
        }

        @Test
        void validErrorAndRemovedRowsAreNotEligible_AC_018_1() {
            ImportPreviewRow valid = needsSolution();
            valid.fillSolution(null, "Firmware", "Update it", null, null);
            ImportPreviewRow removed = needsSolution();
            removed.remove();

            assertThat(valid.isAiFillEligible()).isFalse();
            assertThat(removed.isAiFillEligible()).isFalse();
        }

        @Test
        void storesACompleteDraftTrimmedAndMakesTheRowValid_AC_018_5() {
            ImportPreviewRow row = drafting();

            row.storeAiDraft(
                    new ImportPreviewRow.Sections("  ", " Firmware bug ", " Update it ", null, "All rooms"),
                    List.of(FINDING),
                    false);

            ImportPreviewRow.Values values = row.getValues();
            assertThat(values.symptoms()).isNull();
            assertThat(values.rootCause()).isEqualTo("Firmware bug");
            assertThat(values.resolutionSteps()).isEqualTo("Update it");
            assertThat(values.scope()).isEqualTo("All rooms");
            assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.VALID);
            assertThat(row.isAiDrafted()).isTrue();
            assertThat(row.isOpened()).isFalse();
            assertThat(row.getAiFindings()).containsExactly(FINDING);
            assertThat(row.getAiChecked()).isFalse();
            assertThat(row.getAiFillStatus()).isNull();
            assertThat(row.isDrafting()).isFalse();
        }

        static Stream<Arguments> incompleteDrafts() {
            return Stream.of(
                    Arguments.of("Firmware bug", ""),
                    Arguments.of("", "Update it"),
                    Arguments.of(null, "Update it"),
                    Arguments.of("a".repeat(5_000), "b".repeat(5_001)));
        }

        @ParameterizedTest
        @MethodSource("incompleteDrafts")
        void keepsAnIncompleteOrTooLongDraftAsNeedsSolutionAndIneligible_AC_018_5(String rootCause, String steps) {
            ImportPreviewRow row = drafting();

            row.storeAiDraft(new ImportPreviewRow.Sections(null, rootCause, steps, null, null), List.of(), true);

            assertThat(row.getValues().rootCause()).isEqualTo("".equals(rootCause) ? null : rootCause);
            assertThat(row.getValues().resolutionSteps()).isEqualTo("".equals(steps) ? null : steps);
            assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.NEEDS_SOLUTION);
            assertThat(row.isAiDrafted()).isTrue();
            assertThat(row.isAiFillEligible()).isFalse();
            assertThat(row.getAiChecked()).isTrue();
        }

        @Test
        void countsTheSolutionLimitInCharactersNotUtf16Units_AC_018_5_BUG_493() {
            ImportPreviewRow row = drafting();

            // 10,000 characters, 10,001 UTF-16 units
            row.storeAiDraft(
                    new ImportPreviewRow.Sections(null, "a".repeat(5_000), "b".repeat(4_999) + "🔒", null, null),
                    List.of(),
                    true);

            assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.VALID);
        }

        @Test
        void aFailedDraftLeavesTheRowNeedsSolutionAndEligibleAgain_AC_018_1_AC_018_6() {
            ImportPreviewRow row = drafting();

            row.markAiFailed();

            assertThat(row.isAiFillEligible()).isTrue();
            assertThat(row.getAiFillStatus()).isEqualTo(AiFillRowStatus.FAILED);
            assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.NEEDS_SOLUTION);
            assertThat(row.getValues().rootCause()).isNull();
            assertThat(row.isAiDrafted()).isFalse();
        }

        @Test
        void clearingDraftingClearsOnlyDraftingMarkAndKeepsFailed_AC_018_8() {
            ImportPreviewRow row = drafting();

            row.clearDrafting();

            assertThat(row.getAiFillStatus()).isNull();
            assertThat(row.isAiFillEligible()).isTrue();

            ImportPreviewRow failed = drafting();
            failed.markAiFailed();
            failed.clearDrafting();
            assertThat(failed.getAiFillStatus()).isEqualTo(AiFillRowStatus.FAILED);
        }

        static Stream<Consumer<ImportPreviewRow>> aiOutcomes() {
            return Stream.of(
                    row -> row.storeAiDraft(
                            new ImportPreviewRow.Sections(null, "Cause", "Steps", null, null), List.of(FINDING), false),
                    ImportPreviewRow::markAiFailed);
        }

        @ParameterizedTest
        @MethodSource("aiOutcomes")
        void savingASolutionRemovesTheAiMarksAndFindings_AC_018_12(Consumer<ImportPreviewRow> outcome) {
            ImportPreviewRow row = drafting();
            outcome.accept(row);

            row.fillSolution(null, "My cause", "My steps", null, null);

            assertThat(row.isAiDrafted()).isFalse();
            assertThat(row.getAiFindings()).isEmpty();
            assertThat(row.getAiChecked()).isNull();
            assertThat(row.getAiFillStatus()).isNull();
        }

        @Test
        void openingAnAiDraftedRowMarksItOpened_AC_018_13() {
            ImportPreviewRow row = drafting();
            row.storeAiDraft(new ImportPreviewRow.Sections(null, "Cause", "Steps", null, null), List.of(), true);

            row.markOpened();

            assertThat(row.isOpened()).isTrue();
        }

        @Test
        void openingARowAiDidNotDraftChangesNothing_AC_018_13() {
            ImportPreviewRow row = needsSolution();

            row.markOpened();

            assertThat(row.isOpened()).isFalse();
        }
    }

    @Nested
    class Preview {

        private final ImportPreview preview =
                ImportPreview.jira("pm@example.test", new UUID(0, 1), null, null, false, Instant.EPOCH);

        @Test
        void startRecordsARunningRunWithDoneZero_AC_018_1_AC_018_14() {
            UUID run = UUID.randomUUID();
            assertThat(preview.getAiFillStatus()).isNull();

            preview.startAiFill(run, 7);

            assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.RUNNING);
            assertThat(preview.getAiFillDone()).isZero();
            assertThat(preview.getAiFillTotal()).isEqualTo(7);
            assertThat(preview.isAiFillRun(run)).isTrue();
            assertThat(preview.isAiFillRun(UUID.randomUUID())).isFalse();
            assertThat(preview.isAiFillRun(null)).isFalse();
            assertThat(preview.getAiFillUpdatedAt()).isNull();
        }

        @Test
        void moveManualDraftRefusesNonManualPreview() {
            assertThatThrownBy(() -> preview.moveManualDraft(new UUID(0, 2), Instant.EPOCH))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Only a Manual Draft changes its Project");
        }

        @Test
        void eachReportedRowAddsOneToDone_AC_018_5() {
            preview.startAiFill(UUID.randomUUID(), 2);

            preview.aiFillRowDone(Instant.EPOCH.plusSeconds(5));

            assertThat(preview.getAiFillDone()).isEqualTo(1);
            assertThat(preview.getAiFillUpdatedAt()).isEqualTo(Instant.EPOCH.plusSeconds(5));
        }

        @Test
        void finishingSetsTheEndStatus_AC_018_10() {
            preview.startAiFill(UUID.randomUUID(), 2);

            preview.finishAiFill(AiFillStatus.STOPPED);

            assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        }

        @Test
        void aNewStartReplacesTheRunAndResetsDone_AC_018_8() {
            UUID first = UUID.randomUUID();
            preview.startAiFill(first, 3);
            preview.aiFillRowDone(Instant.EPOCH);
            preview.finishAiFill(AiFillStatus.STOPPED);

            preview.startAiFill(UUID.randomUUID(), 2);

            assertThat(preview.isAiFillRun(first)).isFalse();
            assertThat(preview.getAiFillDone()).isZero();
            assertThat(preview.getAiFillUpdatedAt()).isNull();
        }
    }
}
