package vn.tsolve.review.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vn.tsolve.review.dto.DeadlineNearTicket;

@Repository
public class ReviewExpiryRepository {
    private final JdbcClient jdbc;

    public ReviewExpiryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Pending review tickets due after {@code after} and up to {@code through} (AC-020.4); same Departments as expiry. */
    public List<DeadlineNearTicket> deadlineNear(LocalDate after, LocalDate through) {
        return jdbc.sql("""
                        SELECT t.ticket_id, t.source_ticket_id, t.title, t.project_id, p.jira_project_key, t.review_due_date
                        FROM ticket t
                        JOIN project p ON p.public_id = t.project_id
                        JOIN department d ON d.department_id = p.department_id
                        WHERE d.status = 'ACTIVE'
                          AND t.status = 'PENDING_REVIEW'
                          AND t.review_due_date > :after
                          AND t.review_due_date <= :through
                        ORDER BY t.review_due_date, t.ticket_id
                        """)
                .param("after", after)
                .param("through", through)
                .query((rs, row) -> new DeadlineNearTicket(
                        rs.getObject("ticket_id", UUID.class),
                        rs.getString("source_ticket_id"),
                        rs.getString("title"),
                        rs.getObject("project_id", UUID.class),
                        rs.getString("jira_project_key"),
                        rs.getObject("review_due_date", LocalDate.class)))
                .list();
    }

    public List<UUID> expireOverdue(LocalDate today) {
        // Department readers currently recognize only ACTIVE; the schema has no deleted-state enum.
        // trg_ticket_updated_at maintains updated_at, as it does for review decisions.
        return jdbc.sql("""
                        UPDATE ticket t
                        SET status_before_expiry = t.status, status = 'EXPIRED', expired_at = statement_timestamp()
                        FROM project p JOIN department d ON d.department_id = p.department_id
                        WHERE t.project_id = p.public_id
                          AND d.status = 'ACTIVE'
                          AND t.status IN ('PENDING_REVIEW', 'CHANGES_REQUESTED')
                          AND t.review_due_date < :today
                        RETURNING t.project_id
                        """).param("today", today).query(UUID.class).list();
    }
}
