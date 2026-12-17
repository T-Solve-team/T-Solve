package vn.tsolve.wiki.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.tsolve.wiki.entity.WikiConfluenceLink;

public interface WikiConfluenceLinkRepository extends JpaRepository<WikiConfluenceLink, UUID> {
    Optional<WikiConfluenceLink> findBySpaceId(long spaceId);
}
