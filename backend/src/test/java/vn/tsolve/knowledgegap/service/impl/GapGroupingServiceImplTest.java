package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.knowledgegap.config.KnowledgeGapProperties;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.repository.GapGroupingRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapGroupingService;

class GapGroupingServiceImplTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-09T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-09T10:05:00Z");
    private static final String SECRET_QUESTION = "How do I reset my payroll VPN token 987654?";

    private final KnowledgeGapSignalRepository signals = mock(KnowledgeGapSignalRepository.class);
    private final KnowledgeGapTopicRepository topics = mock(KnowledgeGapTopicRepository.class);
    private final GapGroupingRepository grouping = mock(GapGroupingRepository.class);
    private final AccountDirectory accountDirectory = mock(AccountDirectory.class);
    private final GapPorts gapPorts = mock(GapPorts.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final KnowledgeGapProperties properties = new KnowledgeGapProperties(0.8, 3, 14);

    private GapGroupingServiceImpl service;
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    /** What goes wrong (or is unavailable) while a signal is grouped. */
    enum Failure {
        JOIN_UPDATE_NOT_APPLIED,
        JOIN_ASSIGN_NOT_APPLIED,
        TOPIC_DISAPPEARED_AFTER_JOIN,
        CREATE_RETURNS_NO_TOPIC,
        CREATE_ASSIGN_NOT_APPLIED,
        DATABASE_FAILURE
    }

    @BeforeEach
    void setUp() {
        when(grouping.acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY))
                .thenReturn(1);
        service = new GapGroupingServiceImpl(
                signals,
                topics,
                grouping,
                properties,
                provider(AccountDirectory.class, accountDirectory),
                provider(GapPorts.class, gapPorts),
                events,
                provider(Clock.class, Clock.fixed(NOW, ZoneOffset.UTC)));
        logger = (Logger) LoggerFactory.getLogger(GapGroupingServiceImpl.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @ParameterizedTest(name = "signal {0}")
    @MethodSource("signalsThatAreSkipped")
    void skipsMissingOrAlreadyGroupedSignalWithoutChangingAnything_Edge8_AC_002_5(
            String label, Optional<KnowledgeGapSignal> loaded) {
        UUID signalId = UUID.randomUUID();
        when(signals.findById(signalId)).thenReturn(loaded);

        service.group(signalId);

        InOrder order = inOrder(grouping, signals);
        order.verify(grouping).acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY);
        order.verify(signals).findById(signalId);
        verify(grouping, never()).findNearestTopic(any());
        verify(grouping, never()).createTopicFromSignal(any(), any(), any());
        verify(grouping, never()).assignSignalToTopic(any(), any());
        verify(grouping, never()).updateTopicAfterJoin(any(), any());
    }

    @ParameterizedTest(name = "nearest similarity {0}")
    @MethodSource("nearestTopics")
    void joinsNearestTopicWithinThresholdEpsilonOtherwiseCreatesTopicWithTruncatedTitle_Edge40_AC_002_2_AC_002_3(
            Double similarity, boolean joins) {
        UUID signalId = UUID.randomUUID();
        UUID nearestTopicId = UUID.randomUUID();
        UUID createdTopicId = UUID.randomUUID();
        String text = "  " + "x".repeat(130) + "  ";
        String expectedTitle = GapTitle.of(text);
        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, null, text)));
        when(grouping.findNearestTopic(signalId))
                .thenReturn(
                        similarity == null ? Optional.empty() : Optional.of(nearestTopic(nearestTopicId, similarity)));
        when(grouping.assignSignalToTopic(any(), any())).thenReturn(1);
        when(grouping.updateTopicAfterJoin(nearestTopicId, OCCURRED_AT)).thenReturn(1);
        when(grouping.createTopicFromSignal(signalId, expectedTitle, NOW)).thenReturn(createdTopicId);
        when(topics.findByIdForUpdate(nearestTopicId)).thenReturn(Optional.of(openTopic(nearestTopicId)));

        service.group(signalId);

        InOrder order = inOrder(grouping, signals);
        order.verify(grouping).acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY);
        order.verify(signals).findById(signalId);
        order.verify(grouping).findNearestTopic(signalId);
        if (joins) {
            order.verify(grouping).assignSignalToTopic(signalId, nearestTopicId);
            order.verify(grouping).updateTopicAfterJoin(nearestTopicId, OCCURRED_AT);
            verify(grouping, never()).createTopicFromSignal(any(), any(), any());
        } else {
            order.verify(grouping).createTopicFromSignal(signalId, expectedTitle, NOW);
            order.verify(grouping).assignSignalToTopic(signalId, createdTopicId);
            verify(grouping, never()).updateTopicAfterJoin(any(), any());
        }
    }

    @ParameterizedTest
    @EnumSource(Failure.class)
    void
            failsAndPropagatesForRollbackWhenAGroupingStepDoesNotApplyWithoutLoggingQuestionText_Edge6_AC_002_2_AC_002_3_AC_002_6(
                    Failure failure) {
        UUID signalId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        boolean joining = failure.name().startsWith("JOIN") || failure == Failure.TOPIC_DISAPPEARED_AFTER_JOIN;
        DataAccessResourceFailureException databaseFailure =
                new DataAccessResourceFailureException("Update failed for question '" + SECRET_QUESTION + "'");
        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, null, SECRET_QUESTION)));
        when(grouping.findNearestTopic(signalId))
                .thenReturn(joining ? Optional.of(nearestTopic(topicId, 0.9)) : Optional.empty());
        when(grouping.assignSignalToTopic(signalId, topicId))
                .thenReturn(failure == Failure.JOIN_ASSIGN_NOT_APPLIED ? 0 : 1);
        when(grouping.updateTopicAfterJoin(topicId, OCCURRED_AT))
                .thenReturn(failure == Failure.JOIN_UPDATE_NOT_APPLIED ? 0 : 1);
        when(topics.findByIdForUpdate(topicId))
                .thenReturn(
                        failure == Failure.TOPIC_DISAPPEARED_AFTER_JOIN
                                ? Optional.empty()
                                : Optional.of(openTopic(topicId)));
        when(grouping.createTopicFromSignal(signalId, SECRET_QUESTION, NOW))
                .thenReturn(failure == Failure.CREATE_RETURNS_NO_TOPIC ? null : topicId);
        if (failure == Failure.CREATE_ASSIGN_NOT_APPLIED) {
            when(grouping.assignSignalToTopic(signalId, topicId)).thenReturn(0);
        } else if (failure == Failure.DATABASE_FAILURE) {
            when(grouping.assignSignalToTopic(signalId, topicId)).thenThrow(databaseFailure);
        }

        if (failure == Failure.DATABASE_FAILURE) {
            assertThatThrownBy(() -> service.group(signalId)).isSameAs(databaseFailure);
        } else {
            assertThatThrownBy(() -> service.group(signalId)).isInstanceOf(IllegalStateException.class);
        }

        assertThat(appender.list)
                .noneSatisfy(event -> assertThat(event.getFormattedMessage()).contains(SECRET_QUESTION));
    }

    @Test
    void exposesEverySignalColumnThroughItsGetters_AC_001_3() {
        UUID id = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        Instant receivedAt = OCCURRED_AT.plusSeconds(5);
        KnowledgeGapSignal signal = signal(id, topicId, SECRET_QUESTION);
        ReflectionTestUtils.setField(signal, "kind", GapSignalKind.ISSUE);
        ReflectionTestUtils.setField(signal, "sourceRef", "SUP-1");
        ReflectionTestUtils.setField(signal, "departmentId", departmentId);
        ReflectionTestUtils.setField(signal, "projectId", projectId);
        ReflectionTestUtils.setField(signal, "receivedAt", receivedAt);

        assertThat(signal.getId()).isEqualTo(id);
        assertThat(signal.getKind()).isEqualTo(GapSignalKind.ISSUE);
        assertThat(signal.getSourceRef()).isEqualTo("SUP-1");
        assertThat(signal.getDepartmentId()).isEqualTo(departmentId);
        assertThat(signal.getProjectId()).isEqualTo(projectId);
        assertThat(signal.getText()).isEqualTo(SECRET_QUESTION);
        assertThat(signal.getOccurredAt()).isEqualTo(OCCURRED_AT);
        assertThat(signal.getReceivedAt()).isEqualTo(receivedAt);
        assertThat(signal.getTopicId()).isEqualTo(topicId);
    }

    private static Stream<Arguments> signalsThatAreSkipped() {
        return Stream.of(
                Arguments.of("missing", Optional.empty()),
                Arguments.of(
                        "already grouped", Optional.of(signal(UUID.randomUUID(), UUID.randomUUID(), SECRET_QUESTION))));
    }

    private static Stream<Arguments> nearestTopics() {
        return Stream.of(
                Arguments.of(0.8 - (GapGroupingService.SIMILARITY_EPSILON / 2.0), true),
                Arguments.of(0.79, false),
                Arguments.of(null, false));
    }

    private static KnowledgeGapSignal signal(UUID signalId, UUID topicId, String text) {
        KnowledgeGapSignal signal = BeanUtils.instantiateClass(KnowledgeGapSignal.class);
        ReflectionTestUtils.setField(signal, "id", signalId);
        ReflectionTestUtils.setField(signal, "topicId", topicId);
        ReflectionTestUtils.setField(signal, "text", text);
        ReflectionTestUtils.setField(signal, "occurredAt", OCCURRED_AT);
        return signal;
    }

    private static KnowledgeGapTopic openTopic(UUID topicId) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", topicId);
        ReflectionTestUtils.setField(topic, "status", GapStatus.OPEN);
        return topic;
    }

    private static GapGroupingRepository.NearestTopic nearestTopic(UUID topicId, double similarity) {
        return new GapGroupingRepository.NearestTopic() {
            @Override
            public UUID getTopicId() {
                return topicId;
            }

            @Override
            public double getSimilarity() {
                return similarity;
            }
        };
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
