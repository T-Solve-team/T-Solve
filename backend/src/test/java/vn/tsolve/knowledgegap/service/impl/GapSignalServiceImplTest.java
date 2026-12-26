package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;

class GapSignalServiceImplTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T09:00:05Z");
    private static final String SECRET_QUESTION = "How do I reset my payroll VPN token 987654?";

    private final KnowledgeGapSignalRepository signals = mock(KnowledgeGapSignalRepository.class);
    private final GapJobQueue jobQueue = mock(GapJobQueue.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final TenantContext tenantContext = mock(TenantContext.class);
    private final UUID workspaceId = UUID.randomUUID();
    private final TransactionStatus txStatus = new SimpleTransactionStatus();

    private GapSignalServiceImpl service;
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    /** How the Workspace id is available to the log line. */
    enum Tenant {
        BOUND,
        NO_WORKSPACE_ON_THREAD,
        NO_TENANT_CONTEXT
    }

    @BeforeEach
    void setUp() {
        when(tenantContext.currentWorkspaceId()).thenReturn(Optional.of(workspaceId));
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        service = serviceFor(Tenant.BOUND);
        logger = (Logger) LoggerFactory.getLogger(GapSignalServiceImpl.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void storesSignalInNewTransactionAndQueuesGroupingOnlyAfterCommit_AC_001_3() {
        UUID signalId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        UUID secondDepartmentId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        float[] vector = validVector();
        String vectorLiteral = GapVectors.literal(vector);
        GapSignalInput input = new GapSignalInput(
                GapSignalKind.CHATBOT_WEB,
                "ans-123",
                List.of(departmentId, secondDepartmentId),
                projectId,
                SECRET_QUESTION,
                vector,
                OCCURRED_AT);
        when(signals.insertIfAbsent(
                        "CHATBOT_WEB",
                        "ans-123",
                        departmentId,
                        projectId,
                        SECRET_QUESTION,
                        vectorLiteral,
                        OCCURRED_AT,
                        RECEIVED_AT))
                .thenReturn(Optional.of(signalId));

        Optional<UUID> recorded = service.record(input);

        assertThat(recorded).contains(signalId);
        InOrder order = inOrder(transactionManager, signals, jobQueue);
        order.verify(transactionManager)
                .getTransaction(argThat(definition ->
                        definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        order.verify(signals)
                .insertIfAbsent(
                        "CHATBOT_WEB",
                        "ans-123",
                        departmentId,
                        projectId,
                        SECRET_QUESTION,
                        vectorLiteral,
                        OCCURRED_AT,
                        RECEIVED_AT);
        order.verify(transactionManager).commit(txStatus);
        order.verify(jobQueue).enqueueGrouping(signalId);
        assertThat(appender.list).isEmpty();
    }

    @Test
    void selectsFirstDepartmentOrNoneAndDefaultsOccurredAtToReceivedAt_AC_001_3_AC_001_4() {
        UUID firstDepartment = UUID.randomUUID();
        UUID secondDepartment = UUID.randomUUID();
        UUID firstSignal = UUID.randomUUID();
        UUID secondSignal = UUID.randomUUID();
        UUID thirdSignal = UUID.randomUUID();
        float[] vector = validVector();
        String literal = GapVectors.literal(vector);

        when(signals.insertIfAbsent(
                        "ISSUE", "SUP-1", firstDepartment, null, "Summary 1", literal, OCCURRED_AT, RECEIVED_AT))
                .thenReturn(Optional.of(firstSignal));
        when(signals.insertIfAbsent("ISSUE", "SUP-2", null, null, "Summary 2", literal, OCCURRED_AT, RECEIVED_AT))
                .thenReturn(Optional.of(secondSignal));
        when(signals.insertIfAbsent("ISSUE", "SUP-3", null, null, "Summary 3", literal, RECEIVED_AT, RECEIVED_AT))
                .thenReturn(Optional.of(thirdSignal));

        assertThat(service.record(new GapSignalInput(
                        GapSignalKind.ISSUE,
                        "SUP-1",
                        List.of(firstDepartment, secondDepartment),
                        null,
                        "Summary 1",
                        vector,
                        OCCURRED_AT)))
                .contains(firstSignal);
        assertThat(service.record(new GapSignalInput(
                        GapSignalKind.ISSUE, "SUP-2", List.of(), null, "Summary 2", vector, OCCURRED_AT)))
                .contains(secondSignal);
        assertThat(service.record(
                        new GapSignalInput(GapSignalKind.ISSUE, "SUP-3", null, null, "Summary 3", vector, null)))
                .contains(thirdSignal);

        verify(signals)
                .insertIfAbsent(
                        "ISSUE", "SUP-1", firstDepartment, null, "Summary 1", literal, OCCURRED_AT, RECEIVED_AT);
        verify(signals).insertIfAbsent("ISSUE", "SUP-2", null, null, "Summary 2", literal, OCCURRED_AT, RECEIVED_AT);
        verify(signals).insertIfAbsent("ISSUE", "SUP-3", null, null, "Summary 3", literal, RECEIVED_AT, RECEIVED_AT);
    }

    @Test
    void queuesNoJobWhenInsertReportsDuplicate_AC_001_5() {
        float[] vector = validVector();
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());

        Optional<UUID> recorded = service.record(new GapSignalInput(
                GapSignalKind.CHATBOT_WEB, "ans-dup", List.of(), null, SECRET_QUESTION, vector, OCCURRED_AT));

        assertThat(recorded).isEmpty();
        verifyNoInteractions(jobQueue);
        assertThat(appender.list).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidInputs")
    void ignoresInvalidInputWithSingleWarnContainingOnlyKindAndWorkspace_Edge2_Edge6_AC_001_6(
            String label, GapSignalInput input, String expectedKind, Tenant tenant) {
        Optional<UUID> recorded = serviceFor(tenant).record(input);

        assertThat(recorded).isEmpty();
        verifyNoInteractions(signals, jobQueue, transactionManager);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains(expectedKind)
                    .contains(tenant == Tenant.BOUND ? workspaceId.toString() : "unbound")
                    .doesNotContain("src-ref-123")
                    .doesNotContain(SECRET_QUESTION)
                    .doesNotContain("0.12345");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failures")
    void logsSingleErrorWithoutThrowingOrLeakingTextWhenStoreOrQueueFails_Edge3_Edge6_AC_001_7(
            String label, GapSignalKind kind, boolean storeFails, String leakedFailureText) {
        UUID signalId = UUID.randomUUID();
        if (storeFails) {
            when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenThrow(new DataAccessResourceFailureException(
                            "Failed insert for text '" + SECRET_QUESTION + "' vector=[0.12345]"));
        } else {
            when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(Optional.of(signalId));
            when(jobQueue.enqueueGrouping(signalId))
                    .thenThrow(new IllegalStateException("Jobs database offline while handling " + SECRET_QUESTION));
        }

        Optional<UUID> recorded = service.record(
                new GapSignalInput(kind, "ans-err", List.of(), null, SECRET_QUESTION, validVector(), OCCURRED_AT));

        if (storeFails) {
            assertThat(recorded).isEmpty();
            verify(transactionManager).rollback(txStatus);
            verify(transactionManager, never()).commit(any());
            verifyNoInteractions(jobQueue);
        } else {
            assertThat(recorded).contains(signalId);
            verify(transactionManager).commit(txStatus);
            verify(transactionManager, never()).rollback(any());
        }
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage())
                    .contains(kind.name())
                    .contains(workspaceId.toString())
                    .doesNotContain("Exception")
                    .doesNotContain(leakedFailureText)
                    .doesNotContain(SECRET_QUESTION)
                    .doesNotContain("0.12345")
                    .doesNotContain("ans-err");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void ignoresInvalidIssueWithoutFailingPublisher_AC_001_6_BUG_516() {
        service.recordInCurrentTransaction(input(GapSignalKind.ISSUE, "SUP-1", SECRET_QUESTION, null));

        verifyNoInteractions(signals, transactionManager, jobQueue);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Knowledge gap signal ignored: ISSUE workspace=" + workspaceId);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void rethrowsIssueStoreFailure_AC_001_10_BUG_516() {
        GapSignalInput issue = input(GapSignalKind.ISSUE, "SUP-1", SECRET_QUESTION, validVector());
        var failure = new DataAccessResourceFailureException("Failed insert for " + SECRET_QUESTION + " [0.12345]");
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(failure);

        assertThatThrownBy(() -> service.recordInCurrentTransaction(issue)).isSameAs(failure);

        verifyNoInteractions(transactionManager, jobQueue);
        assertIssueError();
    }

    @Test
    void logsIssueQueueFailureOnlyAfterCommit_AC_001_3_AC_001_7_BUG_516() {
        UUID signalId = UUID.randomUUID();
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(signalId));
        when(jobQueue.enqueueGrouping(signalId)).thenThrow(new IllegalStateException(SECRET_QUESTION));

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.recordInCurrentTransaction(input(GapSignalKind.ISSUE, "SUP-1", SECRET_QUESTION, validVector()));
            verifyNoInteractions(transactionManager, jobQueue);
            TransactionSynchronizationUtils.triggerAfterCommit();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        verify(jobQueue).enqueueGrouping(signalId);
        assertIssueError();
    }

    private void assertIssueError() {
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Knowledge gap signal not recorded: ISSUE workspace=" + workspaceId);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void holdsNoAskerIdentityFieldAndOmitsContentFromToString_Edge6_AC_001_9() {
        List<String> forbiddenTerms = List.of("user", "asker", "reporter", "author", "email", "account", "name");
        for (RecordComponent component : GapSignalInput.class.getRecordComponents()) {
            String lower = component.getName().toLowerCase();
            for (String term : forbiddenTerms) {
                assertThat(lower).as("GapSignalInput.%s", component.getName()).doesNotContain(term);
            }
        }
        for (Field field : KnowledgeGapSignal.class.getDeclaredFields()) {
            String lower = field.getName().toLowerCase();
            for (String term : forbiddenTerms) {
                assertThat(lower).as("KnowledgeGapSignal.%s", field.getName()).doesNotContain(term);
            }
        }

        GapSignalInput input = new GapSignalInput(
                GapSignalKind.CHATBOT_WEB, "ans-1", List.of(), null, SECRET_QUESTION, validVector(), OCCURRED_AT);
        assertThat(input.toString()).doesNotContain(SECRET_QUESTION).doesNotContain("0.12345");
    }

    private GapSignalServiceImpl serviceFor(Tenant tenant) {
        if (tenant == Tenant.NO_WORKSPACE_ON_THREAD) {
            TenantContext unbound = mock(TenantContext.class);
            when(unbound.currentWorkspaceId()).thenReturn(Optional.empty());
            return build(provider(TenantContext.class, unbound));
        }
        return build(provider(TenantContext.class, tenant == Tenant.BOUND ? tenantContext : null));
    }

    private GapSignalServiceImpl build(ObjectProvider<TenantContext> tenantProvider) {
        return new GapSignalServiceImpl(
                signals,
                jobQueue,
                transactionManager,
                tenantProvider,
                provider(Clock.class, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC)));
    }

    private static Stream<Arguments> invalidInputs() {
        float[] nanVector = validVector();
        nanVector[10] = Float.NaN;
        float[] infVector = validVector();
        infVector[20] = Float.POSITIVE_INFINITY;
        return Stream.of(
                Arguments.of("no input", null, "UNKNOWN", Tenant.NO_WORKSPACE_ON_THREAD),
                Arguments.of(
                        "no kind",
                        input(null, "src-ref-123", SECRET_QUESTION, validVector()),
                        "UNKNOWN",
                        Tenant.NO_TENANT_CONTEXT),
                Arguments.of(
                        "no source reference",
                        input(GapSignalKind.CHATBOT_WEB, null, SECRET_QUESTION, validVector()),
                        "CHATBOT_WEB",
                        Tenant.BOUND),
                Arguments.of(
                        "blank source reference",
                        input(GapSignalKind.CHATBOT_WEB, "   ", SECRET_QUESTION, validVector()),
                        "CHATBOT_WEB",
                        Tenant.BOUND),
                Arguments.of(
                        "no text",
                        input(GapSignalKind.CHATBOT_WEB, "src-ref-123", null, validVector()),
                        "CHATBOT_WEB",
                        Tenant.BOUND),
                Arguments.of(
                        "empty text",
                        input(GapSignalKind.CHATBOT_WEB, "src-ref-123", "", validVector()),
                        "CHATBOT_WEB",
                        Tenant.BOUND),
                Arguments.of(
                        "blank text",
                        input(GapSignalKind.CHATBOT_WEB, "src-ref-123", "   ", validVector()),
                        "CHATBOT_WEB",
                        Tenant.BOUND),
                Arguments.of(
                        "whitespace-only text",
                        input(GapSignalKind.CHATBOT_WEB, "src-ref-123", "\t\n ", validVector()),
                        "CHATBOT_WEB",
                        Tenant.BOUND),
                Arguments.of(
                        "no vector",
                        input(GapSignalKind.ISSUE, "src-ref-123", SECRET_QUESTION, null),
                        "ISSUE",
                        Tenant.BOUND),
                Arguments.of(
                        "empty vector",
                        input(GapSignalKind.ISSUE, "src-ref-123", SECRET_QUESTION, new float[0]),
                        "ISSUE",
                        Tenant.BOUND),
                Arguments.of(
                        "vector one dimension short",
                        input(
                                GapSignalKind.ISSUE,
                                "src-ref-123",
                                SECRET_QUESTION,
                                new float[GapVectors.DIMENSIONS - 1]),
                        "ISSUE",
                        Tenant.BOUND),
                Arguments.of(
                        "vector one dimension long",
                        input(
                                GapSignalKind.ISSUE,
                                "src-ref-123",
                                SECRET_QUESTION,
                                new float[GapVectors.DIMENSIONS + 1]),
                        "ISSUE",
                        Tenant.BOUND),
                Arguments.of(
                        "vector with NaN",
                        input(GapSignalKind.ISSUE, "src-ref-123", SECRET_QUESTION, nanVector),
                        "ISSUE",
                        Tenant.BOUND),
                Arguments.of(
                        "vector with infinity",
                        input(GapSignalKind.ISSUE, "src-ref-123", SECRET_QUESTION, infVector),
                        "ISSUE",
                        Tenant.BOUND));
    }

    private static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of("the store fails", GapSignalKind.CHATBOT_JIRA_APP, true, "Failed insert"),
                Arguments.of(
                        "the queue fails after the commit", GapSignalKind.CHATBOT_WEB, false, "Jobs database offline"));
    }

    private static GapSignalInput input(GapSignalKind kind, String sourceRef, String text, float[] vector) {
        return new GapSignalInput(kind, sourceRef, List.of(), null, text, vector, OCCURRED_AT);
    }

    private static float[] validVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 0.12345f;
        return vector;
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
