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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

    @Test
    void skipsMissingSignalWithoutChangingAnything_AC_002_5() {
        UUID signalId = UUID.randomUUID();
        when(signals.findById(signalId)).thenReturn(Optional.empty());

        service.group(signalId);

        InOrder order = inOrder(grouping, signals);
        order.verify(grouping).acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY);
        order.verify(signals).findById(signalId);
        verify(grouping, never()).findNearestTopic(any());
        verify(grouping, never()).createTopicFromSignal(any(), any(), any());
        verify(grouping, never()).assignSignalToTopic(any(), any());
        verify(grouping, never()).updateTopicAfterJoin(any(), any());
    }

    @Test
    void skipsAlreadyGroupedSignalWithoutChangingAnything_Edge8_AC_002_5() {
        UUID signalId = UUID.randomUUID();
        UUID existingTopicId = UUID.randomUUID();
        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, existingTopicId, SECRET_QUESTION)));

        service.group(signalId);

        InOrder order = inOrder(grouping, signals);
        order.verify(grouping).acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY);
        order.verify(signals).findById(signalId);
        verify(grouping, never()).findNearestTopic(any());
        verify(grouping, never()).createTopicFromSignal(any(), any(), any());
        verify(grouping, never()).assignSignalToTopic(any(), any());
        verify(grouping, never()).updateTopicAfterJoin(any(), any());
    }

    @Test
    void joinsNearestTopicWithinThresholdEpsilon_Edge40_AC_002_2() {
        UUID signalId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, null, SECRET_QUESTION)));
        when(grouping.findNearestTopic(signalId))
                .thenReturn(Optional.of(nearestTopic(topicId, 0.8 - (GapGroupingService.SIMILARITY_EPSILON / 2.0))));
        when(grouping.assignSignalToTopic(signalId, topicId)).thenReturn(1);
        when(grouping.updateTopicAfterJoin(topicId, OCCURRED_AT)).thenReturn(1);
        when(topics.findByIdForUpdate(topicId)).thenReturn(Optional.of(openTopic(topicId)));

        service.group(signalId);

        InOrder order = inOrder(grouping, signals);
        order.verify(grouping).acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY);
        order.verify(signals).findById(signalId);
        order.verify(grouping).findNearestTopic(signalId);
        order.verify(grouping).assignSignalToTopic(signalId, topicId);
        order.verify(grouping).updateTopicAfterJoin(topicId, OCCURRED_AT);
        verify(grouping, never()).createTopicFromSignal(any(), any(), any());
    }

    @Test
    void createsNewTopicWithTruncatedTitleWhenNearestTopicIsBelowThreshold_AC_002_3() {
        UUID signalId = UUID.randomUUID();
        UUID otherTopicId = UUID.randomUUID();
        UUID createdTopicId = UUID.randomUUID();
        String longText = "  " + "x".repeat(130) + "  ";
        String expectedTitle = GapTitle.of(longText);

        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, null, longText)));
        when(grouping.findNearestTopic(signalId)).thenReturn(Optional.of(nearestTopic(otherTopicId, 0.79)));
        when(grouping.createTopicFromSignal(signalId, expectedTitle, NOW)).thenReturn(createdTopicId);
        when(grouping.assignSignalToTopic(signalId, createdTopicId)).thenReturn(1);

        service.group(signalId);

        InOrder order = inOrder(grouping, signals);
        order.verify(grouping).acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY);
        order.verify(signals).findById(signalId);
        order.verify(grouping).findNearestTopic(signalId);
        order.verify(grouping).createTopicFromSignal(signalId, expectedTitle, NOW);
        order.verify(grouping).assignSignalToTopic(signalId, createdTopicId);
        verify(grouping, never()).updateTopicAfterJoin(any(), any());
    }

    @Test
    void propagatesDatabaseFailureForRollbackAndLogsNoQuestionText_Edge6_AC_002_6() {
        UUID signalId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        DataAccessResourceFailureException failure =
                new DataAccessResourceFailureException("Update failed for question '" + SECRET_QUESTION + "'");
        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, null, SECRET_QUESTION)));
        when(grouping.findNearestTopic(signalId)).thenReturn(Optional.empty());
        when(grouping.createTopicFromSignal(signalId, SECRET_QUESTION, NOW)).thenReturn(topicId);
        when(grouping.assignSignalToTopic(signalId, topicId)).thenThrow(failure);

        assertThatThrownBy(() -> service.group(signalId)).isSameAs(failure);

        assertThat(appender.list)
                .noneSatisfy(event -> assertThat(event.getFormattedMessage()).contains(SECRET_QUESTION));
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
