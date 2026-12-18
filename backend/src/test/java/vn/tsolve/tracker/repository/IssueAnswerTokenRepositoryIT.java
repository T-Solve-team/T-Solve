package vn.tsolve.tracker.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.entity.IssueAnswerToken;
import vn.tsolve.tracker.entity.SuggestionResult;

/** What only PostgreSQL can show for the answer links: unique hashes, one pair per Issue, one claim, the cascade. */
@SpringBootTest
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
class IssueAnswerTokenRepositoryIT {

    @ServiceConnection
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    static {
        DB.start();
    }

    private static final Instant CREATED = Instant.parse("2026-12-14T08:00:00Z");
    private static final String SOLVED_HASH = "a".repeat(64);
    private static final String NOT_SOLVED_HASH = "b".repeat(64);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SuggestionResultRepository suggestions;

    @Autowired
    private IssueAnswerTokenRepository tokens;

    private UUID suggestionId;
    private IssueAnswerToken solved;
    private IssueAnswerToken notSolved;

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM issue_assist_event");
        jdbc.update("DELETE FROM suggestion_result");
        jdbc.update("UPDATE department SET default_project_id = NULL");
        jdbc.update("DELETE FROM project");
        jdbc.update("DELETE FROM department");
        long department =
                jdbc.queryForObject("INSERT INTO department (name) VALUES ('IT') RETURNING department_id", Long.class);
        UUID projectId = jdbc.queryForObject(
                "INSERT INTO project (department_id, jira_project_key) VALUES (?, 'ITSUP') RETURNING public_id",
                UUID.class,
                department);
        suggestionId = suggestions
                .saveAndFlush(new SuggestionResult(projectId, "ITSUP-1", "VPN drops", "Reconnect fails.", CREATED))
                .getId();
        solved = tokens.saveAndFlush(new IssueAnswerToken(suggestionId, AnswerKind.SOLVED, SOLVED_HASH, CREATED));
        notSolved = tokens.saveAndFlush(
                new IssueAnswerToken(suggestionId, AnswerKind.NOT_SOLVED, NOT_SOLVED_HASH, CREATED));
    }

    @Test
    void findsATokenByItsHashOnly_AC_017_5() {
        assertThat(tokens.findByTokenHash(SOLVED_HASH)).hasValueSatisfying(token -> {
            assertThat(token.getId()).isEqualTo(solved.getId());
            assertThat(token.getSuggestionId()).isEqualTo(suggestionId);
            assertThat(token.getKind()).isEqualTo(AnswerKind.SOLVED);
            assertThat(token.isUnused()).isTrue();
        });
        assertThat(tokens.findByTokenHash("c".repeat(64))).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM issue_answer_token", Long.class))
                .isEqualTo(2);
    }

    @Test
    void keepsHashesUniqueAndOnePairPerIssue_AC_017_5() {
        assertThatThrownBy(() -> tokens.saveAndFlush(
                        new IssueAnswerToken(suggestionId, AnswerKind.SOLVED, "d".repeat(64), CREATED)))
                .isInstanceOf(DataIntegrityViolationException.class);
        UUID otherIssue = jdbc.queryForObject("""
                INSERT INTO suggestion_result (project_id, jira_issue_key)
                SELECT project_id, 'ITSUP-2' FROM suggestion_result WHERE suggestion_id = ?
                RETURNING suggestion_id
                """, UUID.class, suggestionId);
        assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO issue_answer_token (suggestion_id, kind, token_hash, created_at)
                        VALUES (?, 'NOT_SOLVED', ?, now())
                        """, otherIssue, SOLVED_HASH))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_issue_answer_token_hash");
        assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO issue_answer_token (suggestion_id, kind, token_hash, created_at)
                        VALUES (?, 'REOPEN', ?, now())
                        """, suggestionId, "e".repeat(64)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void claimsATokenOnceAndExpiresItsSibling_E109() {
        Instant now = Instant.parse("2026-12-14T09:00:00Z");

        int claimed = tokens.claim(solved.getId(), now);
        int expired = tokens.expireSiblings(suggestionId, solved.getId(), now);
        int secondTab = tokens.claim(notSolved.getId(), now.plusSeconds(1));
        int sameTokenAgain = tokens.claim(solved.getId(), now.plusSeconds(2));

        assertThat(claimed).isEqualTo(1);
        assertThat(expired).isEqualTo(1);
        assertThat(secondTab).isZero();
        assertThat(sameTokenAgain).isZero();
        assertThat(tokens.findById(solved.getId())).hasValueSatisfying(token -> {
            assertThat(token.getUsedAt()).isEqualTo(now);
            assertThat(token.getExpiredAt()).isNull();
        });
        assertThat(tokens.findById(notSolved.getId())).hasValueSatisfying(token -> {
            assertThat(token.getUsedAt()).isNull();
            assertThat(token.getExpiredAt()).isEqualTo(now);
        });
    }

    @Test
    void expiresEveryUnusedTokenOfAnIssue_TR3() {
        Instant now = Instant.parse("2026-12-14T10:00:00Z");
        tokens.claim(solved.getId(), now.minusSeconds(60));

        int expired = tokens.expireAllUnused(suggestionId, now);

        assertThat(expired).isEqualTo(1);
        assertThat(tokens.findBySuggestionId(suggestionId))
                .noneMatch(IssueAnswerToken::isUnused)
                .anySatisfy(token -> assertThat(token.getUsedAt()).isNotNull())
                .anySatisfy(token -> assertThat(token.getExpiredAt()).isEqualTo(now));
    }

    @Test
    void deletesThePairOfASuggestionAndCascadesOnSuggestionDelete_AC_017_5() {
        assertThat(tokens.deleteBySuggestion(suggestionId)).isEqualTo(2);
        tokens.saveAndFlush(new IssueAnswerToken(suggestionId, AnswerKind.SOLVED, SOLVED_HASH, CREATED));

        jdbc.update("DELETE FROM suggestion_result WHERE suggestion_id = ?", suggestionId);

        assertThat(tokens.findBySuggestionId(suggestionId)).isEmpty();
    }
}
