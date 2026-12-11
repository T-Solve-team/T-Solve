package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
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

    @BeforeEach
    void setUp() {
        when(tenantContext.currentWorkspaceId()).thenReturn(Optional.of(workspaceId));
        when(transactionManager.getTransaction(any())).thenReturn(txStatus);
        service = new GapSignalServiceImpl(
                signals,
                jobQueue,
                transactionManager,
                provider(TenantContext.class, tenantContext),
                provider(Clock.class, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC)));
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
    void selectsFirstDepartmentOrNoneWhenListIsEmpty_AC_001_4() {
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
        when(signals.insertIfAbsent("ISSUE", "SUP-3", null, null, "Summary 3", literal, OCCURRED_AT, RECEIVED_AT))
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
                        new GapSignalInput(GapSignalKind.ISSUE, "SUP-3", null, null, "Summary 3", vector, OCCURRED_AT)))
                .contains(thirdSignal);

        verify(signals)
                .insertIfAbsent(
                        "ISSUE", "SUP-1", firstDepartment, null, "Summary 1", literal, OCCURRED_AT, RECEIVED_AT);
        verify(signals).insertIfAbsent("ISSUE", "SUP-2", null, null, "Summary 2", literal, OCCURRED_AT, RECEIVED_AT);
        verify(signals).insertIfAbsent("ISSUE", "SUP-3", null, null, "Summary 3", literal, OCCURRED_AT, RECEIVED_AT);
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

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n "})
    void ignoresBlankTextWithSingleWarnContainingOnlyKindAndWorkspace_Edge2_Edge6_AC_001_6(String blankText) {
        Optional<UUID> recorded = service.record(new GapSignalInput(
                GapSignalKind.CHATBOT_WEB, "ans-blank", List.of(), null, blankText, validVector(), OCCURRED_AT));

        assertThat(recorded).isEmpty();
        verifyNoInteractions(signals, jobQueue, transactionManager);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("CHATBOT_WEB")
                    .contains(workspaceId.toString())
                    .doesNotContain("ans-blank")
                    .doesNotContain("0.12345");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void ignoresInvalidVectorWithSingleWarnWithoutLoggingTextOrVector_Edge2_Edge6_AC_001_6() {
        float[] nanVector = validVector();
        nanVector[10] = Float.NaN;
        float[] infVector = validVector();
        infVector[20] = Float.POSITIVE_INFINITY;
        List<float[]> invalidVectors = Arrays.asList(
                null,
                new float[0],
                new float[GapVectors.DIMENSIONS - 1],
                new float[GapVectors.DIMENSIONS + 1],
                nanVector,
                infVector);

        for (float[] invalid : invalidVectors) {
            appender.list.clear();
            Optional<UUID> recorded = service.record(new GapSignalInput(
                    GapSignalKind.ISSUE, "SUP-99", List.of(), null, SECRET_QUESTION, invalid, OCCURRED_AT));

            assertThat(recorded).isEmpty();
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage())
                        .contains("ISSUE")
                        .contains(workspaceId.toString())
                        .doesNotContain(SECRET_QUESTION)
                        .doesNotContain("SUP-99")
                        .doesNotContain("0.12345");
                assertThat(event.getThrowableProxy()).isNull();
            });
        }
        verifyNoInteractions(signals, jobQueue, transactionManager);
    }

    @Test
    void logsSingleErrorWithoutThrowingOrLeakingTextWhenStoreFails_Edge6_AC_001_7() {
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataAccessResourceFailureException(
                        "Failed insert for text '" + SECRET_QUESTION + "' vector=[0.12345]"));

        Optional<UUID> recorded = service.record(new GapSignalInput(
                GapSignalKind.CHATBOT_JIRA_APP,
                "ans-err",
                List.of(),
                null,
                SECRET_QUESTION,
                validVector(),
                OCCURRED_AT));

        assertThat(recorded).isEmpty();
        verify(transactionManager).rollback(txStatus);
        verify(transactionManager, never()).commit(any());
        verifyNoInteractions(jobQueue);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage())
                    .contains("CHATBOT_JIRA_APP")
                    .contains(workspaceId.toString())
                    .doesNotContain("DataAccessResourceFailureException")
                    .doesNotContain("Failed insert")
                    .doesNotContain(SECRET_QUESTION)
                    .doesNotContain("0.12345")
                    .doesNotContain("ans-err");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void keepsCommittedSignalAndLogsSingleErrorWhenQueueFails_Edge3_Edge6_AC_001_7() {
        UUID signalId = UUID.randomUUID();
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(signalId));
        when(jobQueue.enqueueGrouping(signalId))
                .thenThrow(new IllegalStateException("Jobs database offline while handling " + SECRET_QUESTION));

        Optional<UUID> recorded = service.record(new GapSignalInput(
                GapSignalKind.CHATBOT_WEB, "ans-qfail", List.of(), null, SECRET_QUESTION, validVector(), OCCURRED_AT));

        assertThat(recorded).contains(signalId);
        verify(transactionManager).commit(txStatus);
        verify(transactionManager, never()).rollback(any());
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage())
                    .contains("CHATBOT_WEB")
                    .contains(workspaceId.toString())
                    .doesNotContain("IllegalStateException")
                    .doesNotContain("Jobs database offline")
                    .doesNotContain(SECRET_QUESTION)
                    .doesNotContain("0.12345")
                    .doesNotContain("ans-qfail");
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
