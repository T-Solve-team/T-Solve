package vn.tsolve.project.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.project.dto.ProjectSyncOutcomes;

/** The end times of the last Department passes of the bound Workspace, one row at most (AC-015.10). */
@Repository
public class ProjectSyncOutcomeRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ProjectSyncOutcomeRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Stores the end time of a pass that decided every Department; the failure time is kept. */
    public void recordSuccess(Instant endedAt) {
        jdbc.update("""
                INSERT INTO project_sync_outcome (id, last_success_at) VALUES (1, :at)
                ON CONFLICT (id) DO UPDATE SET last_success_at = EXCLUDED.last_success_at
                """, Map.of("at", Timestamp.from(endedAt)));
    }

    /** Stores the end time of a pass that ended as AC-015.4; the success time is kept. */
    public void recordFailure(Instant endedAt) {
        jdbc.update("""
                INSERT INTO project_sync_outcome (id, last_failure_at) VALUES (1, :at)
                ON CONFLICT (id) DO UPDATE SET last_failure_at = EXCLUDED.last_failure_at
                """, Map.of("at", Timestamp.from(endedAt)));
    }

    /** Both times, each null until a pass of that result has ended. */
    public ProjectSyncOutcomes find() {
        return jdbc
                .query(
                        "SELECT last_success_at, last_failure_at FROM project_sync_outcome WHERE id = 1",
                        Map.of(),
                        (rs, rowNum) -> new ProjectSyncOutcomes(
                                instant(rs.getTimestamp("last_success_at")),
                                instant(rs.getTimestamp("last_failure_at"))))
                .stream()
                .findFirst()
                .orElse(new ProjectSyncOutcomes(null, null));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
