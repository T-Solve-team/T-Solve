package vn.tsolve.chatbot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotAskRequest;
import vn.tsolve.chatbot.answer.entity.ChatbotAnswer;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.chatbot.answer.repository.ChatbotAnswerRepository;
import vn.tsolve.chatbot.answer.service.ChatbotAnswerService;
import vn.tsolve.chatbot.answer.service.ChatbotRetrieval;
import vn.tsolve.chatbot.answer.service.impl.ChatbotAnswerServiceImpl;
import vn.tsolve.chatbot.conversation.service.ChatConversationService;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.dto.UserDetailResponse;
import vn.tsolve.identity.service.UserDetailService;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;

class ChatbotAnswerTimeoutIT {
    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    private static final String ASK_TIMEOUT = "3s";
    private static final long SLOW_SAVE_DELAY_MILLIS = 3500;
    private static final PostgreSQLContainer<?> SERVER = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));
    private String databaseName;
    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;
    private LocalContainerEntityManagerFactoryBean factory;

    @BeforeAll
    static void startServer() {
        SERVER.start();
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop();
    }

    @BeforeEach
    void createDatabase() throws Exception {
        databaseName = "chatbot_" + UUID.randomUUID().toString().replace("-", "");
        adminJdbc().execute("CREATE DATABASE " + databaseName);
        dataSource = new DriverManagerDataSource(
                "jdbc:postgresql://" + SERVER.getHost() + ":" + SERVER.getMappedPort(5432) + "/" + databaseName,
                SERVER.getUsername(),
                SERVER.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        try (Liquibase liquibase = liquibase()) {
            liquibase.update("");
        }
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("vn.tsolve.chatbot.answer.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        factory.afterPropertiesSet();
    }

    @AfterEach
    void dropDatabase() {
        if (factory != null) {
            factory.destroy();
        }
        adminJdbc().execute("DROP DATABASE IF EXISTS " + databaseName + " WITH (FORCE)");
    }

    @Test
    void rollsBackTheAnswerRowAndPublishesNothingOnTimeout_BUG_165_AC_018_4() {
        UUID userId = jdbc.queryForObject(
                "INSERT INTO app_user (email, status, created_at) VALUES (?, 'ACTIVE', now()) RETURNING id",
                UUID.class,
                "asker@example.test");
        var user = new TSolveUser(userId, "asker@example.test", "Asker", Set.of());
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var repository = new JpaRepositoryFactory(entityManager).getRepository(ChatbotAnswerRepository.class);
        var slowAnswers = mock(ChatbotAnswerRepository.class, delegatesTo(repository));
        doAnswer(invocation -> {
                    ChatbotAnswer saved = repository.saveAndFlush(invocation.getArgument(0));
                    // Prove an insert reached PostgreSQL so the timeout must roll back a real row.
                    assertThat(entityManager
                                    .createQuery("SELECT count(a) FROM ChatbotAnswer a", Long.class)
                                    .getSingleResult())
                            .isEqualTo(1L);
                    TimeUnit.MILLISECONDS.sleep(SLOW_SAVE_DELAY_MILLIS);
                    return saved;
                })
                .when(slowAnswers)
                .save(any(ChatbotAnswer.class));
        var embeddings = mock(EmbeddingClient.class);
        when(embeddings.embed(any())).thenReturn(List.of(new float[1024]));
        var published = new ArrayList<ChatbotKnowledgeGapEvent>();

        new ApplicationContextRunner()
                .withUserConfiguration(ChatbotRetrieval.class, ChatbotAnswerServiceImpl.class)
                .withInitializer(context -> context.addApplicationListener(event -> {
                    if (event instanceof PayloadApplicationEvent<?> payload
                            && payload.getPayload() instanceof ChatbotKnowledgeGapEvent gap) {
                        published.add(gap);
                    }
                }))
                .withPropertyValues("CHATBOT_ASK_TIMEOUT=" + ASK_TIMEOUT)
                .withBean(EmbeddingClient.class, () -> embeddings)
                .withBean(LlmClient.class, () -> mock(LlmClient.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SolutionRetrieval.class, () -> mock(SolutionRetrieval.class))
                .withBean(WikiSources.class, () -> mock(WikiSources.class))
                .withBean(UserDetailService.class, () -> mock(UserDetailService.class))
                .withBean(ProjectService.class, () -> mock(ProjectService.class))
                .withBean(ChatbotAnswerRepository.class, () -> slowAnswers)
                .withBean(ChatConversationService.class, () -> mock(ChatConversationService.class))
                .withBean(PlatformTransactionManager.class, () -> new JpaTransactionManager(factory.getObject()))
                .withBean("applicationTaskExecutor", Executor.class, () -> Runnable::run)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var service = context.getBean(ChatbotAnswerService.class);
                    assertThatThrownBy(() -> service.ask(user, new ChatbotAskRequest("question", null)))
                            .isInstanceOf(AiUnavailableException.class)
                            .hasMessage("MSG06")
                            .hasNoCause();
                    verify(slowAnswers).save(any(ChatbotAnswer.class));
                    // A fresh JDBC connection observes the database after the service transaction has ended.
                    assertThat(jdbc.queryForObject("SELECT count(*) FROM chatbot_answer", Integer.class))
                            .isZero();
                    assertThat(published).isEmpty();
                });
    }

    @Test
    void stalledClassifierFailsOpenWithinDeadline_AC_009_7_BUG_329() throws InterruptedException {
        UUID userId = jdbc.queryForObject(
                "INSERT INTO app_user (email, status, created_at) VALUES (?, 'ACTIVE', now()) RETURNING id",
                UUID.class,
                "asker@example.test");
        var user = new TSolveUser(userId, "asker@example.test", "Asker", Set.of());
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var repository = new JpaRepositoryFactory(entityManager).getRepository(ChatbotAnswerRepository.class);
        var embeddings = mock(EmbeddingClient.class);
        when(embeddings.embed(any())).thenReturn(List.of(new float[1024]));
        var llm = mock(LlmClient.class);
        var solutions = mock(SolutionRetrieval.class);
        var wiki = mock(WikiSources.class);
        var users = mock(UserDetailService.class);
        when(users.getDetail(user.id(), user)).thenReturn(mock(UserDetailResponse.class));
        var stalled = new CountDownLatch(1);
        var classifierFinished = new CountDownLatch(1);
        when(llm.chat(any(), any())).thenAnswer(invocation -> {
            try {
                stalled.await();
                return "{\"category\":\"OFF_TOPIC\",\"query\":\"\"}";
            } finally {
                classifierFinished.countDown();
            }
        });
        // Two threads: the stalled classifier keeps one, the embedding runs on the other.
        var executor = Executors.newFixedThreadPool(2);
        try {
            new ApplicationContextRunner()
                    .withUserConfiguration(ChatbotRetrieval.class, ChatbotAnswerServiceImpl.class)
                    .withPropertyValues("CHATBOT_ASK_TIMEOUT=" + ASK_TIMEOUT)
                    .withBean(EmbeddingClient.class, () -> embeddings)
                    .withBean(LlmClient.class, () -> llm)
                    .withBean(ObjectMapper.class, ObjectMapper::new)
                    .withBean(SolutionRetrieval.class, () -> solutions)
                    .withBean(WikiSources.class, () -> wiki)
                    .withBean(UserDetailService.class, () -> users)
                    .withBean(ProjectService.class, () -> mock(ProjectService.class))
                    .withBean(ChatbotAnswerRepository.class, () -> repository)
                    .withBean(ChatConversationService.class, () -> mock(ChatConversationService.class))
                    .withBean(PlatformTransactionManager.class, () -> new JpaTransactionManager(factory.getObject()))
                    .withBean("applicationTaskExecutor", Executor.class, () -> executor)
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        var service = context.getBean(ChatbotAnswerService.class);
                        // The classifier gets a third of the 3 s deadline, then the question is searched as asked.
                        var response = service.ask(user, new ChatbotAskRequest("question", null));
                        assertThat(response.outcome()).isEqualTo(Outcome.NO_SOURCE);
                        verify(embeddings).embed(List.of("question"));
                        assertThat(jdbc.queryForObject("SELECT outcome FROM chatbot_answer", String.class))
                                .isEqualTo("NO_SOURCE");
                        stalled.countDown();
                        assertThat(classifierFinished.await(2, TimeUnit.SECONDS))
                                .isTrue();
                    });
        } finally {
            stalled.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
        }
        // The late OFF_TOPIC reply must not change the stored row or add one.
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM chatbot_answer WHERE outcome = 'NO_SOURCE'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chatbot_answer", Integer.class))
                .isEqualTo(1);
    }

    private Liquibase liquibase() throws Exception {
        Connection connection = dataSource.getConnection();
        return new Liquibase(
                CHANGELOG,
                new ClassLoaderResourceAccessor(),
                DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(connection)));
    }

    private static JdbcTemplate adminJdbc() {
        return new JdbcTemplate(
                new DriverManagerDataSource(SERVER.getJdbcUrl(), SERVER.getUsername(), SERVER.getPassword()));
    }
}
