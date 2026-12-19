package vn.tsolve.search.retrieval.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.search.embedding.repository.PgVector;

class SolutionRetrievalRepositoryIT {
    private static final PostgreSQLContainer<?> SERVER = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));
    private static LocalContainerEntityManagerFactoryBean factory;
    private static JdbcTemplate jdbc;
    private EntityManager entityManager;
    private SolutionRetrievalRepository repository;

    @BeforeAll
    static void startServer() throws Exception {
        SERVER.start();
        var dataSource = new DriverManagerDataSource(SERVER.getJdbcUrl(), SERVER.getUsername(), SERVER.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        try (Connection connection = dataSource.getConnection();
                ClassLoaderResourceAccessor resources = new ClassLoaderResourceAccessor();
                Liquibase liquibase = new Liquibase(
                        "db/changelog/db.changelog-master.xml",
                        resources,
                        DatabaseFactory.getInstance()
                                .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            liquibase.update("");
        }
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("vn.tsolve.search.scope.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.afterPropertiesSet();
    }

    @AfterAll
    static void stopServer() {
        if (factory != null) {
            factory.destroy();
        }
        SERVER.stop();
    }

    @BeforeEach
    void prepareRepository() {
        jdbc.execute("TRUNCATE ticket, project, department CASCADE");
        entityManager = factory.getObject().createEntityManager();
        repository = new JpaRepositoryFactory(entityManager).getRepository(SolutionRetrievalRepository.class);
    }

    @AfterEach
    void closeEntityManager() {
        entityManager.close();
    }

    @Test
    void returnsNearestAboveCutOff_AC_010_1_BUG_153() {
        insert("FIRST", "ACTIVE", "PUBLISHED", 1, 0);
        insert("TIE", "ACTIVE", "PUBLISHED", 1, 0);
        insert("NEXT", "ACTIVE", "PUBLISHED", 0.8f, 0.6f);
        insert("FAR", "ACTIVE", "PUBLISHED", 0, 1);

        // Equal similarity: the internal ticket id breaks the tie. It is a UUID, so read its order from the database.
        List<String> tieOrder = jdbc.queryForList(
                "SELECT symptoms FROM ticket WHERE symptoms IN ('FIRST', 'TIE') ORDER BY ticket_id", String.class);
        assertThat(nearest(0.7, 2))
                .extracting(SolutionRetrievalRepository.SolutionRow::getSymptoms)
                .containsExactlyElementsOf(tieOrder);
        assertThat(nearest(0.7, 5))
                .extracting(SolutionRetrievalRepository.SolutionRow::getSymptoms)
                .containsExactly(tieOrder.get(0), tieOrder.get(1), "NEXT");
        var first = nearest(1, 5).getFirst();
        assertThat(first.getSymptoms()).isEqualTo(tieOrder.getFirst());
        assertThat(first.getSimilarity()).isEqualTo(1);
        assertThat(first.getRootCause()).isEqualTo("Root cause");
        assertThat(first.getResolutionSteps()).isEqualTo("Resolution");
        assertThat(first.getWorkaround()).isBlank();
        assertThat(first.getScopeOfApplicability()).isEqualTo("Scope");
    }

    @Test
    void returnsTheTicketsPublicId_AC_010_2() {
        insert("FIRST", "ACTIVE", "PUBLISHED", 1, 0);
        UUID publicId = jdbc.queryForObject("SELECT public_id FROM ticket WHERE symptoms = 'FIRST'", UUID.class);
        assertThat(nearest(0.7, 5))
                .extracting(
                        SolutionRetrievalRepository.TicketSolutionRow::getTicketId,
                        SolutionRetrievalRepository.TicketSolutionRow::getStatus)
                .containsExactly(tuple(publicId, "PUBLISHED"));
    }

    @Test
    void returnsNeedsUpdateWithStatusAndExcludesDraftAndProjectScope_AC_010_2_AC_010_3() {
        UUID project = project(department("IT", "ACTIVE"), "ITA");
        ticket(project, "PUB", "PUBLISHED", 1, 0);
        ticket(project, "OUTDATED", "NEEDS_UPDATE", "COMPANY", 0.8f, 0.6f);
        ticket(project, "DRAFT", "DRAFT", 1, 0);
        ticket(project, "PROJECT_PUBLISHED", "PUBLISHED", "PROJECT", 1, 0);
        ticket(project, "PROJECT_OUTDATED", "NEEDS_UPDATE", "PROJECT", 1, 0);

        assertThat(nearest(0.7, 5))
                .extracting(
                        SolutionRetrievalRepository.SolutionRow::getSymptoms,
                        SolutionRetrievalRepository.TicketSolutionRow::getStatus)
                .containsExactly(tuple("PUB", "PUBLISHED"), tuple("OUTDATED", "NEEDS_UPDATE"));
    }

    @Test
    void leavesOutUnpublishedInactiveOrFar_AC_010_3() {
        insert("UNPUBLISHED", "ACTIVE", "UNPUBLISHED", 1, 0);
        insert("INACTIVE", "DELETED", "PUBLISHED", 1, 0);
        insert("FAR", "ACTIVE", "PUBLISHED", 0, 1);
        assertThat(nearest(0.7, 5)).isEmpty();
    }

    @Test
    void ignoresTheUsersDepartments_AC_010_1() {
        insert("IT", "ACTIVE", "PUBLISHED", 1, 0);
        insert("HR", "ACTIVE", "PUBLISHED", 1, 0);
        assertThat(nearest(0.7, 5))
                .extracting(SolutionRetrievalRepository.SolutionRow::getSymptoms)
                .containsExactlyElementsOf(jdbc.queryForList(
                        "SELECT symptoms FROM ticket WHERE symptoms IN ('IT', 'HR') ORDER BY ticket_id", String.class));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM search_log", Integer.class))
                .isZero();
    }

    @Test
    void returnsNearestAcrossEligibleSolutionScopes_AC_011_1() {
        long department = department("IT", "ACTIVE");
        UUID project = project(department, "ITA");
        UUID sibling = project(department, "ITB");
        UUID other = project(department("HR", "ACTIVE"), "HRA");
        UUID first = ticket(project, "FIRST", "PUBLISHED", 1, 0);
        UUID tie = ticket(sibling, "TIE", "PUBLISHED", 1, 0);
        UUID company = ticket(other, "COMPANY", "PUBLISHED", "COMPANY", 0.9f, 0.4359f);
        UUID next = ticket(project, "NEXT", "PUBLISHED", "PROJECT", 0.8f, 0.6f);
        ticket(project, "FAR", "PUBLISHED", 0, 1);
        // A ticket imported before changeset 008 holds the hex form of the internal project id.
        UUID legacy = ticket(legacyId(project), "LEGACY", "PUBLISHED", "PROJECT", 0.75f, 0.6614f);

        // Equal similarity: the internal ticket id breaks the tie; the public id is what comes back.
        List<UUID> tieOrder = jdbc.queryForList(
                "SELECT public_id FROM ticket WHERE public_id IN (?, ?) ORDER BY ticket_id", UUID.class, first, tie);
        assertThat(repository.nearestInProjectDepartment(project, vector(1, 0), 0.7, 2))
                .extracting(SolutionRetrievalRepository.TicketSolutionRow::getTicketId)
                .containsExactlyElementsOf(tieOrder);
        assertThat(repository.nearestInProjectDepartment(project, vector(1, 0), 0.7, 5))
                .extracting(SolutionRetrievalRepository.TicketSolutionRow::getTicketId)
                .containsExactly(tieOrder.get(0), tieOrder.get(1), company, next, legacy);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM search_log", Integer.class))
                .isZero();
    }

    @Test
    void returnsSolutionScopeWithTicketIdAndSections_AC_011_2() {
        UUID project = project(department("IT", "ACTIVE"), "ITA");
        UUID ticketId = ticket(project, "MATCH", "PUBLISHED", "COMPANY", 1, 0);

        assertThat(repository.nearestInProjectDepartment(project, vector(1, 0), 0.7, 5))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.getTicketId()).isEqualTo(ticketId);
                    assertThat(row.getSymptoms()).isEqualTo("MATCH");
                    assertThat(row.getRootCause()).isEqualTo("Root cause");
                    assertThat(row.getResolutionSteps()).isEqualTo("Resolution");
                    assertThat(row.getWorkaround()).isBlank();
                    assertThat(row.getScopeOfApplicability()).isEqualTo("Scope");
                    assertThat(row.getSolutionScope()).isEqualTo("COMPANY");
                    assertThat(row.getSimilarity()).isEqualTo(1);
                });
    }

    @Test
    void excludesOutOfScopeUnpublishedInactiveOrFarSolutions_AC_011_3() {
        long department = department("IT", "ACTIVE");
        UUID project = project(department, "ITA");
        ticket(project, "UNPUBLISHED", "UNPUBLISHED", 1, 0);
        ticket(project, "OUTDATED", "NEEDS_UPDATE", "COMPANY", 1, 0);
        ticket(project, "FAR", "PUBLISHED", 0, 1);
        ticket(project(department("HR", "ACTIVE"), "HRA"), "OTHER", "PUBLISHED", 1, 0);
        ticket(project(department, "ITB"), "SIBLING", "PUBLISHED", "PROJECT", 1, 0);
        UUID deleted = project(department("OLD", "DELETED"), "OLDA");
        ticket(deleted, "INACTIVE", "PUBLISHED", "COMPANY", 1, 0);

        assertThat(repository.nearestInProjectDepartment(project, vector(1, 0), 0.7, 5))
                .isEmpty();
        assertThat(repository.nearestInProjectDepartment(deleted, vector(1, 0), 0.7, 5))
                .isEmpty();
    }

    @Test
    void returnsNoCompanySolutionsForAnUnknownProject_AC_011_3() {
        UUID project = project(department("IT", "ACTIVE"), "ITA");
        ticket(project, "COMPANY", "PUBLISHED", "COMPANY", 1, 0);

        assertThat(repository.nearestInProjectDepartment(UUID.randomUUID(), vector(1, 0), 0.7, 5))
                .isEmpty();
    }

    @Test
    void returnsTheNearestJiraTicketsOfTheProject_AC_016_1_AC_016_2() {
        long department = department("IT", "ACTIVE");
        UUID project = project(department, "SUP");
        jiraTicket(project, "SUP-1", "JIRA_IMPORT", "PUBLISHED", 1, 0);
        jiraTicket(project, "SUP-2", "SOLUTION_FORM", "NEEDS_UPDATE", 0.8f, 0.6f);
        jiraTicket(project, "SUP-3", "UPDATE", "PUBLISHED", 0.9f, 0.4359f);
        // A ticket imported before changeset 008 holds the hex form of the internal project id.
        jiraTicket(legacyId(project), "SUP-4", "JIRA_IMPORT", "PUBLISHED", 0.75f, 0.6614f);

        assertThat(repository.nearestJiraTicketsOfProject(project, vector(1, 0), 0.7, 3))
                .extracting(
                        SolutionRetrievalRepository.JiraTicketRow::getIssueKey,
                        row -> Math.round(row.getSimilarity() * 100) / 100.0)
                .containsExactly(tuple("SUP-1", 1.0), tuple("SUP-3", 0.9), tuple("SUP-2", 0.8));
        assertThat(repository.nearestJiraTicketsOfProject(project, vector(1, 0), 0.7, 10))
                .extracting(SolutionRetrievalRepository.JiraTicketRow::getIssueKey)
                .containsExactly("SUP-1", "SUP-3", "SUP-2", "SUP-4");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM search_log", Integer.class))
                .isZero();
    }

    @Test
    void breaksEqualSimilarityByTheInternalTicketId_AC_016_1() {
        UUID project = project(department("IT", "ACTIVE"), "SUP");
        jiraTicket(project, "SUP-1", "JIRA_IMPORT", "PUBLISHED", 1, 0);
        jiraTicket(project, "SUP-2", "JIRA_IMPORT", "PUBLISHED", 1, 0);

        List<String> tieOrder = jdbc.queryForList(
                "SELECT source_ticket_id FROM ticket WHERE source_ticket_id IN (?, ?) ORDER BY ticket_id",
                String.class,
                "SUP-1",
                "SUP-2");

        assertThat(repository.nearestJiraTicketsOfProject(project, vector(1, 0), 0.7, 10))
                .extracting(SolutionRetrievalRepository.JiraTicketRow::getIssueKey)
                .containsExactlyElementsOf(tieOrder);
    }

    @Test
    void leavesOutOtherProjectsSourcesStatusesAndFarTickets_AC_016_3() {
        long department = department("IT", "ACTIVE");
        UUID project = project(department, "SUP");
        jiraTicket(project(department, "OPS"), "OPS-1", "JIRA_IMPORT", "PUBLISHED", 1, 0);
        jiraTicket(project, "MAN-1", "MANUAL", "PUBLISHED", 1, 0);
        jiraTicket(project, "CSV-1", "CSV", "PUBLISHED", 1, 0);
        jiraTicket(project, "SUP-5", "SOLUTION_FORM", "DRAFT", 1, 0);
        jiraTicket(project, "SUP-6", "JIRA_IMPORT", "UNPUBLISHED", 1, 0);
        jiraTicket(project, "SUP-7", "JIRA_IMPORT", "PUBLISHED", 0, 1);

        assertThat(repository.nearestJiraTicketsOfProject(project, vector(1, 0), 0.7, 10))
                .isEmpty();
        assertThat(repository.nearestJiraTicketsOfProject(UUID.randomUUID(), vector(1, 0), 0.7, 10))
                .isEmpty();
    }

    private long department(String name, String status) {
        return jdbc.queryForObject(
                "INSERT INTO department(name, status) VALUES (?, ?) RETURNING department_id", Long.class, name, status);
    }

    private UUID project(long department, String key) {
        return jdbc.queryForObject(
                "INSERT INTO project(department_id, jira_project_key) VALUES (?, ?) RETURNING public_id",
                UUID.class,
                department,
                key);
    }

    private UUID legacyId(UUID project) {
        return jdbc.queryForObject(
                "SELECT lpad(to_hex(project_id), 32, '0')::uuid FROM project WHERE public_id = ?", UUID.class, project);
    }

    private UUID ticket(UUID projectId, String key, String status, float x, float y) {
        return ticket(projectId, key, status, "DEPARTMENT", x, y);
    }

    private UUID ticket(UUID projectId, String key, String status, String solutionScope, float x, float y) {
        var ids = jdbc.queryForMap("""
                INSERT INTO ticket(source_ticket_id, project_id, source, status, solution_scope, title,
                                   symptoms, root_cause, resolution_steps, workaround, scope)
                VALUES (?, ?, 'CSV', ?, ?, 'Private title', ?, 'Root cause', 'Resolution', '  ', 'Scope')
                RETURNING ticket_id, public_id
                """, key, projectId, status, solutionScope, key);
        jdbc.update(
                "INSERT INTO ticket_embedding(ticket_id, embedding, model) VALUES (?, CAST(? AS vector), 'bge-m3')",
                ids.get("ticket_id"),
                vector(x, y));
        return (UUID) ids.get("public_id");
    }

    private void jiraTicket(UUID projectId, String key, String source, String status, float x, float y) {
        Object ticketId = jdbc.queryForObject("""
                INSERT INTO ticket(source_ticket_id, project_id, source, status, solution_scope, title,
                                   symptoms, root_cause, resolution_steps, scope)
                VALUES (?, ?, ?, ?, 'DEPARTMENT', 'Private title', 'Symptoms', 'Root cause', 'Resolution', 'Scope')
                RETURNING ticket_id
                """, Object.class, key, projectId, source, status);
        jdbc.update(
                "INSERT INTO ticket_embedding(ticket_id, embedding, model) VALUES (?, CAST(? AS vector), 'bge-m3')",
                ticketId,
                vector(x, y));
    }

    private List<SolutionRetrievalRepository.TicketSolutionRow> nearest(double minimum, int limit) {
        return repository.nearest(vector(1, 0), minimum, limit);
    }

    private void insert(String key, String departmentStatus, String ticketStatus, float x, float y) {
        ticket(project(department(key, departmentStatus), key), key, ticketStatus, x, y);
    }

    private static String vector(float x, float y) {
        float[] vector = new float[1024];
        vector[0] = x;
        vector[1] = y;
        return PgVector.literal(vector);
    }
}
