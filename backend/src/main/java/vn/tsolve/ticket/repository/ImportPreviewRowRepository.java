package vn.tsolve.ticket.repository;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.PreviewRowStatus;

public interface ImportPreviewRowRepository extends JpaRepository<ImportPreviewRow, ImportPreviewRow.Id> {

    Page<ImportPreviewRow> findByIdPreviewIdOrderByIdRowNo(Long previewId, Pageable pageable);

    Page<ImportPreviewRow> findByIdPreviewIdAndStatusOrderByIdRowNo(
            Long previewId, PreviewRowStatus status, Pageable pageable);

    List<ImportPreviewRow> findByIdPreviewIdAndStatus(Long previewId, PreviewRowStatus status);

    long countByIdPreviewIdAndStatus(Long previewId, PreviewRowStatus status);

    /** The rows of a Draft the user still sees: every row but the Removed ones (AC-004.2). */
    long countByIdPreviewIdAndStatusNot(Long previewId, PreviewRowStatus status);

    /** The query form of {@link ImportPreviewRow#isAiFillEligible()}. */
    String AI_FILL_ELIGIBLE = " from ImportPreviewRow r where r.id.previewId = :previewId"
            + " and r.status = vn.tsolve.ticket.entity.PreviewRowStatus.NEEDS_SOLUTION and r.aiDrafted = false"
            + " and (r.aiFillStatus is null or r.aiFillStatus <> vn.tsolve.ticket.entity.AiFillRowStatus.DRAFTING)";

    /** The rows the next AI fill marks, by row number (AC-018.1). */
    @Query("select r" + AI_FILL_ELIGIBLE + " order by r.id.rowNo")
    List<ImportPreviewRow> findAiFillEligible(@Param("previewId") Long previewId, Pageable limit);

    @Query("select count(r)" + AI_FILL_ELIGIBLE)
    long countAiFillEligible(@Param("previewId") Long previewId);

    List<ImportPreviewRow> findByIdPreviewIdAndAiFillStatus(Long previewId, AiFillRowStatus aiFillStatus);

    /** Rows AI drafted, not Removed and not opened (AC-018.14). */
    @Query("select count(r) from ImportPreviewRow r where r.id.previewId = :previewId and r.aiDrafted = true"
            + " and r.opened = false and r.status <> vn.tsolve.ticket.entity.PreviewRowStatus.REMOVED")
    long countAiDraftedNotOpened(@Param("previewId") Long previewId);
}
