package vn.tsolve.search.query.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.search.embedding.repository.PgVector;
import vn.tsolve.search.embedding.service.impl.EmbeddingCatchUpJob;
import vn.tsolve.search.query.dto.RankFilter;
import vn.tsolve.search.query.dto.TicketSearchResultResponse;
import vn.tsolve.search.query.service.TicketRankingService;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

@SpringBootTest
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused",
            "OLLAMA_BASE_URL=http://127.0.0.1:11434",
            "OLLAMA_CHAT_MODEL=test",
            "SEARCH_DEV_SCOPE=",
            "SEARCH_MIN_SIMILARITY=0.5"
        })
class TicketRankingRepositoryIT {
    @ServiceConnection
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    static {
        DB.start();
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TicketRankingService ranking;

    @MockBean
    private EmbeddingClient embeddings;

    @MockBean
    private EmbeddingCatchUpJob catchUpJob;

    private final UUID departmentPublicId = UUID.randomUUID();
    private final UUID otherPublicId = UUID.randomUUID();
    private long department;
    private long deletedDepartment;
    private long outsideDepartment;
    private UUID project;
    private UUID outsideProject;
    private long ticketSequence;
    private UUID best;
    private UUID tied;
    private UUID weaker;
    private UUID undated;

    @BeforeEach
    void seed() {
        jdbc.execute("TRUNCATE ticket_decision, ticket, project, department CASCADE");
        ticketSequence = 0;
        department = department("IT", "ACTIVE", departmentPublicId);
        project = project(department, "ITSUP");
        best = ticket(project, "BEST", "PUBLISHED", "2026-10-01", "VPN 50%_off\\", "CSV");
        tied = ticket(project, "TIED", "PUBLISHED", "2026-10-01", "VPN 50%_off\\", "CSV");
        weaker = ticket(project, "WEAKER", "PUBLISHED", "2026-10-02", "VPN", "MANUAL");
        undated = ticket(project, "UNDATED", "PUBLISHED", null, "VPN", "CSV");
        vector(best, 1, 0);
        vector(tied, 1, 0);
        vector(weaker, 0.8f, 0.6f);
        vector(undated, 0.6f, 0.8f);
        vector(ticket(project, "LOW", "PUBLISHED", "2026-10-03", "VPN 50ABoff\\", "CSV"), 0, 1);
        ticket(project, "NO-VECTOR", "PUBLISHED", "2026-10-04", "VPN", "CSV");
        vector(ticket(project, "HIDDEN", "UNPUBLISHED", "2026-10-05", "VPN", "CSV"), 1, 0);
        deletedDepartment = department("OLD", "DELETED", UUID.randomUUID());
        vector(ticket(project(deletedDepartment, "OLD"), "DELETED", "PUBLISHED", "2026-10-05", "VPN", "CSV"), 1, 0);
        outsideDepartment = department("HR", "ACTIVE", otherPublicId);
        outsideProject = project(outsideDepartment, "HR");
        vector(ticket(outsideProject, "OUTSIDE", "PUBLISHED", "2026-10-05", "VPN", "CSV"), 1, 0);
        when(embeddings.embed(any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            return List.of(queryVector());
        });
    }

    @Test
    void searchJoinsProjectByPublicId_BUG_153() {
        assertProjectJoined();
    }

    @Test
    void searchJoinsLegacyProjectUuid_BUG_153() {
        Long projectId = jdbc.queryForObject("SELECT project_id FROM project WHERE public_id = ?", Long.class, project);
        jdbc.update("UPDATE ticket SET project_id = ? WHERE project_id = ?", new UUID(0, projectId), project);
        assertProjectJoined();
    }

    private void assertProjectJoined() {
        var semantic = rank(RankFilter.NONE, PageRequest.of(0, 2));
        assertThat(semantic.getTotalElements()).isEqualTo(4);
        assertThat(semantic.getContent())
                .extracting(row -> row.project().projectId())
                .containsOnly(project);
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        var keyword = rank(RankFilter.NONE, PageRequest.of(0, 2));
        assertThat(keyword.getTotalElements()).isEqualTo(6);
        assertThat(keyword.getContent())
                .extracting(row -> row.project().projectId())
                .containsOnly(project);
    }

    @Test
    void ranksBySimilarityAboveCutOff_AC_007_1() {
        var first = rank(RankFilter.NONE, PageRequest.of(0, 2));
        var second = rank(RankFilter.NONE, PageRequest.of(1, 2));
        assertThat(first.getTotalElements()).isEqualTo(4);
        assertThat(first.stream().map(TicketSearchResultResponse::title)).containsExactly("BEST", "TIED");
        assertThat(second.stream().map(TicketSearchResultResponse::title)).containsExactly("WEAKER", "UNDATED");
        float[] opposite = queryVector();
        opposite[0] = -1;
        when(embeddings.embed(any())).thenReturn(List.of(opposite));
        assertThat(rank(RankFilter.NONE, PageRequest.of(0, 20))).isEmpty();
    }

    @Test
    void showsOneTicketPerSolutionAndCountsIt_AC_007_1_BUG_372() {
        jdbc.update("UPDATE ticket SET root_cause = 'Root cause of BEST' WHERE title = 'TIED'");

        var first = rank(RankFilter.NONE, PageRequest.of(0, 2));
        var second = rank(RankFilter.NONE, PageRequest.of(1, 2));

        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.stream().map(TicketSearchResultResponse::title)).containsExactly("BEST", "WEAKER");
        assertThat(second.stream().map(TicketSearchResultResponse::title)).containsExactly("UNDATED");
    }

    @Test
    void keywordFallbackShowsOneTicketPerSolution_AC_007_2_BUG_372() {
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        jdbc.update("UPDATE ticket SET root_cause = 'Root cause of BEST' WHERE title = 'TIED'");

        var result = rank(RankFilter.NONE, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isEqualTo(5);
        assertThat(result.stream().map(TicketSearchResultResponse::title))
                .containsExactly("NO-VECTOR", "LOW", "WEAKER", "TIED", "UNDATED");
    }

    @Test
    void neverReturnsUnpublishedOrDeletedDepartment_AC_007_1() {
        assertThat(rank(RankFilter.NONE, PageRequest.of(0, 20)).stream().map(TicketSearchResultResponse::title))
                .containsExactly("BEST", "TIED", "WEAKER", "UNDATED");
    }

    @Test
    void ranksOnlyUsablePublishedAndNeedsUpdateSolutions_AC_007_1() {
        Scope member = seedSolutionScopes();

        var first = ranking.rank("VPN", "VPN", RankFilter.NONE, member, PageRequest.of(0, 2))
                .page();
        var second = ranking.rank("VPN", "VPN", RankFilter.NONE, member, PageRequest.of(1, 2))
                .page();

        assertThat(first.getTotalElements()).isEqualTo(6);
        assertThat(first).extracting(TicketSearchResultResponse::title).containsExactly("BEST", "TIED");
        assertThat(second).extracting(TicketSearchResultResponse::title).containsExactly("COMPANY", "MEMBER");
    }

    @Test
    void ranksCompanySolutionsForUsersWithoutDepartmentsOrProjects_AC_009_1() {
        seedSolutionScopes();

        var result = ranking.rank("VPN", "VPN", RankFilter.NONE, Scope.empty(), PageRequest.of(0, 5))
                .page();

        assertThat(result).extracting(TicketSearchResultResponse::title).containsExactly("COMPANY");
    }

    @Test
    void fallbackUsesTheSameSolutionVisibilityAndCounts_AC_007_2() {
        Scope member = seedSolutionScopes();
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());

        var result = ranking.rank("unused", "VPN", RankFilter.NONE, member, PageRequest.of(0, 3));

        assertThat(result.isFallback()).isTrue();
        assertThat(result.page().getTotalElements()).isEqualTo(8);
        assertThat(result.page())
                .extracting(TicketSearchResultResponse::title)
                .containsExactly("MEMBER", "COMPANY", "NO-VECTOR");
    }

    @Test
    void matchesKeywordLiterallyNewestFirst_AC_007_2() {
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        var literal = ranking.rank("unused", "50%_off\\", RankFilter.NONE, scope(), PageRequest.of(0, 1));
        assertThat(literal.isFallback()).isTrue();
        assertThat(literal.page().getTotalElements()).isEqualTo(2);
        assertThat(literal.page().getContent().getFirst().title()).isEqualTo("TIED");
        var result = rank(RankFilter.NONE, PageRequest.of(0, 20));
        assertThat(result.stream().map(TicketSearchResultResponse::title))
                .containsExactly("NO-VECTOR", "LOW", "WEAKER", "TIED", "BEST", "UNDATED");
    }

    @Test
    void fallbackMatchesDescription_AC_007_2() {
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        jdbc.update("UPDATE ticket SET description = ? WHERE title = 'BEST'", "Printer jam: 50%_off\\");
        jdbc.update("UPDATE ticket SET description = ? WHERE title = 'TIED'", "Printer jam: 50ABoff\\");
        var result = ranking.rank("unused", "PRINTER jam: 50%_off\\", RankFilter.NONE, scope(), PageRequest.of(0, 20));
        assertThat(result.isFallback()).isTrue();
        assertThat(result.page().getContent())
                .extracting(TicketSearchResultResponse::title)
                .containsExactly("BEST");
    }

    @Test
    void appliesFiltersAndInclusiveDates_AC_007_3() {
        LocalDate day = LocalDate.parse("2026-10-01");
        RankFilter filter = new RankFilter(departmentPublicId, null, "CSV", null, null, false, day, day);
        assertThat(rank(filter, PageRequest.of(0, 20)).stream().map(TicketSearchResultResponse::title))
                .containsExactly("BEST", "TIED");
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        assertThat(rank(filter, PageRequest.of(0, 20)).stream().map(TicketSearchResultResponse::title))
                .containsExactly("TIED", "BEST");
    }

    @Test
    void returnsEmptyForDepartmentOutsideScope_AC_007_3() {
        for (UUID id : List.of(otherPublicId, UUID.randomUUID())) {
            assertThat(rank(new RankFilter(id, null, null, null, null, false, null, null), PageRequest.of(0, 20)))
                    .isEmpty();
        }
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        assertThat(rank(
                        new RankFilter(otherPublicId, null, null, null, null, false, null, null),
                        PageRequest.of(0, 20)))
                .isEmpty();
    }

    @Test
    void combinesProjectScopeStatusAndMineInBothRankingPaths_AC_007_3() {
        Scope member = seedSolutionScopes();
        UUID writer = user();
        Scope author = new Scope(
                member.departmentIds(), member.managedProjectIds(), member.memberProjectIds(), Optional.of(writer));
        UUID otherWriterTicket = scopedTicket(outsideProject, "ANOTHER-WRITER", "NEEDS_UPDATE", "COMPANY");
        scopedTicket(outsideProject, "MINE-PUBLISHED", "PUBLISHED", "COMPANY");
        scopedTicket(outsideProject, "MINE-OTHER-SCOPE", "NEEDS_UPDATE", "PROJECT");
        scopedTicket(project(outsideDepartment, "HR-OPS"), "MINE-OTHER-PROJECT", "NEEDS_UPDATE", "COMPANY");
        jdbc.update("UPDATE ticket SET writer_id = ? WHERE ticket_id = ?", user(), otherWriterTicket);
        jdbc.update(
                "UPDATE ticket SET writer_id = ? WHERE title IN ('COMPANY', 'MEMBER', 'NONMEMBER',"
                        + " 'MINE-PUBLISHED', 'MINE-OTHER-SCOPE', 'MINE-OTHER-PROJECT')",
                writer);
        RankFilter mine =
                new RankFilter(otherPublicId, outsideProject, "CSV", "NEEDS_UPDATE", "COMPANY", true, null, null);
        RankFilter invisibleProject = new RankFilter(null, project, null, null, "PROJECT", true, null, null);
        RankFilter allWriters =
                new RankFilter(otherPublicId, outsideProject, "CSV", "NEEDS_UPDATE", "COMPANY", false, null, null);
        PageRequest first = PageRequest.of(0, 1);

        for (boolean fallback : List.of(false, true)) {
            if (fallback) when(embeddings.embed(any())).thenThrow(new AiUnavailableException());

            var mineResult = ranking.rank("VPN", "VPN", mine, author, first);
            assertThat(mineResult.isFallback()).isEqualTo(fallback);
            assertThat(mineResult.page().getTotalElements()).isEqualTo(1);
            assertThat(mineResult.page())
                    .extracting(TicketSearchResultResponse::title)
                    .containsExactly("COMPANY");
            assertThat(ranking.rank("VPN", "VPN", mine, member, first).page()).isEmpty();
            assertThat(ranking.rank("VPN", "VPN", invisibleProject, author, first)
                            .page())
                    .isEmpty();
            assertThat(ranking.rank("VPN", "VPN", allWriters, member, first)
                            .page()
                            .getTotalElements())
                    .isEqualTo(2);
        }
    }

    @Test
    void answersWithNoFilterAtAll_AC_007_3() {
        assertThat(rank(RankFilter.NONE, PageRequest.of(0, 20)).getTotalElements())
                .isEqualTo(4);
        when(embeddings.embed(any())).thenThrow(new AiUnavailableException());
        assertThat(rank(RankFilter.NONE, PageRequest.of(0, 20)).getTotalElements())
                .isEqualTo(6);
    }

    @Test
    void returnsStatusScopeRatingCountAndRoundedHelpfulRate_AC_007_4() {
        feedback(best, "HELPFUL");
        feedback(best, "HELPFUL");
        feedback(best, "NOT_HELPFUL");
        feedback(tied, "HELPFUL");
        feedback(tied, "NOT_HELPFUL");
        jdbc.update("UPDATE ticket SET status = 'NEEDS_UPDATE', solution_scope = 'COMPANY' WHERE ticket_id = ?", best);
        var rows = rank(RankFilter.NONE, PageRequest.of(0, 20)).getContent();
        assertThat(rows)
                .extracting(TicketSearchResultResponse::status)
                .containsExactly("NEEDS_UPDATE", "PUBLISHED", "PUBLISHED", "PUBLISHED");
        assertThat(rows)
                .extracting(TicketSearchResultResponse::solutionScope)
                .containsExactly("COMPANY", "DEPARTMENT", "DEPARTMENT", "DEPARTMENT");
        assertThat(rows).extracting(TicketSearchResultResponse::ratingCount).containsExactly(3L, 2L, 0L, 0L);
        assertThat(rows).extracting(TicketSearchResultResponse::helpfulRate).containsExactly(67, 50, null, null);
        assertThat(rows.getFirst().excerpt()).isEqualTo("VPN 50%_off\\ Restart router");
    }

    @Test
    void returnsResolvedAtAsStartOfVietnamDayOrNull_AC_007_5() {
        var rows = rank(RankFilter.NONE, PageRequest.of(0, 20)).getContent();
        assertThat(rows.getFirst().resolvedAt()).isEqualTo(OffsetDateTime.parse("2026-10-01T00:00:00+07:00"));
        assertThat(rows.getLast().resolvedAt()).isNull();
    }

    @Test
    void usesJiraProjectKeyAsProjectName_AC_006_6() {
        var row = rank(RankFilter.NONE, PageRequest.of(0, 20)).getContent().getFirst();
        assertThat(row.project().name()).isEqualTo("ITSUP");
        assertThat(row.project().projectId()).isEqualTo(project);
        assertThat(row.department().departmentId()).isEqualTo(departmentPublicId);
        assertThat(row.department().name()).isEqualTo("IT");
        assertThat(row.ticketId())
                .isEqualTo(jdbc.queryForObject("SELECT public_id FROM ticket WHERE ticket_id = ?", UUID.class, best));
    }

    private Page<TicketSearchResultResponse> rank(RankFilter filter, PageRequest page) {
        return ranking.rank("VPN", "VPN", filter, scope(), page).page();
    }

    private Scope scope() {
        return new Scope(Set.of(department, deletedDepartment), Set.of(), Set.of(), Optional.empty());
    }

    private Scope seedSolutionScopes() {
        jdbc.update("UPDATE ticket SET solution_scope = 'COMPANY' WHERE title = 'DELETED'");
        scopedTicket(outsideProject, "COMPANY", "NEEDS_UPDATE", "COMPANY");
        scopedTicket(outsideProject, "MEMBER", "PUBLISHED", "PROJECT");
        scopedTicket(project, "NONMEMBER", "NEEDS_UPDATE", "PROJECT");
        scopedTicket(project, "DRAFT", "DRAFT", "COMPANY");
        long memberProject =
                jdbc.queryForObject("SELECT project_id FROM project WHERE public_id = ?", Long.class, outsideProject);
        return new Scope(Set.of(department, deletedDepartment), Set.of(), Set.of(memberProject), Optional.empty());
    }

    private UUID scopedTicket(UUID projectId, String title, String status, String scope) {
        UUID id = ticket(projectId, title, status, "2026-10-06", "VPN", "CSV");
        jdbc.update("UPDATE ticket SET solution_scope = ? WHERE ticket_id = ?", scope, id);
        vector(id, 1, 0);
        return id;
    }

    private static float[] queryVector() {
        float[] vector = new float[EmbeddingClient.DIMENSIONS];
        vector[0] = 1;
        return vector;
    }

    private void vector(UUID ticket, float first, float second) {
        float[] vector = queryVector();
        vector[0] = first;
        vector[1] = second;
        jdbc.update(
                "INSERT INTO ticket_embedding(ticket_id,embedding,model) VALUES (?,CAST(? AS vector),'bge-m3')",
                ticket,
                PgVector.literal(vector));
    }

    private long department(String name, String status, UUID publicId) {
        return jdbc.queryForObject(
                "INSERT INTO department(name,status,public_id) VALUES (?,?,?) RETURNING department_id",
                Long.class,
                name,
                status,
                publicId);
    }

    private UUID project(long departmentId, String key) {
        return jdbc.queryForObject(
                "INSERT INTO project(department_id,jira_project_key) VALUES (?,?) RETURNING public_id",
                UUID.class,
                departmentId,
                key);
    }

    private UUID ticket(UUID projectId, String title, String status, String date, String symptoms, String source) {
        return jdbc.queryForObject(
                """
                INSERT INTO ticket(ticket_id, source_ticket_id, project_id, source, status, title, writer,
                    symptoms, root_cause, resolution_steps, scope, resolved_date)
                VALUES (?,?,?,?,?,?,'writer',?,?,E'  Restart\\nrouter  ','Scope',CAST(? AS date)) RETURNING ticket_id
                """,
                UUID.class,
                new UUID(0, ++ticketSequence),
                title,
                projectId,
                source,
                status,
                title,
                symptoms,
                // Its own root cause, so only a test that copies a Solution makes two tickets the same (BUG-372).
                "Root cause of " + title,
                date);
    }

    private void feedback(UUID ticket, String rating) {
        jdbc.update(
                "INSERT INTO ticket_feedback(ticket_id,user_id,rating,channel) VALUES (?,?,?,'WEB')",
                ticket,
                user(),
                rating);
    }

    private UUID user() {
        return jdbc.queryForObject(
                "INSERT INTO app_user(email,status,created_at) VALUES (?,'ACTIVE',now()) RETURNING id",
                UUID.class,
                UUID.randomUUID() + "@example.test");
    }
}
