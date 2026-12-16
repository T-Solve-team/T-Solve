package vn.tsolve.ticket.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.ticket.entity.SolutionUseEntry;

public interface SolutionUseRepository extends JpaRepository<SolutionUseEntry, UUID> {

    interface IssueUse {
        String getIssueKey();

        UUID getTicketPublicId();

        UUID getAccountId();

        Instant getUsedAt();
    }

    @Modifying(flushAutomatically = true)
    @Query(value = """
            insert into solution_use (issue_key, ticket_id, account_id, used_at)
            values (:issueKey, :ticketId, :accountId, :usedAt)
            on conflict (issue_key) do update
            set ticket_id = excluded.ticket_id,
                account_id = excluded.account_id,
                used_at = excluded.used_at
            """, nativeQuery = true)
    void upsertResolverUse(
            @Param("issueKey") String issueKey,
            @Param("ticketId") UUID ticketId,
            @Param("accountId") UUID accountId,
            @Param("usedAt") Instant usedAt);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            insert into solution_use (issue_key, ticket_id, account_id, used_at)
            values (:issueKey, :ticketId, null, :usedAt)
            on conflict (issue_key) do nothing
            """, nativeQuery = true)
    void insertAutomaticUse(
            @Param("issueKey") String issueKey, @Param("ticketId") UUID ticketId, @Param("usedAt") Instant usedAt);

    @Query("""
            select u.issueKey as issueKey, t.publicId as ticketPublicId,
                   u.accountId as accountId, u.usedAt as usedAt
            from SolutionUseEntry u join Ticket t on t.id = u.ticketId
            where u.issueKey in :issueKeys and u.accountId is not null
            """)
    List<IssueUse> findResolverUses(@Param("issueKeys") Collection<String> issueKeys);

    @Query(value = "select count(*) from solution_use where ticket_id = :ticketId", nativeQuery = true)
    long countByTicketId(@Param("ticketId") UUID ticketId);
}
