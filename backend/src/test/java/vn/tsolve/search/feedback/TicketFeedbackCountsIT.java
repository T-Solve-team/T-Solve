package vn.tsolve.search.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.tsolve.search.feedback.service.TicketFeedbackCounts;
import vn.tsolve.search.feedback.service.TicketFeedbackCounts.FeedbackCounts;
import vn.tsolve.search.scope.service.VisibleScope;
import vn.tsolve.support.PostgresTestBase;

@ExtendWith(OutputCaptureExtension.class)
class TicketFeedbackCountsIT extends TicketFeedbackDatabaseSupport {
    private static final Instant CUTOFF = Instant.parse("2026-01-01T00:00:00Z");
    private static final String COMMENT = "Private feedback comment for counts";

    @Autowired
    private TicketFeedbackCounts counts;

    @Test
    void countsBothRatingsForThePublicIdStrictlyAfterCutoff_AC_014_3() {
        var ticket = ticket("FEEDBACK-1");
        var other = ticket("FEEDBACK-2");
        rate(ticket, "HELPFUL", CUTOFF.minusSeconds(1));
        rate(ticket, "NOT_HELPFUL", CUTOFF);
        rate(ticket, "HELPFUL", CUTOFF.plusSeconds(1));
        rate(ticket, "NOT_HELPFUL", CUTOFF.plusSeconds(2));
        rate(other, "HELPFUL", CUTOFF.plusSeconds(3));

        assertThat(counts.since(ticket.publicId(), CUTOFF)).isEqualTo(new FeedbackCounts(1, 1));
        assertThat(counts.since(ticket.publicId(), null)).isEqualTo(new FeedbackCounts(2, 2));
    }

    @Test
    void returnsZeroForUnknownTicketOrInternalId_AC_014_4() {
        var ticket = ticket("FEEDBACK-1");
        rate(ticket, "HELPFUL", CUTOFF.plusSeconds(1));

        assertThat(counts.since(UUID.randomUUID(), CUTOFF)).isEqualTo(new FeedbackCounts(0, 0));
        assertThat(counts.since(ticket.internalId(), null)).isEqualTo(new FeedbackCounts(0, 0));
    }

    @Test
    void readsCountsWithoutLoggingTheStoredComment_AC_014_5(CapturedOutput output) {
        var ticket = ticket("FEEDBACK-1");
        rate(ticket, "HELPFUL", CUTOFF.plusSeconds(1));

        assertThat(counts.since(ticket.publicId(), null)).isEqualTo(new FeedbackCounts(1, 0));
        assertThat(output.getAll()).doesNotContain(COMMENT);
    }

    private void rate(TicketIds ticket, String rating, Instant updatedAt) {
        jdbc.update(
                """
                INSERT INTO ticket_feedback (ticket_id, user_id, rating, comment, channel, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'WEB', ?, ?)
                """,
                ticket.internalId(),
                userId(),
                rating,
                COMMENT,
                Timestamp.from(CUTOFF.minusSeconds(60)),
                Timestamp.from(updatedAt));
    }
}

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "TSOLVE_JIRA_APP_ID=test-app",
            "FORGE_JWKS_URI=http://localhost:9999/jwks",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused",
            "OLLAMA_BASE_URL=http://127.0.0.1:11434",
            "OLLAMA_CHAT_MODEL=test",
            "SEARCH_DEV_SCOPE=",
            "SEARCH_EMBED_CATCH_UP_DELAY=1h"
        })
@Import(TicketFeedbackEventIT.FeedbackListener.class)
abstract class TicketFeedbackDatabaseSupport {
    @Autowired
    JdbcTemplate jdbc;

    @MockBean
    private VisibleScope scope;

    private UUID projectId;

    @DynamicPropertySource
    static void feedbackDatabase(DynamicPropertyRegistry properties) {
        String url = PostgresTestBase.emptyDatabase("search_feedback");
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> PostgresTestBase.SUPERUSER);
        properties.add("spring.datasource.password", () -> PostgresTestBase.SUPERUSER_PASSWORD);
    }

    @BeforeEach
    void seedProject() {
        jdbc.execute("TRUNCATE ticket_feedback, ticket, project, department, app_user CASCADE");
        long department = jdbc.queryForObject(
                "INSERT INTO department (name, status) VALUES ('Feedback IT', 'ACTIVE') RETURNING department_id",
                Long.class);
        projectId = jdbc.queryForObject(
                "INSERT INTO project (department_id, jira_project_key) VALUES (?, 'FEEDBACK') RETURNING public_id",
                UUID.class,
                department);
        when(scope.of(any()))
                .thenReturn(new VisibleScope.Scope(Set.of(department), Set.of(), Set.of(), Optional.empty()));
    }

    UUID userId() {
        return jdbc.queryForObject(
                "INSERT INTO app_user (email, status, created_at) VALUES (?, 'ACTIVE', now()) RETURNING id",
                UUID.class,
                UUID.randomUUID() + "@example.test");
    }

    TicketIds ticket(String sourceId) {
        UUID publicId = UUID.randomUUID();
        UUID internalId = jdbc.queryForObject("""
                INSERT INTO ticket (source_ticket_id, public_id, project_id, source, status, title,
                    symptoms, root_cause, resolution_steps, scope)
                VALUES (?, ?, ?, 'CSV', 'PUBLISHED', 'Example', 'Symptoms', 'Cause', 'Steps', 'Scope')
                RETURNING ticket_id
                """, UUID.class, sourceId, publicId, projectId);
        return new TicketIds(internalId, publicId);
    }

    record TicketIds(UUID internalId, UUID publicId) {}
}
