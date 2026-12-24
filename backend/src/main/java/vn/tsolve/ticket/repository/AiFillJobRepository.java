package vn.tsolve.ticket.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.ticket.entity.AiFillJob;

/** The AI fill jobs of the Workspace that have not ended. The updates are no-ops for a job that is gone. */
public interface AiFillJobRepository extends JpaRepository<AiFillJob, UUID> {

    @Query("select j.runId from AiFillJob j")
    List<UUID> findRunIds();

    boolean existsByRunId(UUID runId);

    @Modifying
    @Query("update AiFillJob j set j.updatedAt = :now where j.runId = :runId")
    int touch(@Param("runId") UUID runId, @Param("now") Instant now);

    @Modifying
    @Query("delete from AiFillJob j where j.runId = :runId")
    int deleteRun(@Param("runId") UUID runId);

    @Modifying
    @Query("delete from AiFillJob j where j.runId = :runId and j.updatedAt < :before")
    int deleteIdleSince(@Param("runId") UUID runId, @Param("before") Instant before);
}
