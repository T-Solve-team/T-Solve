package vn.tsolve.workspace.repository;

import static org.assertj.core.api.Assertions.assertThat;

import liquibase.change.core.RawSQLChange;
import liquibase.changelog.ChangeLogParameters;
import liquibase.database.core.PostgresDatabase;
import liquibase.parser.core.xml.XMLChangeLogSAXParser;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WorkspaceChangelogTest {

    @Test
    @DisplayName("AC-005.1 appends the Workspace changeset with explicit rollback to the master changelog")
    void appendsWorkspaceMigrationWithRollback() throws Exception {
        try (ClassLoaderResourceAccessor resources = new ClassLoaderResourceAccessor()) {
            var changelog = new XMLChangeLogSAXParser()
                    .parse("db/changelog/db.changelog-master.xml", new ChangeLogParameters(), resources);
            var workspaceChangeSet = changelog.getChangeSets().stream()
                    .filter(changeSet -> changeSet.getId().equals("035-workspace-info"))
                    .findFirst()
                    .orElseThrow();

            assertThat(workspaceChangeSet.getAuthor()).isEqualTo("workspace");
            assertThat(workspaceChangeSet.supportsRollback(new PostgresDatabase()))
                    .isTrue();
            assertThat(workspaceChangeSet.getRollback().getChanges()).isNotEmpty();
        }
    }

    @Test
    @DisplayName(
            "AC-016.11 changeset 081 adds the four not-null columns with the default for every row, and rolls back")
    void addsWorkingHoursWithDefault_AC_016_11() throws Exception {
        try (ClassLoaderResourceAccessor resources = new ClassLoaderResourceAccessor()) {
            var changeSet = new XMLChangeLogSAXParser()
                            .parse("db/changelog/db.changelog-master.xml", new ChangeLogParameters(), resources)
                            .getChangeSets()
                            .stream()
                            .filter(candidate -> candidate.getId().equals("081-workspace-working-hours"))
                            .findFirst()
                            .orElseThrow();
            String sql = ((RawSQLChange) changeSet.getChanges().getFirst()).getSql();

            assertThat(changeSet.getAuthor()).isEqualTo("workspace");
            assertThat(sql)
                    .contains(
                            "work_start TIME NOT NULL DEFAULT '08:00'",
                            "work_end TIME NOT NULL DEFAULT '17:00'",
                            "work_weekdays VARCHAR(62) NOT NULL DEFAULT 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY'",
                            "work_time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh'",
                            "CHECK (work_start < work_end)");
            assertThat(changeSet.getRollback().getChanges()).isNotEmpty();
        }
    }
}
