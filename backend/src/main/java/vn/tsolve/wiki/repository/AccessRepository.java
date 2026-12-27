package vn.tsolve.wiki.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.tsolve.wiki.entity.WikiDocument;

public interface AccessRepository extends Repository<WikiDocument, UUID> {
    @Query(
            value = "SELECT s.space_id FROM space s WHERE s.public_id = :spaceId AND " + AccessSql.ACTIVE_SPACE,
            nativeQuery = true)
    Optional<Long> findActiveSpace(@Param("spaceId") UUID spaceId);

    @Query(
            value = "SELECT s.space_id FROM space s WHERE s.public_id = :spaceId AND " + AccessSql.ACTIVE_SPACE
                    + " FOR UPDATE OF s",
            nativeQuery = true)
    Optional<Long> lockActiveSpace(@Param("spaceId") UUID spaceId);

    @Query(
            value =
                    "SELECT s.public_id FROM folder f JOIN space s ON s.space_id = f.space_id WHERE f.folder_id = :folderId",
            nativeQuery = true)
    Optional<UUID> findFolderSpace(@Param("folderId") UUID folderId);

    @Query(
            value = "SELECT EXISTS (SELECT 1 FROM space s WHERE s.space_id = :spaceId AND " + AccessSql.MANAGES_SPACE
                    + ")",
            nativeQuery = true)
    boolean managesSpace(@Param("userId") UUID userId, @Param("spaceId") long spaceId);

    @Query(
            value = "SELECT EXISTS (SELECT 1 FROM space s WHERE s.space_id = :spaceId AND " + AccessSql.VIEWABLE_SPACE
                    + ")",
            nativeQuery = true)
    boolean canViewSpace(@Param("userId") UUID userId, @Param("spaceId") long spaceId);

    /** A linked Space is read-only: its content changes only through the Confluence synchronisation (AC-009.12). */
    @Query(
            value = "SELECT EXISTS (SELECT 1 FROM wiki_confluence_link l WHERE l.space_id = :spaceId)",
            nativeQuery = true)
    boolean isConfluenceLinked(@Param("spaceId") long spaceId);

    @Query(
            value = "SELECT w.wiki_document_id FROM wiki_document w JOIN space s ON s.space_id = w.space_id "
                    + "WHERE w.wiki_document_id IN (:ids) AND " + AccessSql.VIEWABLE_DOCUMENT,
            nativeQuery = true)
    Set<UUID> findAvailableDocuments(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

    @Query(
            value = "SELECT w.wiki_document_id FROM wiki_document w JOIN space s ON s.space_id = w.space_id "
                    + "WHERE w.wiki_document_id IN (:ids) AND " + AccessSql.VIEWABLE_DOCUMENT + AccessSql.AI_SOURCE,
            nativeQuery = true)
    Set<UUID> findAvailableSources(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

    @Query(
            value = "SELECT w.title FROM wiki_document w JOIN space s ON s.space_id = w.space_id "
                    + "WHERE w.wiki_document_id = :id AND " + AccessSql.VIEWABLE_DOCUMENT + AccessSql.AI_SOURCE,
            nativeQuery = true)
    Optional<String> findViewableTitle(@Param("userId") UUID userId, @Param("id") UUID id);

    @Query(value = AccessSql.BEST_PASSAGES + AccessSql.VIEWABLE_DOCUMENT + AccessSql.RANK_PASSAGES, nativeQuery = true)
    List<PassageRow> nearestVisible(
            @Param("userId") UUID userId,
            @Param("vector") String vector,
            @Param("minSimilarity") double minSimilarity,
            @Param("limit") int limit);

    @Query(
            value = AccessSql.BEST_PASSAGES + AccessSql.PUBLISHED_DOCUMENT + " AND w.visibility = 'COMPANY_WIDE' "
                    + AccessSql.RANK_PASSAGES,
            nativeQuery = true)
    List<PassageRow> nearestCompanyWide(
            @Param("vector") String vector, @Param("minSimilarity") double minSimilarity, @Param("limit") int limit);

    @Query(
            value = AccessSql.BEST_PASSAGES
                    + AccessSql.VIEWABLE_DOCUMENT
                    + AccessSql.OF_TYPES
                    + AccessSql.RANK_PASSAGES,
            nativeQuery = true)
    List<PassageRow> nearestVisibleOfTypes(
            @Param("userId") UUID userId,
            @Param("vector") String vector,
            @Param("minSimilarity") double minSimilarity,
            @Param("limit") int limit,
            @Param("types") Collection<String> types);

    @Query(
            value = AccessSql.BEST_PASSAGES + AccessSql.PUBLISHED_DOCUMENT + " AND w.visibility = 'COMPANY_WIDE' "
                    + AccessSql.OF_TYPES + AccessSql.RANK_PASSAGES,
            nativeQuery = true)
    List<PassageRow> nearestCompanyWideOfTypes(
            @Param("vector") String vector,
            @Param("minSimilarity") double minSimilarity,
            @Param("limit") int limit,
            @Param("types") Collection<String> types);

    @Query(value = """
            SELECT wiki_document_id AS "documentId", text
            FROM (
                SELECT wiki_document_id, position, text,
                    row_number() OVER nearest AS passage_number,
                    sum(length(text)) OVER nearest AS total_chars
                FROM wiki_chunk
                WHERE wiki_document_id IN (:ids)
                WINDOW nearest AS (
                    PARTITION BY wiki_document_id
                    ORDER BY embedding <=> CAST(:vector AS vector), position
                    ROWS UNBOUNDED PRECEDING
                )
            ) ranked
            WHERE passage_number = 1 OR (passage_number <= :maxPassages AND total_chars <= :maxChars)
            ORDER BY wiki_document_id, position
            """, nativeQuery = true)
    List<PassageText> nearestPassages(
            @Param("ids") Collection<UUID> ids,
            @Param("vector") String vector,
            @Param("maxPassages") int maxPassages,
            @Param("maxChars") int maxChars);

    @Query(
            value = "SELECT s.public_id AS \"spaceId\", s.name FROM space s WHERE " + AccessSql.MANAGES_SPACE
                    + " ORDER BY s.name, s.public_id",
            nativeQuery = true)
    List<SpaceRow> findManagedSpaces(@Param("userId") UUID userId);

    @Query(
            value = "SELECT s.public_id AS \"spaceId\", s.name FROM space s WHERE " + AccessSql.VIEWABLE_SPACE
                    + " ORDER BY s.name, s.public_id",
            nativeQuery = true)
    List<SpaceRow> findViewableSpaces(@Param("userId") UUID userId);

    interface PassageText {
        UUID getDocumentId();

        String getText();
    }

    interface PassageRow extends PassageText {
        String getTitle();

        double getSimilarity();
    }

    interface SpaceRow {
        UUID getSpaceId();

        String getName();
    }

    /** Shared predicates use the aliases s (Space) and w (document); access is always read from current rows. */
    final class AccessSql {
        public static final String ACTIVE_SPACE = """
                s.status = 'ACTIVE'
                AND EXISTS (SELECT 1 FROM department d WHERE d.department_id = s.department_id AND d.status = 'ACTIVE')
                """;

        public static final String VIEWABLE_SPACE = ACTIVE_SPACE + """
                AND EXISTS (SELECT 1 FROM app_user u WHERE u.id = :userId AND u.status = 'ACTIVE' AND (
                      EXISTS (SELECT 1 FROM space_manager sm JOIN user_role r ON r.user_id = sm.user_id AND r.role = 'KNOWLEDGE_MANAGER'
                              WHERE sm.space_id = s.space_id AND sm.user_id = u.id)
                   OR s.department_id IN (
                          SELECT ud.department_id FROM user_department ud WHERE ud.user_id = u.id
                          UNION
                          SELECT pr.department_id FROM project_membership m JOIN project pr ON pr.public_id = m.project_id
                          WHERE m.user_id = u.id AND m.role_in_project = 'MEMBER'
                            AND EXISTS (SELECT 1 FROM user_role r WHERE r.user_id = u.id AND r.role = 'TICKET_RESOLVER'))
                   OR EXISTS (SELECT 1 FROM space_permission p WHERE p.space_id = s.space_id AND p.user_id = u.id)
                   OR EXISTS (SELECT 1 FROM space_permission p JOIN department pd ON pd.department_id = p.department_id AND pd.status = 'ACTIVE'
                              WHERE p.space_id = s.space_id AND p.department_id IN (
                          SELECT ud.department_id FROM user_department ud WHERE ud.user_id = u.id
                          UNION
                          SELECT pr.department_id FROM project_membership m JOIN project pr ON pr.public_id = m.project_id
                          WHERE m.user_id = u.id AND m.role_in_project = 'MEMBER'
                            AND EXISTS (SELECT 1 FROM user_role r WHERE r.user_id = u.id AND r.role = 'TICKET_RESOLVER')))))
                """;

        public static final String PUBLISHED_DOCUMENT = "w.status = 'PUBLISHED' AND " + ACTIVE_SPACE;

        public static final String MANAGES_SPACE = ACTIVE_SPACE + """
                AND EXISTS (SELECT 1 FROM space_manager sm
                    JOIN app_user u ON u.id = sm.user_id AND u.status = 'ACTIVE'
                    JOIN user_role r ON r.user_id = u.id AND r.role = 'KNOWLEDGE_MANAGER'
                    WHERE sm.space_id = s.space_id AND u.id = :userId)
                """;

        // A Confluence page whose read restrictions map to no T-Solve access is seen only by the Space's
        // Knowledge Managers (AC-009.11).
        public static final String VIEWABLE_DOCUMENT =
                PUBLISHED_DOCUMENT + """
                AND EXISTS (SELECT 1 FROM app_user viewer WHERE viewer.id = :userId AND viewer.status = 'ACTIVE')
                AND (w.access_unmapped = false OR (""" + MANAGES_SPACE + """
                ))
                AND (w.visibility = 'COMPANY_WIDE' OR (
                """ + VIEWABLE_SPACE + "))";

        /** What the AI features may use: never a page gone from Confluence or one with unmapped access (AC-009.9, AC-009.11). */
        public static final String AI_SOURCE = " AND w.not_at_source = false AND w.access_unmapped = false ";

        private static final String BEST_PASSAGES = """
                SELECT passages.* FROM (
                    SELECT DISTINCT ON (w.wiki_document_id)
                        w.wiki_document_id AS "documentId", w.title, c.text,
                        1 - (c.embedding <=> CAST(:vector AS vector)) AS similarity
                    FROM wiki_document w JOIN space s ON s.space_id = w.space_id
                    JOIN wiki_chunk c ON c.wiki_document_id = w.wiki_document_id
                    WHERE w.index_status = 'INDEXED' AND w.not_at_source = false AND w.access_unmapped = false AND
                """;

        private static final String OF_TYPES = " AND w.document_type IN (:types) ";

        private static final String RANK_PASSAGES = """
                    ORDER BY w.wiki_document_id, c.embedding <=> CAST(:vector AS vector), c.position
                ) passages WHERE passages.similarity >= :minSimilarity
                ORDER BY passages.similarity DESC, passages."documentId" LIMIT :limit
                """;

        private AccessSql() {}
    }
}
