package vn.tsolve.triage.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.triage.entity.SuggestionResultRecord;
import vn.tsolve.triage.repository.SuggestionResultRecordRepository.ProjectKey;

@SpringBootTest(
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
@Import(TwoTenantDatabases.class)
@Transactional
class IssueAssistQueryIT {

    private static final Sort ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("jiraIssueKey"));
    private static final String WAITING = "WAITING_FOR_REPORTER";
    private static final String SIMPLE = "SIMPLE";

    @Autowired
    private SuggestionResultRecordRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID managed;
    private UUID resolverMember;
    private UUID other;

    @BeforeEach
    void seed() {
        Long department = jdbc.queryForObject(
                "INSERT INTO department (name) VALUES ('Issue Assist Query') RETURNING department_id", Long.class);
        managed = project(department, "ASSTM");
        resolverMember = project(department, "ASSTR");
        other = project(department, "ASSTO");
        result(managed, "ASSTM-1", "2026-12-08T17:00:00Z", WAITING, SIMPLE);
        result(managed, "ASSTM-2", "2026-12-09T16:59:59.999Z", WAITING, SIMPLE);
        result(managed, "ASSTM-3", "2026-12-09T16:59:59.999Z", "HANDED_TO_PERSON", SIMPLE);
        result(managed, "ASSTM-4", "2026-12-09T16:59:59.999Z", WAITING, "COMPLEX");
        result(managed, "ASSTM-5", "2026-12-09T17:00:00Z", WAITING, SIMPLE);
        result(managed, "ASSTM-6", "2026-12-09T16:59:59.999Z", null, null);
        result(resolverMember, "ASSTR-1", "2026-12-09T16:59:59.999Z", WAITING, SIMPLE);
        result(other, "ASSTO-1", "2026-12-09T19:00:00Z", WAITING, SIMPLE);
        result(other, "ASSTO-2", "2026-12-09T20:00:00Z", WAITING, SIMPLE);
    }

    @Test
    void pagesTheUnionOfManagedResolverAndReporterVisibilityWithoutDuplicates_AC_009_1() {
        var visible = SuggestionResultRecordRepository.visibleIssues(
                Set.of(managed, resolverMember), Set.of("ASSTR-1", "ASSTO-1"));
        var first = repository.findAll(visible, PageRequest.of(0, 3, ORDER));
        assertThat(first.getTotalElements()).isEqualTo(8);
        assertThat(keys(first)).containsExactly("ASSTO-1", "ASSTM-5", "ASSTM-2");
        assertThat(keys(repository.findAll(visible, PageRequest.of(1, 3, ORDER))))
                .containsExactly("ASSTM-3", "ASSTM-4", "ASSTM-6");
        assertThat(keys(repository.findAll(visible, PageRequest.of(2, 3, ORDER))))
                .containsExactly("ASSTR-1", "ASSTM-1");
    }

    @Test
    void limitsAnEmployeeToTheirReportedIssues_AC_009_1_AC_009_5_E18() {
        var reported = SuggestionResultRecordRepository.visibleIssues(Set.of(), Set.of("ASSTO-1"));
        assertThat(repository.findAll(reported))
                .extracting(SuggestionResultRecord::getJiraIssueKey)
                .containsExactly("ASSTO-1");
        assertThat(repository.findOne(reported.and((root, query, cb) -> cb.equal(root.get("jiraIssueKey"), "ASSTO-2"))))
                .isEmpty();
        assertThat(repository.findAll(SuggestionResultRecordRepository.visibleIssues(Set.of(), Set.of())))
                .isEmpty();
    }

    @Test
    void combinesTheProjectOutcomeClassificationAndVietnamDayBounds_AC_009_3() {
        var filtered = SuggestionResultRecordRepository.visibleIssues(
                        Set.of(managed, resolverMember), Set.of("ASSTO-1"))
                .and(SuggestionResultRecordRepository.issueAssistFilters(
                        managed,
                        IssueOutcome.WAITING_FOR_REPORTER,
                        SIMPLE,
                        Instant.parse("2026-12-08T17:00:00Z"),
                        Instant.parse("2026-12-09T17:00:00Z")));
        assertThat(keys(repository.findAll(filtered, PageRequest.of(0, 20, ORDER))))
                .containsExactly("ASSTM-2", "ASSTM-1");
    }

    @Test
    void legacyRowsKeepNullsUntilAnOutcomeOrClassificationFilterIsApplied_E22() {
        var visible = SuggestionResultRecordRepository.visibleIssues(Set.of(managed), Set.of());
        assertThat(repository.findAll(visible))
                .filteredOn(row -> "ASSTM-6".equals(row.getJiraIssueKey()))
                .singleElement()
                .satisfies(legacy -> {
                    assertThat(legacy.getOutcome()).isNull();
                    assertThat(legacy.getClassification()).isNull();
                    assertThat(legacy.getComplexReason()).isNull();
                    assertThat(legacy.getConfidence()).isNull();
                    assertThat(legacy.getDuplicateIssueKey()).isNull();
                    assertThat(legacy.getResolverId()).isNull();
                });
        assertThat(repository.findAll(visible.and(SuggestionResultRecordRepository.issueAssistFilters(
                        null, IssueOutcome.WAITING_FOR_REPORTER, null, null, null))))
                .extracting(SuggestionResultRecord::getJiraIssueKey)
                .doesNotContain("ASSTM-6");
        assertThat(repository.findAll(visible.and(
                        SuggestionResultRecordRepository.issueAssistFilters(null, null, SIMPLE, null, null))))
                .extracting(SuggestionResultRecord::getJiraIssueKey)
                .doesNotContain("ASSTM-6");
    }

    @Test
    void returnsProjectKeysAndGroupsTicketRowsIntoOneWrongMarkPerResolver_AC_009_2_AC_009_4() {
        UUID account = UUID.randomUUID();
        Instant markedAt = Instant.parse("2026-12-09T12:00:00.123456Z");
        jdbc.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                account,
                "resolver@issue-assist-query.test",
                "Resolver Name");
        for (int i = 0; i < 2; i++) {
            jdbc.update("""
                    INSERT INTO suggestion_wrong_mark (jira_issue_key, ticket_id, marked_by, reason, reason_text, marked_at)
                    VALUES ('ASSTM-1', ?, ?, 'OTHER', 'Already tried.', ?)
                    """, UUID.randomUUID(), account, Timestamp.from(markedAt));
        }
        assertThat(repository.projectKeys(Set.of(managed, other)))
                .extracting(ProjectKey::getKey)
                .containsExactlyInAnyOrder("ASSTM", "ASSTO");
        assertThat(repository.wrongMarks("ASSTM-1")).singleElement().satisfies(mark -> {
            assertThat(mark.getAccountId()).isEqualTo(account);
            assertThat(mark.getResolverName()).isEqualTo("Resolver Name");
            assertThat(mark.getReason()).isEqualTo("OTHER");
            assertThat(mark.getText()).isEqualTo("Already tried.");
            assertThat(mark.getMarkedAt()).isEqualTo(markedAt);
        });
    }

    @Test
    void findsARestrictedTicketAmongTheSources_AC_009_12() {
        UUID department = ticket("ASSTM-91", "DEPARTMENT");
        UUID company = ticket("ASSTM-92", "COMPANY");
        UUID restricted = ticket("ASSTM-93", "PROJECT");

        assertThat(repository.hasProjectScopeTicket(Set.of(department, company)))
                .isFalse();
        assertThat(repository.hasProjectScopeTicket(Set.of(department, restricted)))
                .isTrue();
    }

    private UUID ticket(String key, String solutionScope) {
        return jdbc.queryForObject("""
                INSERT INTO ticket (source_ticket_id, project_id, source, status, title, symptoms, root_cause,
                    resolution_steps, scope, solution_scope)
                VALUES (?, ?, 'CSV', 'PUBLISHED', 'VPN issue', 'Symptoms', 'Cause', 'Steps', 'Scope', ?)
                RETURNING public_id
                """, UUID.class, key, managed, solutionScope);
    }

    private UUID project(long department, String key) {
        return jdbc.queryForObject(
                "INSERT INTO project (department_id, jira_project_key) VALUES (?, ?) RETURNING public_id",
                UUID.class,
                department,
                key);
    }

    private void result(UUID project, String key, String at, String outcome, String classification) {
        jdbc.update("""
                INSERT INTO suggestion_result (project_id, jira_issue_key, created_at, outcome, classification)
                VALUES (?, ?, ?, ?, ?)
                """, project, key, Timestamp.from(Instant.parse(at)), outcome, classification);
    }

    private static List<String> keys(Page<SuggestionResultRecord> page) {
        return page.map(SuggestionResultRecord::getJiraIssueKey).getContent();
    }
}
