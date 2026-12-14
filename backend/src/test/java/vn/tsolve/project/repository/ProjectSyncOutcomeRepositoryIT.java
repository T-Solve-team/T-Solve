package vn.tsolve.project.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.project.dto.ProjectSyncOutcomes;

/** The stored result of the last Department passes on a Workspace database (AC-015.10). */
class ProjectSyncOutcomeRepositoryIT {
    private static final Instant FIRST = Instant.parse("2026-12-14T01:00:00Z");
    private static final Instant SECOND = Instant.parse("2026-12-14T02:00:00Z");
    private static final Instant THIRD = Instant.parse("2026-12-14T03:00:00Z");

    private final JdbcTemplate tenantA = TwoTenantDatabases.tenantA();
    private final JdbcTemplate tenantB = TwoTenantDatabases.tenantB();
    private final ProjectSyncOutcomeRepository repositoryA =
            new ProjectSyncOutcomeRepository(new NamedParameterJdbcTemplate(tenantA));
    private final ProjectSyncOutcomeRepository repositoryB =
            new ProjectSyncOutcomeRepository(new NamedParameterJdbcTemplate(tenantB));

    @BeforeEach
    @AfterEach
    void cleanUp() {
        tenantA.update("DELETE FROM project_sync_outcome");
        tenantB.update("DELETE FROM project_sync_outcome");
    }

    @Test
    void readsNoTimesBeforeAnyPass_AC_015_10() {
        assertThat(repositoryA.find()).isEqualTo(new ProjectSyncOutcomes(null, null));
    }

    @Test
    void keepsEachResultsLastTimeApart_AC_015_10() {
        repositoryA.recordSuccess(FIRST);
        assertThat(repositoryA.find()).isEqualTo(new ProjectSyncOutcomes(FIRST, null));

        repositoryA.recordFailure(SECOND);
        assertThat(repositoryA.find()).isEqualTo(new ProjectSyncOutcomes(FIRST, SECOND));

        repositoryA.recordSuccess(THIRD);
        assertThat(repositoryA.find()).isEqualTo(new ProjectSyncOutcomes(THIRD, SECOND));
        assertThat(tenantA.queryForObject("SELECT count(*) FROM project_sync_outcome", Long.class))
                .isOne();
    }

    @Test
    void writesOnlyTheBoundWorkspaceDatabase_AC_015_10() {
        repositoryA.recordFailure(FIRST);

        assertThat(repositoryB.find()).isEqualTo(new ProjectSyncOutcomes(null, null));
    }

    @Test
    void refusesASecondRow_AC_015_10() {
        assertThatThrownBy(() -> tenantA.update("INSERT INTO project_sync_outcome (id) VALUES (2)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
