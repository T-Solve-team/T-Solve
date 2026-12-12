package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.ticket.TicketTestDatabase;
import vn.tsolve.ticket.dto.AiFillState;
import vn.tsolve.ticket.dto.AiFinding;
import vn.tsolve.ticket.dto.ImportPreviewResponse;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.service.AiFillService;
import vn.tsolve.ticket.service.ImportPreviewService;

/** AI fill state as the database stores it (changeset 080, STORY-018). Same configuration as the other ticket ITs. */
@SpringBootTest
@AutoConfigureMockMvc
@ImportTestcontainers(TicketTestDatabase.class)
@TestPropertySource(
        properties = {
            "tsolve.stub.projects=11111111-1111-1111-1111-111111111111:00000000-0000-0000-0000-000000000001",
            "tsolve.cors.allowed-origins=http://localhost:5173",
            "server.port=0",
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
class AiFillIT {
    private static final UUID PROJECT = new UUID(0, 1);
    private static final String MANAGER = "11111111-1111-1111-1111-111111111111";
    private static final ImportPreviewRow.Values ISSUE = new ImportPreviewRow.Values(
            "ITSUP-7", "VPN fails", "After the update", null, "2026-10-01", null, null, null, null, null);
    private static final AiFinding FINDING = new AiFinding("PASSWORD", "RESOLUTION_STEPS", "pass•••", "password");

    @MockBean
    private AuditService audit;

    @Autowired
    private ImportPreviewRepository previews;

    @Autowired
    private ImportPreviewRowRepository rows;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiFillService aiFills;

    @Autowired
    private ImportPreviewService previewService;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("delete from import_preview");
    }

    private ImportPreview savedPreviewWithDraftedRow() {
        ImportPreview preview =
                previews.save(ImportPreview.jira("ai-pm@example.test", PROJECT, null, null, false, Instant.now()));
        preview.startAiFill(UUID.randomUUID(), 2);
        preview.aiFillRowDone(Instant.parse("2026-12-12T03:00:00Z"));
        previews.save(preview);

        ImportPreviewRow drafted = ImportPreviewRow.jiraIssue(preview.getId(), 1, ISSUE, null, List.of());
        drafted.markDrafting();
        drafted.storeAiDraft(
                new ImportPreviewRow.Sections(null, "Expired cert", "Renew it", null, null), List.of(FINDING), false);
        ImportPreviewRow drafting = ImportPreviewRow.jiraIssue(preview.getId(), 2, ISSUE, null, List.of());
        drafting.markDrafting();
        rows.saveAll(List.of(drafted, drafting));
        return preview;
    }

    @Test
    void storesTheAiFillStateAndTheRowMarks_AC_018_14() {
        ImportPreview saved = savedPreviewWithDraftedRow();

        ImportPreview preview = previews.findById(saved.getId()).orElseThrow();
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.RUNNING);
        assertThat(preview.getAiFillDone()).isEqualTo(1);
        assertThat(preview.getAiFillTotal()).isEqualTo(2);
        assertThat(preview.getAiFillUpdatedAt()).isEqualTo(Instant.parse("2026-12-12T03:00:00Z"));

        ImportPreviewRow drafted =
                rows.findById(new ImportPreviewRow.Id(saved.getId(), 1)).orElseThrow();
        assertThat(drafted.isAiDrafted()).isTrue();
        assertThat(drafted.isOpened()).isFalse();
        assertThat(drafted.getAiChecked()).isFalse();
        assertThat(drafted.getAiFindings()).containsExactly(FINDING);
        ImportPreviewRow drafting =
                rows.findById(new ImportPreviewRow.Id(saved.getId(), 2)).orElseThrow();
        assertThat(drafting.getAiFillStatus()).isEqualTo(AiFillRowStatus.DRAFTING);
        assertThat(drafting.getAiFindings()).isEmpty();
    }

    @Test
    void deletingThePreviewDeletesItsAiFillStateAndFindings_AC_018_16() {
        ImportPreview saved = savedPreviewWithDraftedRow();

        previews.deleteById(saved.getId());

        assertThat(jdbc.queryForObject(
                        "select count(*) from import_preview_row where preview_id = ?", Long.class, saved.getId()))
                .isZero();
        assertThat(previews.findById(saved.getId())).isEmpty();
    }

    @Test
    void existingRowsGetNoAiMarks_AC_018_14() {
        ImportPreview preview =
                previews.save(ImportPreview.jira("ai-pm@example.test", PROJECT, null, null, false, Instant.now()));
        jdbc.update(
                "insert into import_preview_row (preview_id, row_no, status, errors, comments, has_security_level)"
                        + " values (?, 1, 'NEEDS_SOLUTION', '[]', '[]', false)",
                preview.getId());

        ImportPreviewRow row =
                rows.findById(new ImportPreviewRow.Id(preview.getId(), 1)).orElseThrow();
        assertThat(row.getAiFillStatus()).isNull();
        assertThat(row.isAiDrafted()).isFalse();
        assertThat(row.isOpened()).isFalse();
        assertThat(row.getAiFindings()).isEmpty();
        assertThat(previews.findById(preview.getId()).orElseThrow().getAiFillStatus())
                .isNull();
    }

    private static ImportPreviewRow row(ImportPreview preview, int rowNo) {
        return ImportPreviewRow.jiraIssue(preview.getId(), rowNo, ISSUE, null, List.of());
    }

    /** Rows 1 to 6: plain, Drafting, AI drafted but incomplete, "AI could not draft", Removed, plain. */
    private ImportPreview savedPreviewWithEveryKindOfRow() {
        ImportPreview preview = previews.save(ImportPreview.jira(MANAGER, PROJECT, null, null, false, Instant.now()));
        ImportPreviewRow drafting = row(preview, 2);
        drafting.markDrafting();
        ImportPreviewRow drafted = row(preview, 3);
        drafted.storeAiDraft(new ImportPreviewRow.Sections("slow", null, null, null, null), List.of(FINDING), true);
        ImportPreviewRow failed = row(preview, 4);
        failed.markAiFailed();
        ImportPreviewRow removed = row(preview, 5);
        removed.storeAiDraft(new ImportPreviewRow.Sections(null, "a", "b", null, null), List.of(), true);
        removed.remove();
        rows.saveAll(List.of(row(preview, 6), removed, failed, drafted, drafting, row(preview, 1)));
        return preview;
    }

    @Test
    void theNextRunTakesTheFirstNeedsSolutionRowsByRowNumber_AC_018_1() {
        ImportPreview preview = savedPreviewWithEveryKindOfRow();

        assertThat(rows.findAiFillEligible(preview.getId(), PageRequest.of(0, 100)))
                .extracting(ImportPreviewRow::getRowNo)
                .containsExactly(1, 4, 6);
        assertThat(rows.findAiFillEligible(preview.getId(), PageRequest.of(0, 2)))
                .extracting(ImportPreviewRow::getRowNo)
                .containsExactly(1, 4);
    }

    @Test
    void openingAnAiDraftedRowLowersTheNotOpenedCount_AC_018_13_AC_018_14() {
        ImportPreview preview = savedPreviewWithEveryKindOfRow();

        ImportPreviewResponse before = previewService.preview(MANAGER, preview.getId());
        assertThat(before.aiFill()).isNull();
        assertThat(before.aiFillEligibleCount()).isEqualTo(3);
        assertThat(before.aiDraftedNotOpenedCount()).isEqualTo(1);

        previewService.row(MANAGER, preview.getId(), 3);

        assertThat(previewService.preview(MANAGER, preview.getId()).aiDraftedNotOpenedCount())
                .isZero();
    }

    @Test
    void startAnswersRunningAndAJobThatCannotBeQueuedStopsTheRun_AC_018_1_AC_018_10() {
        ImportPreview preview = savedPreviewWithEveryKindOfRow();

        // no worker is configured here, so queueing after the commit fails
        ImportPreviewResponse started = aiFills.start(MANAGER, preview.getId());

        assertThat(started.aiFill()).isEqualTo(new AiFillState(AiFillStatus.RUNNING, 0, 3));
        assertThat(started.aiFillEligibleCount()).isZero();
        assertThat(previews.findById(preview.getId()).orElseThrow().getAiFillStatus())
                .isEqualTo(AiFillStatus.STOPPED);
        assertThat(rows.findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING))
                .isEmpty();
    }
}
