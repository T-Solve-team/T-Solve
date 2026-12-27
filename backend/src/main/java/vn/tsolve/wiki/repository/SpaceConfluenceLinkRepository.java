package vn.tsolve.wiki.repository;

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
import vn.tsolve.wiki.entity.SpaceConfluenceLink;
import vn.tsolve.wiki.repository.AccessRepository.AccessSql;

public interface SpaceConfluenceLinkRepository extends JpaRepository<SpaceConfluenceLink, UUID> {
    Optional<SpaceConfluenceLink> findBySpaceId(long spaceId);

    boolean existsBySpaceKey(String spaceKey);

    /** AC-009.15: a synchronisation writes only while it holds the row; an unlinked Space has none. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SpaceConfluenceLink l where l.id = :id")
    Optional<SpaceConfluenceLink> lockById(@Param("id") UUID id);

    /** BUG-531: unlink and a credential change take the row the synchronisation writes under. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SpaceConfluenceLink l where l.spaceId = :spaceId")
    Optional<SpaceConfluenceLink> lockBySpaceId(@Param("spaceId") long spaceId);

    /** AC-009.4: any folder or document, Published or in the trash. */
    @Query(
            value = "SELECT EXISTS (SELECT 1 FROM folder WHERE space_id = :spaceId)"
                    + " OR EXISTS (SELECT 1 FROM wiki_document WHERE space_id = :spaceId)",
            nativeQuery = true)
    boolean spaceHoldsContent(@Param("spaceId") long spaceId);

    /** AC-009.15: a linked Space holds only Confluence pages (no file, no trash); passages go by cascade. */
    @Modifying
    @Query(value = "DELETE FROM wiki_document WHERE space_id = :spaceId", nativeQuery = true)
    void deleteDocumentsOfSpace(@Param("spaceId") long spaceId);

    @Modifying
    @Query(value = "DELETE FROM folder WHERE space_id = :spaceId", nativeQuery = true)
    void deleteFoldersOfSpace(@Param("spaceId") long spaceId);

    /** AC-009.5: linked Spaces with a saved page selection whose Space and Department are Active. */
    @Query(
            value = "SELECT l.space_id FROM wiki_confluence_link l JOIN space s ON s.space_id = l.space_id"
                    + " WHERE l.default_selected IS NOT NULL AND "
                    + AccessSql.ACTIVE_SPACE,
            nativeQuery = true)
    List<Long> findSyncableSpaces();

    /**
     * AC-009.5, AC-009.6: at most one synchronisation per Space. A reservation older than {@code staleBefore} (a
     * worker that died) is taken over. Answers 1 when this call reserved it.
     */
    @Modifying
    @Query(
            value = "UPDATE wiki_confluence_link SET sync_state = 'QUEUED', sync_reserved_at = :now, updated_at = :now"
                    + " WHERE space_id = :spaceId AND (sync_state = 'IDLE' OR sync_reserved_at < :staleBefore)",
            nativeQuery = true)
    int reserve(@Param("spaceId") long spaceId, @Param("now") Instant now, @Param("staleBefore") Instant staleBefore);

    @Modifying
    @Query(
            value = "UPDATE wiki_confluence_link SET sync_state = 'IDLE', sync_reserved_at = NULL"
                    + " WHERE wiki_confluence_link_id = :id AND sync_state = 'QUEUED'",
            nativeQuery = true)
    int release(@Param("id") UUID id);

    /** A repeated JobRunr delivery finds the row no longer QUEUED and does nothing. */
    @Modifying
    @Query(
            value = "UPDATE wiki_confluence_link SET sync_state = 'RUNNING', sync_reserved_at = :now"
                    + " WHERE wiki_confluence_link_id = :id AND sync_state = 'QUEUED'",
            nativeQuery = true)
    int start(@Param("id") UUID id, @Param("now") Instant now);

    @Query(value = "SELECT public_id FROM space WHERE space_id = :spaceId", nativeQuery = true)
    UUID findSpacePublicId(@Param("spaceId") long spaceId);
}
