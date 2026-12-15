package vn.tsolve.ticket.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.ticket.entity.ImportPreview;

public interface ImportPreviewRepository extends JpaRepository<ImportPreview, Long> {

    Optional<ImportPreview> findByIdAndOwner(Long id, String owner);

    /** Locks the preview row until the transaction ends, so a second Confirm of it waits (AC-004.12). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ImportPreview p where p.id = :id and p.owner = :owner")
    Optional<ImportPreview> lockByIdAndOwner(@Param("id") Long id, @Param("owner") String owner);

    /** The preview of one AI fill run, locked; empty once the preview is gone or a later run replaced it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ImportPreview p where p.aiFillRunId = :runId")
    Optional<ImportPreview> lockByAiFillRunId(@Param("runId") UUID runId);

    /**
     * Lets one Start of AI fill at a time through in this Workspace's database, until the transaction ends
     * (AC-018.17). Taken before the lock of a preview: a Start can lock a second one.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(502, 18)", nativeQuery = true)
    Integer lockAiFillStart();

    /** The running AI fills of every other preview of the Workspace. */
    @Query(
            "select p.aiFillRunId from ImportPreview p where p.aiFillStatus = vn.tsolve.ticket.entity.AiFillStatus.RUNNING"
                    + " and p.id <> :previewId")
    List<UUID> findOtherAiFillRuns(@Param("previewId") long previewId);

    /**
     * Runs with no progress since {@code before}, and runs no job picked up: those have no time of their own, so one
     * queued just now is included too.
     */
    @Query(
            "select p.aiFillRunId from ImportPreview p where p.aiFillStatus = vn.tsolve.ticket.entity.AiFillStatus.RUNNING"
                    + " and (p.aiFillUpdatedAt is null or p.aiFillUpdatedAt < :before)")
    List<UUID> findStuckAiFillRuns(@Param("before") Instant before);

    /** The caller's open preview, before a new upload or pull; Drafts stay (AC-004.6). Rows go through ON DELETE CASCADE. */
    @Modifying
    @Query("delete from ImportPreview p where p.owner = :owner and p.draftSavedAt is null")
    int deleteByOwner(@Param("owner") String owner);

    /** Previews for the daily cleanup; Drafts stay (AC-004.6). */
    @Query("select p.id from ImportPreview p where p.createdAt < :before and p.draftSavedAt is null")
    List<Long> findIdsCreatedBefore(@Param("before") Instant before);

    List<ImportPreview> findByOwnerAndDraftSavedAtIsNotNullOrderByDraftSavedAtDesc(String owner);
}
