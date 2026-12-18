package vn.tsolve.search.retrieval.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.dto.SimilarSolution;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.service.SimilarSolutions;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.search.embedding.repository.PgVector;
import vn.tsolve.search.retrieval.service.impl.SearchSimilarSolutions;
import vn.tsolve.search.scope.service.VisibleScope;
import vn.tsolve.search.scope.service.VisibleScope.Scope;
import vn.tsolve.support.PostgresTestBase;

class SearchSimilarSolutionsIT {
    private static final SolutionContent CONTENT = new SolutionContent(
            "Summary",
            "Description",
            new SolutionSections("Symptoms", "Root cause", "Resolution steps", "Workaround", "Excluded"));
    private static final List<String> EMBEDDING_TEXT =
            List.of("Summary\nDescription\nSymptoms\nRoot cause\nResolution steps\nWorkaround");

    private static LocalContainerEntityManagerFactoryBean factory;
    private static JdbcTemplate jdbc;

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final VisibleScope visibleScope = mock(VisibleScope.class);
    private final TSolveUser viewer = new TSolveUser(UUID.randomUUID(), "viewer@example.test", "Viewer", Set.of());
    private EntityManager entityManager;

    @BeforeAll
    static void prepareDatabase() throws Exception {
        var dataSource = new DriverManagerDataSource(
                PostgresTestBase.emptyDatabase("search_similar"),
                PostgresTestBase.SUPERUSER,
                PostgresTestBase.SUPERUSER_PASSWORD);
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
    static void closeFactory() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @BeforeEach
    void prepareContext() {
        jdbc.execute("TRUNCATE search_log, ticket, project, department CASCADE");
        entityManager = factory.getObject().createEntityManager();
        var repository = new JpaRepositoryFactory(entityManager).getRepository(SolutionRetrievalRepository.class);
        context.registerBean(SolutionRetrievalRepository.class, () -> repository);
        context.registerBean(EmbeddingClient.class, () -> embeddings);
        context.registerBean(AccountLookupService.class, () -> accounts);
        context.registerBean(VisibleScope.class, () -> visibleScope);
        // Scan using Spring's default component filters so registration depends on the production stereotype.
        var portType = new AssignableTypeFilter(SimilarSolutions.class);
        var scanner = new ClassPathBeanDefinitionScanner(context);
        scanner.addExcludeFilter((metadata, factory) -> !portType.match(metadata, factory));
        scanner.scan("vn.tsolve");
        context.refresh();
        when(embeddings.embed(EMBEDDING_TEXT)).thenReturn(List.of(vector(1, 0)));
        when(accounts.findActive(viewer.id())).thenReturn(Optional.of(viewer));
    }

    @AfterEach
    void closeContext() {
        context.close();
        if (entityManager != null) {
            entityManager.close();
        }
    }

    @Test
    void returnsNearestSearchableSolutionAcrossScopes_AC_015_1() {
        long department = department("IT", "ACTIVE");
        long otherDepartment = department("HR", "ACTIVE");
        Project own = project(department, "ITSUP");
        Project member = project(otherDepartment, "HRMEM");
        Project outside = project(otherDepartment, "HRBA");
        Project inactive = project(department("OLD", "DELETED"), "OLD");
        UUID departmentTicket =
                ticket(own.publicId(), "Department solution", "PUBLISHED", "DEPARTMENT", vector(0.8f, 0.6f));
        UUID companyTicket = ticket(outside.publicId(), "Company solution", "PUBLISHED", "COMPANY", vector(0.6f, 0.8f));
        UUID projectTicket =
                ticket(new UUID(0, member.id()), "Project solution", "NEEDS_UPDATE", "PROJECT", vector(0.48f, 0.14f));
        ticket(member.publicId(), "Other department", "PUBLISHED", "DEPARTMENT", vector(1, 0));
        ticket(outside.publicId(), "Other project", "PUBLISHED", "PROJECT", vector(1, 0));
        ticket(inactive.publicId(), "Inactive department", "PUBLISHED", "COMPANY", vector(1, 0));
        ticket(own.publicId(), "Draft", "DRAFT", "DEPARTMENT", vector(1, 0));
        ticket(own.publicId(), "Unpublished", "UNPUBLISHED", "DEPARTMENT", vector(1, 0));
        ticket(own.publicId(), "No embedding", "PUBLISHED", "DEPARTMENT", null);

        when(visibleScope.of(viewer)).thenReturn(scope(Set.of(department), Set.of(member.id())));
        assertClosest(projectTicket, "Project solution", 0.96);
        verify(embeddings).embed(EMBEDDING_TEXT);

        when(visibleScope.of(viewer)).thenReturn(scope(Set.of(department), Set.of()));
        assertClosest(departmentTicket, "Department solution", 0.8);

        when(visibleScope.of(viewer)).thenReturn(scope(Set.of(), Set.of()));
        assertClosest(companyTicket, "Company solution", 0.6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM search_log", Long.class))
                .isZero();
    }

    @Test
    void breaksCosineTiesByInternalTicketId_AC_015_1() {
        long department = department("IT", "ACTIVE");
        UUID project = project(department, "ITSUP").publicId();
        UUID expected = new UUID(0, 20);
        insertTicket(
                new UUID(0, 2),
                new UUID(0, 10),
                project,
                "Higher internal id",
                "PUBLISHED",
                "DEPARTMENT",
                vector(1, 0));
        insertTicket(new UUID(0, 1), expected, project, "Lower internal id", "PUBLISHED", "DEPARTMENT", vector(1, 0));
        when(visibleScope.of(viewer)).thenReturn(scope(Set.of(department), Set.of()));

        assertClosest(expected, "Lower internal id", 1);
    }

    @Test
    void registersSearchAsOnlySimilarSolutionsBean_AC_015_6() {
        assertThat(context.getBeansOfType(SimilarSolutions.class).values())
                .singleElement()
                .isInstanceOf(SearchSimilarSolutions.class);
    }

    private void assertClosest(UUID id, String title, double similarity) {
        SimilarSolution result = context.getBean(SimilarSolutions.class)
                .closest(viewer.id(), CONTENT)
                .orElseThrow();
        assertThat(result.solutionId()).isEqualTo(id);
        assertThat(result.title()).isEqualTo(title);
        assertThat(result.similarity()).isCloseTo(similarity, within(1e-6));
    }

    private Scope scope(Set<Long> departments, Set<Long> memberProjects) {
        return new Scope(departments, Set.of(), memberProjects, Optional.of(viewer.id()));
    }

    private long department(String name, String status) {
        return jdbc.queryForObject(
                "INSERT INTO department(name, status) VALUES (?, ?) RETURNING department_id", Long.class, name, status);
    }

    private Project project(long department, String key) {
        return jdbc.queryForObject(
                "INSERT INTO project(department_id, jira_project_key) VALUES (?, ?) RETURNING project_id, public_id",
                (row, index) -> new Project(row.getLong("project_id"), row.getObject("public_id", UUID.class)),
                department,
                key);
    }

    private UUID ticket(UUID project, String title, String status, String solutionScope, float[] embedding) {
        UUID publicId = UUID.randomUUID();
        insertTicket(UUID.randomUUID(), publicId, project, title, status, solutionScope, embedding);
        return publicId;
    }

    private void insertTicket(
            UUID id,
            UUID publicId,
            UUID project,
            String title,
            String status,
            String solutionScope,
            float[] embedding) {
        jdbc.update("""
                INSERT INTO ticket(ticket_id, public_id, source_ticket_id, project_id, source, status, solution_scope,
                                   title, root_cause, resolution_steps)
                VALUES (?, ?, ?, ?, 'CSV', ?, ?, ?, 'Root cause', 'Resolution')
                """, id, publicId, "T-" + id, project, status, solutionScope, title);
        if (embedding != null) {
            jdbc.update(
                    "INSERT INTO ticket_embedding(ticket_id, embedding, model) VALUES (?, CAST(? AS vector), 'bge-m3')",
                    id,
                    PgVector.literal(embedding));
        }
    }

    private static float[] vector(float x, float y) {
        float[] embedding = new float[EmbeddingClient.DIMENSIONS];
        embedding[0] = x;
        embedding[1] = y;
        return embedding;
    }

    private record Project(long id, UUID publicId) {}
}
