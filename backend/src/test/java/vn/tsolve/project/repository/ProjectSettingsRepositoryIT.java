package vn.tsolve.project.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.analytics.service.port.AssistSettingsHistory.ThresholdChange;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;

class ProjectSettingsRepositoryIT {
    private static final UUID DEPARTMENT = new UUID(542, 1);
    private static final UUID SECOND_DEPARTMENT = new UUID(542, 2);
    private static final UUID INACTIVE_DEPARTMENT = new UUID(542, 3);
    private static final UUID EXISTING_PROJECT = new UUID(542, 10);
    private static final UUID NULL_DEPT_PROJECT = new UUID(542, 11);
    private static final UUID RESOLVER = new UUID(542, 20);

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final NamedParameterJdbcTemplate namedJdbc = new NamedParameterJdbcTemplate(db);
    private final ProjectSettingsRepository settingsRepository = new ProjectSettingsRepository(namedJdbc);
    private final ProjectLinkRepository linkRepository = new ProjectLinkRepository(namedJdbc, new ObjectMapper());
    private final ProjectMemberRepository memberRepository = new ProjectMemberRepository(namedJdbc);

    @BeforeEach
    void seed() {
        cleanUp();
        db.update(
                "INSERT INTO department(public_id, name, status) VALUES (?, 'PST Operations', 'ACTIVE'),"
                        + " (?, 'PST Support', 'ACTIVE'), (?, 'PST Retired', 'INACTIVE')",
                DEPARTMENT,
                SECOND_DEPARTMENT,
                INACTIVE_DEPARTMENT);
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at)"
                        + " VALUES (?, ?, 'PST Resolver', 'ACTIVE', now())",
                RESOLVER,
                "resolver@pst-fixture.test");
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, status)"
                        + " SELECT ?, department_id, 'PSTDEF', 'ACTIVE' FROM department WHERE public_id = ?",
                EXISTING_PROJECT,
                DEPARTMENT);
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM project_membership WHERE project_id IN"
                + " (SELECT public_id FROM project WHERE jira_project_key LIKE 'PST%')");
        db.update("DELETE FROM project WHERE jira_project_key LIKE 'PST%'");
        db.update("DELETE FROM app_user WHERE email LIKE '%@pst-fixture.test'");
        db.update(
                "DELETE FROM department WHERE public_id IN (?, ?, ?)",
                DEPARTMENT,
                SECOND_DEPARTMENT,
                INACTIVE_DEPARTMENT);
    }

    @Test
    void readsDefaultsForExistingProjectRow_AC_018_1_AC_019_1_AC_021_1() {
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .contains(new ProjectSettingsRow(
                        EXISTING_PROJECT,
                        ProjectStatus.ACTIVE,
                        DEPARTMENT,
                        true,
                        null,
                        false,
                        8,
                        16,
                        null,
                        null,
                        null,
                        null,
                        null));
        assertThat(settingsRepository.findByProjectId(UUID.randomUUID())).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("invalidSettings")
    void refusesOutOfRangeSettingValuesWithCheckConstraints_AC_018_3_AC_019_2_AC_021_2(InvalidCase invalid) {
        assertThatThrownBy(() -> settingsRepository.updateSettings(
                        EXISTING_PROJECT,
                        true,
                        invalid.confidenceThreshold(),
                        false,
                        invalid.reminderHours(),
                        invalid.closeHours(),
                        null,
                        invalid.helpfulRate(),
                        invalid.minRatings(),
                        invalid.wrongMarks(),
                        invalid.wrongDays()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(invalid.constraint());
    }

    @Test
    void roundTripsEverySettingsField_AC_018_2_AC_019_1_AC_021_1() {
        int updated = settingsRepository.updateSettings(
                EXISTING_PROJECT,
                false,
                new BigDecimal("0.75"),
                true,
                12,
                28,
                RESOLVER,
                new BigDecimal("0.60"),
                5,
                3,
                30);

        assertThat(updated).isEqualTo(1);
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .contains(new ProjectSettingsRow(
                        EXISTING_PROJECT,
                        ProjectStatus.ACTIVE,
                        DEPARTMENT,
                        false,
                        new BigDecimal("0.75"),
                        true,
                        12,
                        28,
                        RESOLVER,
                        new BigDecimal("0.60"),
                        5,
                        3,
                        30));

        int cleared = settingsRepository.updateSettings(
                EXISTING_PROJECT, true, null, false, 2, 1, null, null, null, null, null);
        assertThat(cleared).isEqualTo(1);
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .contains(new ProjectSettingsRow(
                        EXISTING_PROJECT,
                        ProjectStatus.ACTIVE,
                        DEPARTMENT,
                        true,
                        null,
                        false,
                        2,
                        1,
                        null,
                        null,
                        null,
                        null,
                        null));
        assertThat(settingsRepository.updateSettings(
                        UUID.randomUUID(), true, null, false, 8, 16, null, null, null, null, null))
                .isZero();
    }

    @Test
    void readsNullDepartmentProjectInSettingsAndProjectReaders_AC_014_1_AC_015_2_AC_001_1() {
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, review_range, status)"
                        + " VALUES (?, NULL, 'PSTNUL', 3, 'ACTIVE')",
                NULL_DEPT_PROJECT);

        assertThat(settingsRepository.findByProjectId(NULL_DEPT_PROJECT)).hasValueSatisfying(row -> {
            assertThat(row.projectId()).isEqualTo(NULL_DEPT_PROJECT);
            assertThat(row.status()).isEqualTo(ProjectStatus.ACTIVE);
            assertThat(row.departmentId()).isNull();
            assertThat(row.assistEnabled()).isTrue();
            assertThat(row.autoCloseEnabled()).isFalse();
            assertThat(row.autoCloseReminderHours()).isEqualTo(8);
            assertThat(row.autoCloseCloseHours()).isEqualTo(16);
        });

        assertThat(memberRepository.findProject(NULL_DEPT_PROJECT)).hasValueSatisfying(summary -> {
            assertThat(summary.id()).isEqualTo(NULL_DEPT_PROJECT);
            assertThat(summary.jiraProjectKey()).isEqualTo("PSTNUL");
            assertThat(summary.status()).isEqualTo(ProjectStatus.ACTIVE);
        });

        assertThat(settingsRepository.findDetailByProjectId(NULL_DEPT_PROJECT)).hasValueSatisfying(detail -> {
            assertThat(detail.jiraProjectKey()).isEqualTo("PSTNUL");
            assertThat(detail.departmentName()).isNull();
            assertThat(detail.settings().departmentId()).isNull();
        });

        assertThat(linkRepository.readProject(NULL_DEPT_PROJECT)).hasValueSatisfying(project -> {
            assertThat(project.projectId()).isEqualTo(NULL_DEPT_PROJECT);
            assertThat(project.departmentId()).isNull();
            assertThat(project.jiraProjectKey()).isEqualTo("PSTNUL");
        });
    }

    @Test
    void returnsNullDepartmentFieldsFromMemberAndLinkReaders_AC_015_2() {
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, review_range, status)"
                        + " VALUES (?, NULL, 'PSTNL2', 5, 'ACTIVE')",
                NULL_DEPT_PROJECT);

        assertThat(memberRepository.findProject(NULL_DEPT_PROJECT)).hasValueSatisfying(summary -> {
            assertThat(summary.id()).isEqualTo(NULL_DEPT_PROJECT);
            assertThat(summary.jiraProjectKey()).isEqualTo("PSTNL2");
            assertThat(summary.status()).isEqualTo(ProjectStatus.ACTIVE);
        });

        assertThat(settingsRepository.findDetailByProjectId(NULL_DEPT_PROJECT)).hasValueSatisfying(detail -> {
            assertThat(detail.departmentName()).isNull();
            assertThat(detail.reviewRange()).isEqualTo(5);
        });

        assertThat(linkRepository.readProject(NULL_DEPT_PROJECT)).hasValueSatisfying(project -> {
            assertThat(project.projectId()).isEqualTo(NULL_DEPT_PROJECT);
            assertThat(project.departmentId()).isNull();
            assertThat(project.jiraProjectKey()).isEqualTo("PSTNL2");
            assertThat(project.reviewRange()).isEqualTo(5);
            assertThat(project.status()).isEqualTo("ACTIVE");
        });
    }

    @Test
    void updatesDepartmentOnlyWhenExpectedBeforeMatchesAndTargetIsActive_AC_015_3() {
        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, null, SECOND_DEPARTMENT))
                .isZero();
        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, SECOND_DEPARTMENT, SECOND_DEPARTMENT))
                .isZero();
        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, DEPARTMENT, INACTIVE_DEPARTMENT))
                .isZero();
        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, DEPARTMENT, UUID.randomUUID()))
                .isZero();
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .map(ProjectSettingsRow::departmentId)
                .contains(DEPARTMENT);

        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, DEPARTMENT, SECOND_DEPARTMENT))
                .isEqualTo(1);
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .map(ProjectSettingsRow::departmentId)
                .contains(SECOND_DEPARTMENT);

        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, DEPARTMENT, null))
                .isZero();
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .map(ProjectSettingsRow::departmentId)
                .contains(SECOND_DEPARTMENT);

        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, SECOND_DEPARTMENT, null))
                .isEqualTo(1);
        assertThat(settingsRepository
                        .findByProjectId(EXISTING_PROJECT)
                        .orElseThrow()
                        .departmentId())
                .isNull();

        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, SECOND_DEPARTMENT, DEPARTMENT))
                .isZero();
        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, null, INACTIVE_DEPARTMENT))
                .isZero();
        assertThat(settingsRepository.updateDepartment(EXISTING_PROJECT, null, DEPARTMENT))
                .isEqualTo(1);
        assertThat(settingsRepository.findByProjectId(EXISTING_PROJECT))
                .map(ProjectSettingsRow::departmentId)
                .contains(DEPARTMENT);
    }

    @Test
    void recordsWhenAssistIsFirstOnAndKeepsIt_AC_022_8_AC_022_9() {
        var history = new ProjectAssistHistoryRepository(namedJdbc);
        saveAssist(false);
        assertThat(history.findFirstEnabledAt(EXISTING_PROJECT)).isEmpty();

        saveAssist(true);
        var first = history.findFirstEnabledAt(EXISTING_PROJECT);
        assertThat(first).isPresent();

        saveAssist(false);
        saveAssist(true);
        assertThat(history.findFirstEnabledAt(EXISTING_PROJECT)).isEqualTo(first);
        assertThat(history.findFirstEnabledAt(UUID.randomUUID())).isEmpty();

        assertThat(settingsRepository.insertActivatedProject("PSTNEW"))
                .hasValueSatisfying(created ->
                        assertThat(history.findFirstEnabledAt(created)).isPresent());
    }

    @Test
    void answersThresholdChangesOfThePeriodOldestFirst_AC_022_8_AC_022_9() {
        var history = new ProjectAssistHistoryRepository(namedJdbc);
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-10T00:00:00Z");
        change(to, "0.90", "0.95");
        change(from.plusSeconds(60), "0.80", null);
        change(from, null, "0.80");
        change(from.minusSeconds(1), null, "0.50");

        assertThat(history.findThresholdChanges(EXISTING_PROJECT, from, to))
                .containsExactly(
                        new ThresholdChange(from, null, new BigDecimal("0.80")),
                        new ThresholdChange(from.plusSeconds(60), new BigDecimal("0.80"), null));

        history.recordThresholdChange(EXISTING_PROJECT, null, new BigDecimal("0.85"));
        Instant now = Instant.now();
        assertThat(history.findThresholdChanges(EXISTING_PROJECT, now.minusSeconds(300), now.plusSeconds(300)))
                .singleElement()
                .satisfies(stored -> assertThat(stored.newValue()).isEqualByComparingTo("0.85"));
    }

    private void saveAssist(boolean on) {
        settingsRepository.updateSettings(EXISTING_PROJECT, on, null, false, 8, 16, null, null, null, null, null, 3);
    }

    private void change(Instant at, String oldValue, String newValue) {
        db.update(
                "INSERT INTO project_threshold_change (project_id, changed_at, old_value, new_value)"
                        + " VALUES (?, ?, CAST(? AS numeric), CAST(? AS numeric))",
                EXISTING_PROJECT,
                java.sql.Timestamp.from(at),
                oldValue,
                newValue);
    }

    private static Stream<InvalidCase> invalidSettings() {
        return Stream.of(
                invalidThreshold("0.52"),
                invalidThreshold("0.45"),
                invalidThreshold("1.00"),
                invalidAutoClose(1, 16),
                invalidAutoClose(8, 0),
                invalidAutoClose(30, 20),
                invalidHelpfulRate("1.50"),
                invalidHelpfulRate("-0.01"),
                invalidMinRatings(0),
                invalidMinRatings(101),
                invalidWrongMarks(0),
                invalidWrongMarks(101),
                invalidWrongDays(0),
                invalidWrongDays(366));
    }

    private static InvalidCase invalidThreshold(String value) {
        return new InvalidCase(
                "threshold=" + value,
                new BigDecimal(value),
                8,
                16,
                null,
                null,
                null,
                null,
                "ck_project_confidence_threshold");
    }

    private static InvalidCase invalidAutoClose(int reminder, int close) {
        return new InvalidCase(
                "autoClose=" + reminder + "+" + close,
                null,
                reminder,
                close,
                null,
                null,
                null,
                null,
                "ck_project_auto_close_hours");
    }

    private static InvalidCase invalidHelpfulRate(String value) {
        return new InvalidCase(
                "helpfulRate=" + value,
                null,
                8,
                16,
                new BigDecimal(value),
                null,
                null,
                null,
                "ck_project_needs_update_helpful_rate");
    }

    private static InvalidCase invalidMinRatings(int value) {
        return new InvalidCase(
                "minRatings=" + value, null, 8, 16, null, value, null, null, "ck_project_needs_update_min_ratings");
    }

    private static InvalidCase invalidWrongMarks(int value) {
        return new InvalidCase(
                "wrongMarks=" + value, null, 8, 16, null, null, value, null, "ck_project_needs_update_wrong_marks");
    }

    private static InvalidCase invalidWrongDays(int value) {
        return new InvalidCase(
                "wrongDays=" + value, null, 8, 16, null, null, null, value, "ck_project_needs_update_wrong_days");
    }

    private record InvalidCase(
            String label,
            BigDecimal confidenceThreshold,
            int reminderHours,
            int closeHours,
            BigDecimal helpfulRate,
            Integer minRatings,
            Integer wrongMarks,
            Integer wrongDays,
            String constraint) {
        @Override
        public String toString() {
            return label;
        }
    }
}
