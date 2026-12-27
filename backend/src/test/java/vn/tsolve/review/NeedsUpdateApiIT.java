package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.UserDepartmentFixtures;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;
import vn.tsolve.ticket.event.TicketsPublishedEvent;

/** Production Needs update list, assignee picker, assignment and Still right API (STORY-018). */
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
@AutoConfigureMockMvc
@Import({TwoTenantDatabases.class, NeedsUpdateApiIT.TestConfig.class})
@WithTSolveUser(id = NeedsUpdateApiIT.MANAGER_ID, roles = Role.PROJECT_MANAGER)
class NeedsUpdateApiIT {

    static final String MANAGER_ID = "d39f9a2d-52d7-4f88-a5a6-184a54f1c201";
    private static final UUID MANAGER = UUID.fromString(MANAGER_ID);
    private static final UUID RESOLVER_OPS = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c202");
    private static final UUID NAMELESS_RESOLVER = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c203");
    private static final UUID OTHER_DEPT_RESOLVER = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c204");
    private static final UUID INACTIVE_RESOLVER = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c205");
    private static final UUID EMPLOYEE_ONLY = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c206");
    private static final UUID FOREIGN_RESOLVER = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c207");
    // BUG-436: a Project Manager of the Operations Department who is in no Project — Department access, no Project.
    private static final UUID DEPT_MANAGER = UUID.fromString("d39f9a2d-52d7-4f88-a5a6-184a54f1c208");

    private static final UUID OPS = new UUID(0, 1110);
    private static final UUID SUPPORT = new UUID(0, 1111);
    private static final UUID UNMANAGED = new UUID(0, 1112);
    private static final UUID OPS_DEPARTMENT = new UUID(0, 1210);
    private static final UUID SUPPORT_DEPARTMENT = new UUID(0, 1211);
    private static final UUID OTHER_DEPARTMENT = new UUID(0, 1212);

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    @MockBean
    private AuditService audit;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope workspace;

    @Autowired
    private TestPorts ports;

    @Autowired
    private PublishedProbe published;

    private final List<UUID> acmeTickets = new ArrayList<>();
    private final List<UUID> betaTickets = new ArrayList<>();

    @TestConfiguration(proxyBeanMethods = false)
    static class TestConfig {

        @Bean
        @Primary
        Clock needsUpdateClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        TestPorts testPorts() {
            return new TestPorts();
        }

        @Bean
        @Primary
        NeedsUpdateThresholds needsUpdateThresholds(TestPorts ports) {
            return projectId -> ports.thresholdsHandler.apply(projectId);
        }

        @Bean
        @Primary
        SuggestionWrongMarks suggestionWrongMarks(TestPorts ports) {
            return (ticketId, since) -> ports.wrongMarksHandler.apply(ticketId, since);
        }

        @Bean
        PublishedProbe publishedProbe() {
            return new PublishedProbe();
        }

        @Bean
        @Primary
        ReviewWorkspaceAccess reviewWorkspaceAccess(TwoTenantDatabases.RoutingTenantScope scope) {
            return new ReviewWorkspaceAccess() {
                @Override
                public Optional<Set<UUID>> managedProjectIds(UUID accountId) {
                    return readableProjects(accountId).map(projects -> Set.of(OPS, SUPPORT));
                }

                @Override
                public Optional<Map<UUID, ProjectAccess>> readableProjects(UUID accountId) {
                    try {
                        if (!scope.currentWorkspaceId().equals(TwoTenantDatabases.ACME) || !accountId.equals(MANAGER)) {
                            return Optional.empty();
                        }
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                    return Optional.of(Map.of(
                            OPS, new ProjectAccess(new Project(OPS, "Operations"), OPS_DEPARTMENT, true),
                            SUPPORT, new ProjectAccess(new Project(SUPPORT, "Support"), SUPPORT_DEPARTMENT, true),
                            UNMANAGED, new ProjectAccess(new Project(UNMANAGED, "Finance"), OTHER_DEPARTMENT, false)));
                }
            };
        }
    }

    static class TestPorts {
        volatile Function<UUID, ProjectThresholds> thresholdsHandler = projectId -> ProjectThresholds.EMPTY;
        volatile BiFunction<UUID, Instant, Set<UUID>> wrongMarksHandler = (ticketId, since) -> Set.of();

        void reset() {
            thresholdsHandler = projectId -> ProjectThresholds.EMPTY;
            wrongMarksHandler = (ticketId, since) -> Set.of();
        }
    }

    static class PublishedProbe {
        final List<List<UUID>> publishedIds = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void on(TicketsPublishedEvent event) {
            publishedIds.add(List.copyOf(event.ticketIds()));
        }
    }

    @BeforeAll
    static void seedWorkspace() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Long opsDeptId = acme.queryForObject(
                "insert into department (name, public_id) values ('NU Operations', ?) returning department_id",
                Long.class,
                OPS_DEPARTMENT);
        Long supportDeptId = acme.queryForObject(
                "insert into department (name, public_id) values ('NU Support', ?) returning department_id",
                Long.class,
                SUPPORT_DEPARTMENT);
        Long otherDeptId = acme.queryForObject(
                "insert into department (name, public_id) values ('NU Finance', ?) returning department_id",
                Long.class,
                OTHER_DEPARTMENT);

        acme.update(
                "insert into project (public_id, department_id, jira_project_key) values (?, ?, 'NU-OPS')",
                OPS,
                opsDeptId);
        acme.update(
                "insert into project (public_id, department_id, jira_project_key) values (?, ?, 'NU-SUP')",
                SUPPORT,
                supportDeptId);
        acme.update(
                "insert into project (public_id, department_id, jira_project_key) values (?, ?, 'NU-FIN')",
                UNMANAGED,
                otherDeptId);

        insertUser(acme, MANAGER, "nu-manager@example.test", "Lan Manager", "ACTIVE", opsDeptId);
        insertRole(acme, MANAGER, "PROJECT_MANAGER");
        insertMembership(acme, MANAGER, OPS, "PROJECT_MANAGER");
        insertMembership(acme, MANAGER, SUPPORT, "PROJECT_MANAGER");

        insertUser(acme, RESOLVER_OPS, "nu-resolver@example.test", "An Resolver", "ACTIVE", opsDeptId);
        insertRole(acme, RESOLVER_OPS, "TICKET_RESOLVER");
        insertMembership(acme, RESOLVER_OPS, OPS, "MEMBER");

        insertUser(acme, NAMELESS_RESOLVER, "nameless-nu@example.test", null, "ACTIVE", opsDeptId);
        insertRole(acme, NAMELESS_RESOLVER, "TICKET_RESOLVER");
        insertMembership(acme, NAMELESS_RESOLVER, OPS, "MEMBER");

        insertUser(acme, OTHER_DEPT_RESOLVER, "nu-other@example.test", "Other Dept", "ACTIVE", otherDeptId);
        insertRole(acme, OTHER_DEPT_RESOLVER, "TICKET_RESOLVER");
        insertMembership(acme, OTHER_DEPT_RESOLVER, UNMANAGED, "MEMBER");

        insertUser(acme, INACTIVE_RESOLVER, "nu-inactive@example.test", "Inactive User", "DEACTIVATED", opsDeptId);
        insertRole(acme, INACTIVE_RESOLVER, "TICKET_RESOLVER");
        insertMembership(acme, INACTIVE_RESOLVER, OPS, "MEMBER");

        insertUser(acme, EMPLOYEE_ONLY, "nu-employee@example.test", "Employee Only", "ACTIVE", opsDeptId);

        insertUser(acme, DEPT_MANAGER, "nu-dept-manager@example.test", "Bao Department Manager", "ACTIVE", opsDeptId);
        insertRole(acme, DEPT_MANAGER, "PROJECT_MANAGER");

        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        Long betaDeptId = beta.queryForObject(
                "insert into department (name, public_id) values ('Beta Ops', ?) returning department_id",
                Long.class,
                OPS_DEPARTMENT);
        beta.update(
                "insert into project (public_id, department_id, jira_project_key) values (?, ?, 'NU-OPS')",
                OPS,
                betaDeptId);
        insertUser(beta, FOREIGN_RESOLVER, "beta-resolver@example.test", "Beta Resolver", "ACTIVE", betaDeptId);
        insertRole(beta, FOREIGN_RESOLVER, "TICKET_RESOLVER");
        insertMembership(beta, FOREIGN_RESOLVER, OPS, "MEMBER");
    }

    /** Tenant A is shared by the ITs of one CI part: retire the active accounts so later classes do not count them. */
    @AfterAll
    static void retireAccounts() {
        TwoTenantDatabases.tenantA()
                .update(
                        "update app_user set status = 'DEACTIVATED' where id in (?, ?, ?, ?, ?)",
                        MANAGER,
                        RESOLVER_OPS,
                        NAMELESS_RESOLVER,
                        OTHER_DEPT_RESOLVER,
                        DEPT_MANAGER);
    }

    @BeforeEach
    void resetState() {
        ports.reset();
        published.publishedIds.clear();
        clearInvocations(audit);
    }

    @org.junit.jupiter.api.AfterEach
    void cleanUpTickets() {
        deleteTickets(TwoTenantDatabases.tenantA(), acmeTickets);
        deleteTickets(TwoTenantDatabases.tenantB(), betaTickets);
    }

    @Test
    void listsManagedNeedsUpdateTicketsWithSignalsAssigneeOpenVersionAndFilters_AC_018_1() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Instant stillRightAt = NOW.minus(Duration.ofDays(5));
        Instant olderEntry = NOW.minus(Duration.ofDays(2));
        Instant newerEntry = NOW.minus(Duration.ofDays(1));

        UUID first = ticket(acme, OPS, "NU-101", "Alpha guide", "NEEDS_UPDATE", "SOLUTION_FORM", 2, RESOLVER_OPS);
        decision(acme, first, MANAGER, "STILL_RIGHT", "Still valid then", stillRightAt);
        decision(acme, first, null, "NEEDS_UPDATE", "Low helpful rate", olderEntry);
        // Old report and rating before STILL_RIGHT must not be counted.
        report(acme, first, RESOLVER_OPS, "Old report", stillRightAt.minus(Duration.ofHours(1)));
        rating(acme, first, RESOLVER_OPS, "NOT_HELPFUL", stillRightAt.minus(Duration.ofHours(2)));
        // Signals after STILL_RIGHT: 2 reports, 3 ratings (1 HELPFUL, 2 NOT_HELPFUL -> 1/3).
        report(acme, first, RESOLVER_OPS, "Step 2 broken", stillRightAt.plus(Duration.ofHours(1)));
        report(acme, first, MANAGER, "Outdated screenshot", stillRightAt.plus(Duration.ofHours(2)));
        rating(acme, first, MANAGER, "HELPFUL", stillRightAt.plus(Duration.ofHours(1)));
        rating(acme, first, NAMELESS_RESOLVER, "NOT_HELPFUL", stillRightAt.plus(Duration.ofHours(2)));
        rating(acme, first, OTHER_DEPT_RESOLVER, "NOT_HELPFUL", stillRightAt.plus(Duration.ofHours(3)));
        // Open new version in DRAFT.
        openVersion(acme, first, OPS, "NU-101", 3, "DRAFT");

        UUID second = ticket(acme, SUPPORT, "NU-102", "Beta guide", "NEEDS_UPDATE", "CSV", 1, null);
        decision(acme, second, null, "NEEDS_UPDATE", "Reported outdated", newerEntry);

        // Excluded tickets: unmanaged Project, other status, other Workspace.
        UUID unmanaged = ticket(acme, UNMANAGED, "NU-103", "Hidden", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        decision(acme, unmanaged, null, "NEEDS_UPDATE", "Hidden", olderEntry);
        ticket(acme, OPS, "NU-104", "Published", "PUBLISHED", "SOLUTION_FORM", 1, null);
        UUID foreign = ticket(
                TwoTenantDatabases.tenantB(), OPS, "NU-105", "Beta ticket", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        decision(TwoTenantDatabases.tenantB(), foreign, null, "NEEDS_UPDATE", "Beta", olderEntry);

        ports.wrongMarksHandler = (id, since) -> id.equals(first) ? Set.of(RESOLVER_OPS, MANAGER) : Set.of();

        inAcme(get("/api/v1/needs-update-tickets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].ticketId").value(contains(first.toString(), second.toString())))
                .andExpect(jsonPath("$.content[0].sourceTicketId").value("NU-101"))
                .andExpect(jsonPath("$.content[0].version").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Alpha guide"))
                .andExpect(jsonPath("$.content[0].project.projectId").value(OPS.toString()))
                .andExpect(jsonPath("$.content[0].project.name").value("Operations"))
                .andExpect(jsonPath("$.content[0].department.departmentId").value(OPS_DEPARTMENT.toString()))
                .andExpect(jsonPath("$.content[0].department.name").value("NU Operations"))
                .andExpect(jsonPath("$.content[0].writerName").value("Minh Tran"))
                .andExpect(jsonPath("$.content[0].enteredNeedsUpdateAt").value(olderEntry.toString()))
                .andExpect(jsonPath("$.content[0].reportCount").value(2))
                .andExpect(jsonPath("$.content[0].ratingCount").value(3))
                .andExpect(jsonPath("$.content[0].wrongMarkCount").value(2))
                .andExpect(jsonPath("$.content[0].assigneeId").value(RESOLVER_OPS.toString()))
                .andExpect(jsonPath("$.content[0].assigneeName").value("An Resolver"))
                .andExpect(jsonPath("$.content[0].openVersionStatus").value("DRAFT"))
                .andExpect(jsonPath("$.content[1].ratingCount").value(0))
                .andExpect(jsonPath("$.content[1].helpfulRate").value(nullValue()))
                .andExpect(jsonPath("$.content[1].assigneeId").value(nullValue()))
                .andExpect(jsonPath("$.content[1].assigneeName").value(nullValue()))
                .andExpect(jsonPath("$.content[1].openVersionStatus").value(nullValue()));

        String rateBody = inAcme(get("/api/v1/needs-update-tickets"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        double rate = com.jayway.jsonpath.JsonPath.read(rateBody, "$.content[0].helpfulRate");
        assertThat(rate).isCloseTo(1.0 / 3.0, within(1e-6));

        // Department filter narrows to SUPPORT; unmanaged Department yields an empty page.
        inAcme(get("/api/v1/needs-update-tickets").param("departmentId", SUPPORT_DEPARTMENT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].ticketId").value(contains(second.toString())))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        inAcme(get("/api/v1/needs-update-tickets").param("departmentId", OTHER_DEPARTMENT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(empty()))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @ParameterizedTest
    @CsvSource({
        "enteredAt,asc,NU-101",
        "enteredAt,desc,NU-102",
        "sourceTicketId,asc,NU-101",
        "sourceTicketId,desc,NU-102",
        "title,asc,NU-101",
        "title,desc,NU-102",
        "project,asc,Operations",
        "project,desc,Support"
    })
    void supportsEveryListSortAndPaging_AC_018_1(String field, String direction, String expected) throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID first = ticket(acme, OPS, "NU-101", "Alpha", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        decision(acme, first, null, "NEEDS_UPDATE", "Old", NOW.minus(Duration.ofDays(3)));
        UUID second = ticket(acme, SUPPORT, "NU-102", "Beta", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        decision(acme, second, null, "NEEDS_UPDATE", "New", NOW.minus(Duration.ofDays(1)));

        inAcme(get("/api/v1/needs-update-tickets").param("sort", field + "," + direction))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(field.equals("project") ? "$.content[0].project.name" : "$.content[0].sourceTicketId")
                                .value(expected));
    }

    @ParameterizedTest
    @CsvSource({"sort,title,sideways", "sort,unknown,asc", "sort,enteredAt,", "page,-1,", "size,0,", "size,101,"})
    void refusesInvalidListSortAndPagingWithMsg06_AC_018_1(String param, String value, String direction)
            throws Exception {
        inAcme(get("/api/v1/needs-update-tickets")
                        .param(
                                param,
                                param.equals("sort") ? value + "," + (direction == null ? "" : direction) : value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void listsEligibleAssigneesAssignsReplacesAuditsAndExposesOnDetail_AC_018_2_BUG_461() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID ticketId = ticket(acme, OPS, "NU-201", "VPN fix", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        decision(acme, ticketId, null, "NEEDS_UPDATE", "Reported", NOW.minus(Duration.ofHours(2)));

        // Eligible D-R6 accounts for a DEPARTMENT Solution of OPS: An Resolver, Bao Department Manager, Lan Manager,
        // nameless-nu@example.test (ordered by name).
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", ticketId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].id")
                        .value(contains(
                                RESOLVER_OPS.toString(),
                                DEPT_MANAGER.toString(),
                                MANAGER.toString(),
                                NAMELESS_RESOLVER.toString())))
                .andExpect(jsonPath("$[0].fullName").value("An Resolver"))
                .andExpect(jsonPath("$[0].email").value("nu-resolver@example.test"))
                .andExpect(jsonPath("$[3].fullName").value(nullValue()))
                .andExpect(jsonPath("$[3].email").value("nameless-nu@example.test"));

        inAcme(assignRequest(ticketId, RESOLVER_OPS)).andExpect(status().isNoContent());

        assertThat(assigneeOf(acme, ticketId)).isEqualTo(RESOLVER_OPS);
        verify(audit)
                .record(
                        eq(AuditAction.UPDATE_ASSIGNED),
                        eq("TICKET"),
                        eq(ticketId),
                        eq(Map.of("assigneeId", RESOLVER_OPS)));

        // Ticket Detail exposes updateAssigneeId for the web Update Solution button (D47).
        inAcme(get("/api/v1/tickets/{ticketId}", ticketId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updateAssigneeId").value(RESOLVER_OPS.toString()));

        // Re-assigning replaces the earlier assignee and records a new audit entry.
        inAcme(assignRequest(ticketId, NAMELESS_RESOLVER)).andExpect(status().isNoContent());
        assertThat(assigneeOf(acme, ticketId)).isEqualTo(NAMELESS_RESOLVER);
        verify(audit)
                .record(
                        eq(AuditAction.UPDATE_ASSIGNED),
                        eq("TICKET"),
                        eq(ticketId),
                        eq(Map.of("assigneeId", NAMELESS_RESOLVER)));
    }

    @Test
    void refusesAnAssigneeWhoMayNotOpenAProjectScopeTicket_AC_018_3_BUG_436() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID ticketId = ticket(acme, OPS, "NU-251", "VPN fix", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        acme.update("update ticket set solution_scope = 'PROJECT' where ticket_id = ?", ticketId);

        // D-R6 + AC-008.1: a PROJECT Solution opens only to Resolvers and Project Managers of its Project.
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", ticketId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id")
                        .value(contains(RESOLVER_OPS.toString(), MANAGER.toString(), NAMELESS_RESOLVER.toString())));

        inAcme(assignRequest(ticketId, DEPT_MANAGER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(assigneeOf(acme, ticketId)).isNull();
        verifyNoInteractions(audit);

        inAcme(assignRequest(ticketId, RESOLVER_OPS)).andExpect(status().isNoContent());
        assertThat(assigneeOf(acme, ticketId)).isEqualTo(RESOLVER_OPS);
    }

    @Test
    void assignsACompanyScopeTicketToAResolverOfAnotherDepartment_AC_018_2_BUG_436() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID ticketId = ticket(acme, OPS, "NU-252", "VPN fix", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        acme.update("update ticket set solution_scope = 'COMPANY' where ticket_id = ?", ticketId);

        // D-R6 + AC-008.1: a COMPANY Solution opens to every Active Ticket Resolver or Project Manager.
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", ticketId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id")
                        .value(hasItems(
                                RESOLVER_OPS.toString(),
                                DEPT_MANAGER.toString(),
                                MANAGER.toString(),
                                OTHER_DEPT_RESOLVER.toString())))
                .andExpect(jsonPath("$[*].id").value(not(hasItem(INACTIVE_RESOLVER.toString()))))
                .andExpect(jsonPath("$[*].id").value(not(hasItem(EMPLOYEE_ONLY.toString()))));

        inAcme(assignRequest(ticketId, OTHER_DEPT_RESOLVER)).andExpect(status().isNoContent());
        assertThat(assigneeOf(acme, ticketId)).isEqualTo(OTHER_DEPT_RESOLVER);
        verify(audit)
                .record(
                        eq(AuditAction.UPDATE_ASSIGNED),
                        eq("TICKET"),
                        eq(ticketId),
                        eq(Map.of("assigneeId", OTHER_DEPT_RESOLVER)));
    }

    @Test
    void refusesEveryDisallowedAssigneeAndChecksOrder_AC_018_3_E16() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID needsUpdate = ticket(acme, OPS, "NU-301", "VPN fix", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        UUID publishedTicket = ticket(acme, OPS, "NU-302", "Published", "PUBLISHED", "SOLUTION_FORM", 1, null);
        UUID unmanagedTicket = ticket(acme, UNMANAGED, "NU-303", "Unmanaged", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        UUID foreignTicket =
                ticket(TwoTenantDatabases.tenantB(), OPS, "NU-304", "Beta", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);

        // E16: inactive, Employee, other Department, foreign Workspace account, unknown id -> 400 MSG06.
        for (UUID badAssignee :
                List.of(INACTIVE_RESOLVER, EMPLOYEE_ONLY, OTHER_DEPT_RESOLVER, FOREIGN_RESOLVER, UUID.randomUUID())) {
            inAcme(assignRequest(needsUpdate, badAssignee))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MSG06"));
        }
        assertThat(assigneeOf(acme, needsUpdate)).isNull();
        verifyNoInteractions(audit);

        // Order: 404 -> 403 -> 409 -> 400.
        inAcme(assignRequest(UUID.randomUUID(), EMPLOYEE_ONLY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        inAcme(assignRequest(foreignTicket, EMPLOYEE_ONLY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        inAcme(assignRequest(unmanagedTicket, EMPLOYEE_ONLY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        inAcme(assignRequest(publishedTicket, EMPLOYEE_ONLY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        // Assignees endpoint enforces the same 404 -> 403 -> 409 checks.
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", foreignTicket))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", unmanagedTicket))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", publishedTicket))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void serialisesAssignRacingStillRight_AC_018_3_E17() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID ticketId = ticket(acme, OPS, "NU-RACE", "Race test", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);

        CountDownLatch start = new CountDownLatch(1);
        var securityContext = SecurityContextHolder.getContext();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var assignFuture = executor.submit(() -> {
                SecurityContextHolder.setContext(securityContext);
                start.await();
                return inAcme(assignRequest(ticketId, RESOLVER_OPS))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            });
            var stillRightFuture = executor.submit(() -> {
                SecurityContextHolder.setContext(securityContext);
                start.await();
                return inAcme(stillRightRequest(List.of(ticketId), "Verified against prod"))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            });
            start.countDown();
            int assignStatus = assignFuture.get(10, TimeUnit.SECONDS);
            int stillRightStatus = stillRightFuture.get(10, TimeUnit.SECONDS);

            assertThat(stillRightStatus).isEqualTo(200);
            assertThat(assignStatus).isIn(204, 409);
            assertThat(statusOf(acme, ticketId)).isEqualTo("PUBLISHED");
            if (assignStatus == 409) {
                assertThat(assigneeOf(acme, ticketId)).isNull();
            } else {
                assertThat(assigneeOf(acme, ticketId)).isEqualTo(RESOLVER_OPS);
            }
        }
    }

    @Test
    void confirmsStillRightAtomicallyStoresDecisionsPublishesAndValidatesReason_AC_018_4_E19() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID first = ticket(acme, OPS, "NU-401", "First", "NEEDS_UPDATE", "SOLUTION_FORM", 1, RESOLVER_OPS);
        UUID second = ticket(acme, SUPPORT, "NU-402", "Second", "NEEDS_UPDATE", "CSV", 1, null);
        // A Rejected newer version is not open, so Still right is allowed.
        openVersion(acme, first, OPS, "NU-401", 2, "REJECTED");

        // E19: blank reason and 1,001-char reason refused with 400; nothing changed.
        inAcme(stillRightRequest(List.of(first), "   ")).andExpect(status().isBadRequest());
        inAcme(stillRightRequest(List.of(first), "x".repeat(1001))).andExpect(status().isBadRequest());
        inAcme(stillRightRequest(List.of(), "Valid")).andExpect(status().isBadRequest());
        inAcme(stillRightRequest(List.of(first, first), "Valid")).andExpect(status().isBadRequest());
        List<UUID> oversized = new ArrayList<>();
        oversized.add(first);
        for (int i = 1; i < 501; i++) {
            oversized.add(UUID.randomUUID());
        }
        inAcme(stillRightRequest(oversized, "Valid")).andExpect(status().isBadRequest());
        assertThat(statusOf(acme, first)).isEqualTo("NEEDS_UPDATE");

        // E19: HTML reason stored verbatim (trimmed) as plain text.
        String htmlReason = "  <b>Checked</b> against v2.5  ";
        inAcme(stillRightRequest(List.of(first, second), htmlReason))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        for (UUID id : List.of(first, second)) {
            assertThat(statusOf(acme, id)).isEqualTo("PUBLISHED");
            assertThat(acme.queryForMap(
                            "select decision, reviewer_id, feedback from ticket_decision where ticket_id = ?", id))
                    .containsEntry("decision", "STILL_RIGHT")
                    .containsEntry("reviewer_id", MANAGER)
                    .containsEntry("feedback", "<b>Checked</b> against v2.5");
        }
        // update_assignee_id is preserved per design.
        assertThat(assigneeOf(acme, first)).isEqualTo(RESOLVER_OPS);
        assertThat(published.publishedIds).singleElement().satisfies(ids -> assertThat(ids)
                .containsExactlyInAnyOrder(first, second));
    }

    @Test
    void refusesStillRightWhenAnyTicketNotNeedsUpdateOrHasOpenVersion_AC_018_5_E18() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID eligible = ticket(acme, OPS, "NU-501", "Eligible", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        UUID notNeedsUpdate = ticket(acme, OPS, "NU-502", "Published", "PUBLISHED", "SOLUTION_FORM", 1, null);

        inAcme(stillRightRequest(List.of(eligible, notNeedsUpdate), "Still good"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(statusOf(acme, eligible)).isEqualTo("NEEDS_UPDATE");
        assertThat(decisionCount(acme, eligible)).isZero();

        for (String openStatus : List.of("DRAFT", "PENDING_REVIEW", "CHANGES_REQUESTED", "EXPIRED")) {
            UUID withOpen =
                    ticket(acme, OPS, "NU-503-" + openStatus, "With open", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
            openVersion(acme, withOpen, OPS, "NU-503-" + openStatus, 2, openStatus);

            inAcme(stillRightRequest(List.of(eligible, withOpen), "Still good"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG06"));
            assertThat(statusOf(acme, eligible)).isEqualTo("NEEDS_UPDATE");
            assertThat(statusOf(acme, withOpen)).isEqualTo("NEEDS_UPDATE");
            assertThat(decisionCount(acme, eligible)).isZero();
            assertThat(decisionCount(acme, withOpen)).isZero();
        }
    }

    @Test
    @WithAnonymousUser
    void deniesAnonymousCallersOnAllEndpoints_AC_018_7_E15() throws Exception {
        UUID anyId = UUID.randomUUID();
        inAcme(get("/api/v1/needs-update-tickets")).andExpect(status().isUnauthorized());
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", anyId)).andExpect(status().isUnauthorized());
        inAcme(assignRequest(anyId, RESOLVER_OPS)).andExpect(status().isUnauthorized());
        inAcme(stillRightRequest(List.of(anyId), "Valid")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithTSolveUser(id = NeedsUpdateApiIT.MANAGER_ID, roles = Role.TICKET_RESOLVER)
    void deniesNonProjectManagerCallersOnAllEndpoints_AC_018_7_E15() throws Exception {
        UUID anyId = UUID.randomUUID();
        inAcme(get("/api/v1/needs-update-tickets")).andExpect(status().isForbidden());
        inAcme(get("/api/v1/needs-update-tickets/{ticketId}/assignees", anyId)).andExpect(status().isForbidden());
        inAcme(assignRequest(anyId, RESOLVER_OPS)).andExpect(status().isForbidden());
        inAcme(stillRightRequest(List.of(anyId), "Valid")).andExpect(status().isForbidden());
    }

    @Test
    void enforcesWorkspaceAndManagedProjectScopeOnStillRightAndList_AC_018_7_E15() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID eligible = ticket(acme, OPS, "NU-701", "Eligible", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        UUID unmanaged = ticket(acme, UNMANAGED, "NU-702", "Unmanaged", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);
        UUID foreign =
                ticket(TwoTenantDatabases.tenantB(), OPS, "NU-703", "Beta", "NEEDS_UPDATE", "SOLUTION_FORM", 1, null);

        inAcme(stillRightRequest(List.of(eligible, foreign), "Valid"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        inAcme(stillRightRequest(List.of(eligible, unmanaged), "Valid"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        assertThat(statusOf(acme, eligible)).isEqualTo("NEEDS_UPDATE");
        assertThat(statusOf(TwoTenantDatabases.tenantB(), foreign)).isEqualTo("NEEDS_UPDATE");

        // Unbound workspace or other workspace -> 403.
        mvc.perform(get("/api/v1/needs-update-tickets")).andExpect(status().isForbidden());
        workspace.runIn(TwoTenantDatabases.BETA, () -> {
            try {
                mvc.perform(get("/api/v1/needs-update-tickets")).andExpect(status().isForbidden());
                mvc.perform(assignRequest(foreign, FOREIGN_RESOLVER)).andExpect(status().isForbidden());
                mvc.perform(stillRightRequest(List.of(foreign), "Valid")).andExpect(status().isForbidden());
                return null;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private ResultActions inAcme(RequestBuilder request) {
        return workspace.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private static RequestBuilder assignRequest(UUID ticketId, UUID assigneeId) {
        return post("/api/v1/reviews/assign-update")
                .with(csrf())
                .contentType("application/json")
                .content("{\"ticketId\":\"" + ticketId + "\",\"assigneeId\":\"" + assigneeId + "\"}");
    }

    private static RequestBuilder stillRightRequest(List<UUID> ticketIds, String reason) {
        String ids = ticketIds.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(","));
        String escapedReason = reason.replace("\\", "\\\\").replace("\"", "\\\"");
        return post("/api/v1/reviews/still-right")
                .with(csrf())
                .contentType("application/json")
                .content("{\"ticketIds\":[" + ids + "],\"reason\":\"" + escapedReason + "\"}");
    }

    private static void deleteTickets(JdbcTemplate db, List<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        for (int i = ids.size() - 1; i >= 0; i--) {
            UUID id = ids.get(i);
            db.update("delete from ticket_feedback where ticket_id = ?", id);
            db.update("delete from ticket_report where ticket_id = ?", id);
            db.update("delete from ticket_decision where ticket_id = ?", id);
            db.update("delete from ticket where ticket_id = ?", id);
        }
        ids.clear();
    }

    private static void insertUser(
            JdbcTemplate db, UUID id, String email, String fullName, String status, Long departmentId) {
        db.update(
                "insert into app_user (id, email, full_name, status, created_at) values (?, ?, ?, ?, now())",
                id,
                email,
                fullName,
                status);
        UserDepartmentFixtures.setByKey(db, id, departmentId);
    }

    private static void insertRole(JdbcTemplate db, UUID userId, String role) {
        db.update("insert into user_role (user_id, role, assigned_at) values (?, ?, now())", userId, role);
    }

    private static void insertMembership(JdbcTemplate db, UUID userId, UUID projectId, String roleInProject) {
        db.update(
                "insert into project_membership (user_id, project_id, role_in_project) values (?, ?, ?)",
                userId,
                projectId,
                roleInProject);
    }

    private UUID ticket(
            JdbcTemplate db,
            UUID projectId,
            String key,
            String title,
            String status,
            String source,
            int version,
            UUID updateAssigneeId) {
        UUID id = db.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, writer, title, symptoms,
                                    root_cause, resolution_steps, scope, version, update_assignee_id)
                values (?, ?, ?, ?, 'Minh Tran', ?, 'Error', 'Token', 'Restart', 'Users', ?, ?)
                returning ticket_id
                """, UUID.class, key, projectId, source, status, title, version, updateAssigneeId);
        track(db, id);
        return id;
    }

    private UUID openVersion(
            JdbcTemplate db, UUID replacesTicketId, UUID projectId, String key, int version, String status) {
        UUID id = db.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, writer, title, symptoms,
                                    root_cause, resolution_steps, scope, version, replaces_ticket_id)
                values (?, ?, 'UPDATE', ?, 'Minh Tran', 'Updated', 'Error', 'Token', 'Restart', 'Users', ?, ?)
                returning ticket_id
                """, UUID.class, key, projectId, status, version, replacesTicketId);
        track(db, id);
        return id;
    }

    private void track(JdbcTemplate db, UUID ticketId) {
        if (db.getDataSource() == TwoTenantDatabases.tenantA().getDataSource()) {
            acmeTickets.add(ticketId);
        } else {
            betaTickets.add(ticketId);
        }
    }

    private static void decision(
            JdbcTemplate db, UUID ticketId, UUID reviewerId, String decision, String feedback, Instant at) {
        db.update(
                """
                insert into ticket_decision (ticket_id, reviewer_id, reviewer, decision, feedback, decided_at)
                values (?, ?, ?, ?, ?, ?)
                """,
                ticketId,
                reviewerId,
                reviewerId == null ? "T-Solve" : null,
                decision,
                feedback,
                Timestamp.from(at));
    }

    private static void report(JdbcTemplate db, UUID ticketId, UUID reporterId, String reason, Instant at) {
        db.update("""
                insert into ticket_report (ticket_id, reporter_id, reason, reported_at)
                values (?, ?, ?, ?)
                """, ticketId, reporterId, reason, Timestamp.from(at));
    }

    private static void rating(JdbcTemplate db, UUID ticketId, UUID userId, String rating, Instant at) {
        db.update("""
                insert into ticket_feedback (ticket_id, user_id, rating, channel, created_at, updated_at)
                values (?, ?, ?, 'WEB', ?, ?)
                """, ticketId, userId, rating, Timestamp.from(at), Timestamp.from(at));
    }

    private static String statusOf(JdbcTemplate db, UUID ticketId) {
        return db.queryForObject("select status from ticket where ticket_id = ?", String.class, ticketId);
    }

    private static UUID assigneeOf(JdbcTemplate db, UUID ticketId) {
        return db.queryForObject("select update_assignee_id from ticket where ticket_id = ?", UUID.class, ticketId);
    }

    private static int decisionCount(JdbcTemplate db, UUID ticketId) {
        return db.queryForObject("select count(*) from ticket_decision where ticket_id = ?", Integer.class, ticketId);
    }
}
