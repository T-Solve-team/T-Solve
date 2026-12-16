package vn.tsolve.tracker.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.entity.IssueAnswerToken;

public interface IssueAnswerTokenRepository extends JpaRepository<IssueAnswerToken, UUID> {

    /** The token whose SHA-256 hex hash is {@code tokenHash} (AC-017.5: the raw token is never stored). */
    Optional<IssueAnswerToken> findByTokenHash(String tokenHash);

    List<IssueAnswerToken> findBySuggestionId(UUID suggestionId);

    /**
     * Marks the token used only while it is neither used nor expired, so of two tabs at once one wins (edge row 109).
     * Returns 1 when claimed, 0 otherwise.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update IssueAnswerToken t
               set t.usedAt = :now
             where t.id = :id and t.usedAt is null and t.expiredAt is null
            """)
    int claim(@Param("id") UUID id, @Param("now") Instant now);

    /** Expires the other unused token of the same suggestion once one was claimed (AC-017.4, edge row 109). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update IssueAnswerToken t
               set t.expiredAt = :now
             where t.suggestionId = :suggestionId and t.id <> :claimedId
               and t.usedAt is null and t.expiredAt is null
            """)
    int expireSiblings(
            @Param("suggestionId") UUID suggestionId, @Param("claimedId") UUID claimedId, @Param("now") Instant now);

    /** Expires every unused token of a suggestion, e.g. when the Issue moves into Done (TR3). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update IssueAnswerToken t
               set t.expiredAt = :now
             where t.suggestionId = :suggestionId and t.usedAt is null and t.expiredAt is null
            """)
    int expireAllUnused(@Param("suggestionId") UUID suggestionId, @Param("now") Instant now);

    /** Removes a pair left by a crashed earlier run; the caller does this only while no comment was posted. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from IssueAnswerToken t where t.suggestionId = :suggestionId")
    int deleteBySuggestion(@Param("suggestionId") UUID suggestionId);
}
