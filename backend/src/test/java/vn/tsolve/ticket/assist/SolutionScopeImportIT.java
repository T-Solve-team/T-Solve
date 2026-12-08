package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.dto.FillSolutionRequest;
import vn.tsolve.ticket.dto.ImportPreviewResponse;
import vn.tsolve.ticket.dto.ManualTicketRequest;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.service.CsvImportService;
import vn.tsolve.ticket.service.ImportConfirmService;
import vn.tsolve.ticket.service.ImportPreviewService;
import vn.tsolve.ticket.service.JiraImportService;
import vn.tsolve.ticket.service.JiraIssue;
import vn.tsolve.ticket.service.JiraIssuePage;
import vn.tsolve.ticket.service.JiraIssueSource;
import vn.tsolve.ticket.service.ManualTicketService;
import vn.tsolve.ticket.service.ProjectAccess;

/** AC-011.2 and AC-011.3: security level on Jira pull rows and resulting Solution scope on Finish, CSV and manual. */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0"
        })
@Import(TwoTenantDatabases.class)
class SolutionScopeImportIT {

    private static final UUID PM_ID = UUID.fromString("00000000-0514-4000-8000-000000000101");
    private static final String PM = PM_ID.toString();
    private static final UUID PROJECT_ID = UUID.fromString("00000000-0514-4000-8000-000000000201");
    private static final String JIRA_KEY = "SCP";

    @MockBean
    private AuditService audit;

    @MockBean
    private ProjectAccess projects;

    @MockBean
    private JiraIssueSource jira;

    @Autowired
    private JiraImportService jiraImports;

    @Autowired
    private ImportPreviewService previews;

    @Autowired
    private ImportConfirmService confirms;

    @Autowired
    private CsvImportService csvImports;

    @Autowired
    private ManualTicketService manuals;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @BeforeEach
    void setUp() {
        clean();
        db.update("""
                insert into app_user(id, email, full_name, status, created_at)
                values (?, 'scope-pm@example.test', 'Scope PM', 'ACTIVE', now())
                on conflict (id) do nothing
                """, PM_ID);
        when(projects.isActive(PROJECT_ID)).thenReturn(true);
        when(projects.managesActive(PM, PROJECT_ID)).thenReturn(true);
        when(projects.jiraProjectKey(PROJECT_ID)).thenReturn(Optional.of(JIRA_KEY));
    }

    @AfterEach
    void clean() {
        db.update("""
                delete from ticket_decision
                where ticket_id in (select ticket_id from ticket where source_ticket_id like 'SCP-%')
                """);
        db.update("delete from ticket where source_ticket_id like 'SCP-%'");
        db.update("delete from import_batch where performed_by = ?", PM);
        db.update("delete from import_preview where owner = ?", PM);
    }

    @Test
    void storesSecurityLevelOnJiraPreviewRowsAndSavesProjectOrDepartmentOnFinish_AC_011_2_AC_011_3() {
        LocalDate from = LocalDate.of(2026, 10, 1);
        LocalDate to = LocalDate.of(2026, 10, 31);
        JiraIssue restricted = new JiraIssue(
                "SCP-1",
                "Restricted issue",
                "Sensitive details",
                "Lan",
                Instant.parse("2026-10-05T03:00:00Z"),
                "https://acme.atlassian.net/browse/SCP-1",
                List.of(),
                true);
        JiraIssue normal = new JiraIssue(
                "SCP-2",
                "Normal issue",
                "Standard details",
                "Minh",
                Instant.parse("2026-10-06T03:00:00Z"),
                "https://acme.atlassian.net/browse/SCP-2",
                List.of(),
                false);
        when(jira.pull(eq(JIRA_KEY), eq(from), eq(to), any()))
                .thenReturn(token -> new JiraIssuePage(List.of(restricted, normal), null));

        ImportPreviewResponse preview =
                scope.runIn(TwoTenantDatabases.ACME, () -> jiraImports.pull(PM, PROJECT_ID, from, to));

        assertThat(db.queryForObject(
                        "select has_security_level from import_preview_row where preview_id = ? and row_no = 1",
                        Boolean.class,
                        preview.previewId()))
                .isTrue();
        assertThat(db.queryForObject(
                        "select has_security_level from import_preview_row where preview_id = ? and row_no = 2",
                        Boolean.class,
                        preview.previewId()))
                .isFalse();

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            previews.fillSolution(
                    PM,
                    preview.previewId(),
                    new FillSolutionRequest(List.of(1, 2), "Symptoms", "Root cause", "Steps", null, "All"));
            confirms.confirm(PM, preview.previewId());
            return null;
        });

        assertThat(db.queryForObject(
                        "select solution_scope from ticket where source_ticket_id = 'SCP-1'", String.class))
                .isEqualTo("PROJECT");
        assertThat(db.queryForObject(
                        "select solution_scope from ticket where source_ticket_id = 'SCP-2'", String.class))
                .isEqualTo("DEPARTMENT");
    }

    @Test
    void savesDepartmentScopeForCsvAndManualImports_AC_011_3() {
        String csv = csvImports.template(ImportType.WITH_SOLUTION)
                + "SCP-CSV-1,CSV title,CSV description,Lan,2026-10-10,Symptoms,Root cause,Steps,,All\n";
        MockMultipartFile file =
                new MockMultipartFile("file", "scope.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        TSolveUser pmUser = new TSolveUser(PM_ID, "scope-pm@example.test", "Scope PM", Set.of(Role.PROJECT_MANAGER));

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            ImportPreviewResponse csvPreview = csvImports.upload(PM, PROJECT_ID, ImportType.WITH_SOLUTION, file);
            confirms.confirm(PM, csvPreview.previewId());
            manuals.create(
                    pmUser,
                    new ManualTicketRequest(
                            PROJECT_ID,
                            "SCP-MAN-1",
                            "Manual title",
                            "Manual description",
                            "2026-10-10",
                            "Symptoms",
                            "Root cause",
                            "Steps",
                            null,
                            "All",
                            null,
                            null));
            return null;
        });

        assertThat(db.queryForObject(
                        "select solution_scope from ticket where source_ticket_id = 'SCP-CSV-1'", String.class))
                .isEqualTo("DEPARTMENT");
        assertThat(db.queryForObject(
                        "select solution_scope from ticket where source_ticket_id = 'SCP-MAN-1'", String.class))
                .isEqualTo("DEPARTMENT");
    }
}
