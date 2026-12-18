package vn.tsolve.search.feedback.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.search.feedback.entity.TicketFeedback;

public interface TicketFeedbackRepository extends JpaRepository<TicketFeedback, UUID> {
    @Modifying
    @Query(value = """
                    INSERT INTO ticket_feedback (ticket_id, user_id, rating, comment, channel)
                    VALUES (:ticketId, :userId, :rating, :comment, :channel)
                    ON CONFLICT (ticket_id, user_id) DO UPDATE
                    SET rating = EXCLUDED.rating, comment = EXCLUDED.comment,
                        channel = EXCLUDED.channel, updated_at = now()
                    """, nativeQuery = true)
    void upsert(
            @Param("ticketId") UUID ticketId,
            @Param("userId") UUID userId,
            @Param("rating") String rating,
            @Param("comment") String comment,
            @Param("channel") String channel);

    @Query(value = """
                    SELECT count(*) FILTER (WHERE f.rating = 'HELPFUL') AS helpful,
                           count(*) FILTER (WHERE f.rating = 'NOT_HELPFUL') AS not_helpful
                    FROM ticket_feedback f
                    JOIN ticket t ON t.ticket_id = f.ticket_id
                    WHERE t.public_id = :ticketId
                      AND (CAST(:since AS timestamptz) IS NULL OR f.updated_at > :since)
                    """, nativeQuery = true)
    List<Object[]> countByTicketPublicIdSince(@Param("ticketId") UUID ticketId, @Param("since") Instant since);
}
