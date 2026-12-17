package vn.tsolve.wiki.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.wiki.entity.SpaceConfluenceLink;

public interface SpaceConfluenceLinkRepository extends JpaRepository<SpaceConfluenceLink, UUID> {
    Optional<SpaceConfluenceLink> findBySpaceId(long spaceId);

    boolean existsBySpaceKey(String spaceKey);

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
}
