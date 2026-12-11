package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.knowledgegap.config.KnowledgeGapProperties;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.event.KnowledgeGapReopenedEvent;
import vn.tsolve.knowledgegap.repository.GapGroupingRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;

class GapReopenRuleTest {

    private static final Instant CREATED_AT = Instant.parse("2026-11-01T08:00:00Z");
    private static final Instant ASSIGNED_AT = Instant.parse("2026-11-05T08:00:00Z");
    private static final Instant CLOSED_AT = Instant.parse("2026-11-10T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final LocalDate DUE_DATE = LocalDate.of(2026, 11, 20);

    private static final UUID SIGNAL_ID = UUID.fromString("14000000-0000-0000-0000-000000000001");
    private static final UUID TOPIC_ID = UUID.fromString("14000000-0000-0000-0000-000000000010");
    private static final UUID DEPT_A = UUID.fromString("14000000-0000-0000-0000-000000000020");
    private static final UUID ASSIGNEE_ID = UUID.fromString("14000000-0000-0000-0000-000000000030");
    private static final UUID ASSIGNER_ID = UUID.fromString("14000000-0000-0000-0000-000000000031");
    private static final UUID CLOSER_ID = UUID.fromString("14000000-0000-0000-0000-000000000032");
    private static final UUID SOLUTION_LINK_ID = UUID.fromString("14000000-0000-0000-0000-000000000040");
    private static final UUID WIKI_LINK_ID = UUID.fromString("14000000-0000-0000-0000-000000000041");

    private static final String SECRET_TITLE = "Payroll VPN token 987654 resets on sleep";
    private static final String ASSIGNEE_EMAIL = "alice@example.test";

    private KnowledgeGapSignalRepository signals;
    private KnowledgeGapTopicRepository topics;
    private GapGroupingRepository grouping;
    private AccountDirectory accountDirectory;
    private GapPorts gapPorts;
    private ApplicationEventPublisher events;
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        signals = mock(KnowledgeGapSignalRepository.class);
        topics = mock(KnowledgeGapTopicRepository.class);
        grouping = mock(GapGroupingRepository.class);
        accountDirectory = mock(AccountDirectory.class);
        gapPorts = mock(GapPorts.class);
        events = mock(ApplicationEventPublisher.class);
        when(grouping.acquireGroupingLock(GapGroupingServiceImpl.GROUPING_LOCK_KEY))
                .thenReturn(1);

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
    void reopensClosedTopicAtExactReopenDaysBoundaryAndMovesLinkToPreviousLink_AC_006_1() {
        Instant oldest = CLOSED_AT.plus(Duration.ofDays(1));
        Instant middle = CLOSED_AT.plus(Duration.ofDays(6));
        Instant newest = oldest.plus(Duration.ofDays(14));

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, newest);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(newest, middle, oldest));
        when(accountDirectory.findById(ASSIGNEE_ID))
                .thenReturn(Optional.of(new DirectoryAccount(ASSIGNEE_ID, ASSIGNEE_EMAIL, "Alice Nguyen", true)));
        when(grouping.countSignalsAfterClose(TOPIC_ID, CLOSED_AT)).thenReturn(3L);
        when(gapPorts.departmentNames(Set.of(DEPT_A))).thenReturn(Map.of(DEPT_A, "IT Support"));

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.isReopened()).isTrue();
        assertThat(topic.getReopenedAt()).isEqualTo(NOW);
        assertThat(topic.getPreviousLinkType()).isEqualTo(GapLinkType.SOLUTION);
        assertThat(topic.getPreviousLinkId()).isEqualTo(SOLUTION_LINK_ID);
        assertThat(topic.getPreviousLinkTitle()).isEqualTo("Fix");
        assertThat(topic.getLinkType()).isNull();
        assertThat(topic.getLinkId()).isNull();
        assertThat(topic.getLinkTitle()).isNull();
        assertThat(topic.getClosedAt()).isNull();
        assertThat(topic.getClosedBy()).isNull();
        assertThat(topic.getAssigneeId()).isEqualTo(ASSIGNEE_ID);
        assertThat(topic.getAssignedBy()).isEqualTo(ASSIGNER_ID);
        assertThat(topic.getAssignedAt()).isEqualTo(ASSIGNED_AT);
        assertThat(topic.getDueDate()).isNull();

        verify(topics).save(topic);
        ArgumentCaptor<KnowledgeGapReopenedEvent> captor = ArgumentCaptor.forClass(KnowledgeGapReopenedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue())
                .isEqualTo(new KnowledgeGapReopenedEvent(TOPIC_ID, ASSIGNEE_ID, SECRET_TITLE, "IT Support", 3, NOW));
        assertNoSensitiveLogs();
    }

    @Test
    void reopensWhenFourSignalsSpanTwentyDaysAndThreeNewestFallWithinFourteenDays_Edge_26() {
        Instant s2 = CLOSED_AT.plus(Duration.ofDays(16));
        Instant s3 = CLOSED_AT.plus(Duration.ofDays(18));
        Instant s4 = CLOSED_AT.plus(Duration.ofDays(20));

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, null, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.WIKI_PAGE, WIKI_LINK_ID, "VPN Wiki");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, s4);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(s4, s3, s2));
        when(accountDirectory.findById(ASSIGNEE_ID))
                .thenReturn(Optional.of(new DirectoryAccount(ASSIGNEE_ID, ASSIGNEE_EMAIL, "Alice Nguyen", true)));
        when(grouping.countSignalsAfterClose(TOPIC_ID, CLOSED_AT)).thenReturn(4L);

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.isReopened()).isTrue();
        assertThat(topic.getReopenedAt()).isEqualTo(NOW);
        assertThat(topic.getPreviousLinkType()).isEqualTo(GapLinkType.WIKI_PAGE);
        assertThat(topic.getPreviousLinkId()).isEqualTo(WIKI_LINK_ID);
        assertThat(topic.getPreviousLinkTitle()).isEqualTo("VPN Wiki");
        assertThat(topic.getLinkType()).isNull();
        assertThat(topic.getLinkId()).isNull();
        assertThat(topic.getLinkTitle()).isNull();
        assertThat(topic.getAssigneeId()).isEqualTo(ASSIGNEE_ID);
        assertThat(topic.getDueDate()).isNull();

        verify(topics).save(topic);
        ArgumentCaptor<KnowledgeGapReopenedEvent> captor = ArgumentCaptor.forClass(KnowledgeGapReopenedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue())
                .isEqualTo(new KnowledgeGapReopenedEvent(TOPIC_ID, ASSIGNEE_ID, SECRET_TITLE, null, 4, NOW));
        verifyNoInteractions(gapPorts);
        assertNoSensitiveLogs();
    }

    @Test
    void keepsTopicClosedWhileCountsRiseWhenFewerThanReopenSignalsAfterClose_AC_006_4() {
        Instant s1 = CLOSED_AT.plus(Duration.ofDays(1));
        Instant s2 = CLOSED_AT.plus(Duration.ofDays(2));

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, s2);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(s2, s1));

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        verify(grouping).assignSignalToTopic(SIGNAL_ID, TOPIC_ID);
        verify(grouping).updateTopicAfterJoin(TOPIC_ID, s2);
        assertThat(topic.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(topic.isReopened()).isFalse();
        assertThat(topic.getReopenedAt()).isNull();
        assertThat(topic.getClosedAt()).isEqualTo(CLOSED_AT);
        assertThat(topic.getLinkId()).isEqualTo(SOLUTION_LINK_ID);
        assertThat(topic.getPreviousLinkId()).isNull();
        assertThat(topic.getAssigneeId()).isEqualTo(ASSIGNEE_ID);
        assertThat(topic.getDueDate()).isEqualTo(DUE_DATE);
        verify(topics, never()).save(any());
        verify(grouping, never()).countSignalsAfterClose(any(), any());
        verifyNoInteractions(accountDirectory, gapPorts, events);
    }

    @Test
    void keepsTopicClosedWhileCountsRiseWhenNewestSignalsExceedReopenDaysWindow_AC_006_4() {
        Instant oldest = CLOSED_AT.plus(Duration.ofDays(1));
        Instant middle = CLOSED_AT.plus(Duration.ofDays(8));
        Instant newest = oldest.plus(Duration.ofDays(14)).plusSeconds(1);

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, newest);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(newest, middle, oldest));

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        verify(grouping).assignSignalToTopic(SIGNAL_ID, TOPIC_ID);
        verify(grouping).updateTopicAfterJoin(TOPIC_ID, newest);
        assertThat(topic.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(topic.isReopened()).isFalse();
        assertThat(topic.getReopenedAt()).isNull();
        assertThat(topic.getLinkId()).isEqualTo(SOLUTION_LINK_ID);
        assertThat(topic.getPreviousLinkId()).isNull();
        verify(topics, never()).save(any());
        verify(grouping, never()).countSignalsAfterClose(any(), any());
        verifyNoInteractions(accountDirectory, gapPorts, events);
    }

    @Test
    void leavesUnassignedTopicUnassignedWithoutDueDateOrEventOnReopen_AC_006_3() {
        Instant s1 = CLOSED_AT.plus(Duration.ofHours(1));
        Instant s2 = CLOSED_AT.plus(Duration.ofHours(2));
        Instant s3 = CLOSED_AT.plus(Duration.ofHours(3));

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, null, null, GapLinkType.WIKI_PAGE, WIKI_LINK_ID, "SSO Guide");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, s3);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(s3, s2, s1));

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.isReopened()).isTrue();
        assertThat(topic.getReopenedAt()).isEqualTo(NOW);
        assertThat(topic.getPreviousLinkType()).isEqualTo(GapLinkType.WIKI_PAGE);
        assertThat(topic.getPreviousLinkId()).isEqualTo(WIKI_LINK_ID);
        assertThat(topic.getPreviousLinkTitle()).isEqualTo("SSO Guide");
        assertThat(topic.getLinkType()).isNull();
        assertThat(topic.getLinkId()).isNull();
        assertThat(topic.getLinkTitle()).isNull();
        assertThat(topic.getAssigneeId()).isNull();
        assertThat(topic.getDueDate()).isNull();
        assertThat(topic.getAssignedBy()).isNull();
        assertThat(topic.getAssignedAt()).isNull();
        verify(topics).save(topic);
        verify(grouping, never()).countSignalsAfterClose(any(), any());
        verifyNoInteractions(accountDirectory, gapPorts, events);
        assertNoSensitiveLogs();
    }

    @Test
    void unassignsDeactivatedAssigneeClearsDueDateAndPublishesNoEventOnReopen_Edge_28() {
        Instant s1 = CLOSED_AT.plus(Duration.ofHours(1));
        Instant s2 = CLOSED_AT.plus(Duration.ofHours(2));
        Instant s3 = CLOSED_AT.plus(Duration.ofHours(3));

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, s3);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(s3, s2, s1));
        when(accountDirectory.findById(ASSIGNEE_ID))
                .thenReturn(Optional.of(new DirectoryAccount(ASSIGNEE_ID, ASSIGNEE_EMAIL, "Former Member", false)));

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.isReopened()).isTrue();
        assertThat(topic.getReopenedAt()).isEqualTo(NOW);
        assertThat(topic.getAssigneeId()).isNull();
        assertThat(topic.getDueDate()).isNull();
        assertThat(topic.getAssignedBy()).isNull();
        assertThat(topic.getAssignedAt()).isNull();
        assertThat(topic.getPreviousLinkId()).isEqualTo(SOLUTION_LINK_ID);
        assertThat(topic.getLinkId()).isNull();
        verify(topics).save(topic);
        verify(grouping, never()).countSignalsAfterClose(any(), any());
        verifyNoInteractions(gapPorts, events);
        assertNoSensitiveLogs();
    }

    @Test
    void unassignsUnknownAssigneeAccountAndPublishesNoEventOnReopen_AC_006_3() {
        Instant s1 = CLOSED_AT.plus(Duration.ofHours(1));
        Instant s2 = CLOSED_AT.plus(Duration.ofHours(2));
        Instant s3 = CLOSED_AT.plus(Duration.ofHours(3));

        KnowledgeGapTopic topic = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, s3);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 3)))
                .thenReturn(List.of(s3, s2, s1));
        when(accountDirectory.findById(ASSIGNEE_ID)).thenReturn(Optional.empty());

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.getAssigneeId()).isNull();
        assertThat(topic.getDueDate()).isNull();
        assertThat(topic.getAssignedBy()).isNull();
        assertThat(topic.getAssignedAt()).isNull();
        verify(topics).save(topic);
        verifyNoInteractions(gapPorts, events);
    }

    @Test
    void respectsConfiguredReopenSignalsAndReopenDaysSettings_AC_006_1() {
        Instant s1 = CLOSED_AT.plus(Duration.ofDays(1));
        Instant s2 = s1.plus(Duration.ofDays(5));

        KnowledgeGapTopic topic =
                closedTopic(TOPIC_ID, DEPT_A, SECRET_TITLE, null, null, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, s2);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(grouping.findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 2)))
                .thenReturn(List.of(s2, s1));

        service(new KnowledgeGapProperties(0.8, 2, 5)).group(SIGNAL_ID);

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.getReopenedAt()).isEqualTo(NOW);
        verify(grouping).findRecentSignalTimesAfterClose(TOPIC_ID, CLOSED_AT, PageRequest.of(0, 2));
        verify(topics).save(topic);
    }

    @Test
    void skipsReopenCheckWhenJoinedTopicIsAlreadyOpen_AC_006_1() {
        Instant occurredAt = CLOSED_AT.plus(Duration.ofDays(1));
        KnowledgeGapTopic openTopic = openTopic(TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE);
        stubJoiningSignal(SIGNAL_ID, TOPIC_ID, occurredAt);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(openTopic));

        service(new KnowledgeGapProperties(0.8, 3, 14)).group(SIGNAL_ID);

        assertThat(openTopic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(openTopic.isReopened()).isFalse();
        assertThat(openTopic.getDueDate()).isEqualTo(DUE_DATE);
        verify(grouping, never()).findRecentSignalTimesAfterClose(any(), any(), any());
        verify(topics, never()).save(any());
        verifyNoInteractions(accountDirectory, gapPorts, events);
    }

    @Test
    void entityReopenRejectsOpenTopicAndNullTimestampWithoutMutatingState_AC_006_1() {
        KnowledgeGapTopic open = openTopic(TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE);
        assertThatThrownBy(() -> open.reopen(NOW, true)).isInstanceOf(IllegalStateException.class);
        assertThat(open.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(open.getDueDate()).isEqualTo(DUE_DATE);

        KnowledgeGapTopic closed = closedTopic(
                TOPIC_ID, DEPT_A, SECRET_TITLE, ASSIGNEE_ID, DUE_DATE, GapLinkType.SOLUTION, SOLUTION_LINK_ID, "Fix");
        assertThatThrownBy(() -> closed.reopen(null, true)).isInstanceOf(NullPointerException.class);
        assertThat(closed.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(closed.isReopened()).isFalse();
        assertThat(closed.getLinkId()).isEqualTo(SOLUTION_LINK_ID);
        assertThat(closed.getPreviousLinkId()).isNull();
        assertThat(closed.getDueDate()).isEqualTo(DUE_DATE);
    }

    private GapGroupingServiceImpl service(KnowledgeGapProperties properties) {
        return new GapGroupingServiceImpl(
                signals,
                topics,
                grouping,
                properties,
                provider(AccountDirectory.class, accountDirectory),
                provider(GapPorts.class, gapPorts),
                events,
                provider(Clock.class, Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    private void stubJoiningSignal(UUID signalId, UUID topicId, Instant occurredAt) {
        when(signals.findById(signalId)).thenReturn(Optional.of(signal(signalId, occurredAt)));
        when(grouping.findNearestTopic(signalId)).thenReturn(Optional.of(nearestTopic(topicId, 0.9)));
        when(grouping.assignSignalToTopic(signalId, topicId)).thenReturn(1);
        when(grouping.updateTopicAfterJoin(topicId, occurredAt)).thenReturn(1);
    }

    private void assertNoSensitiveLogs() {
        assertThat(appender.list).noneSatisfy(event -> assertThat(event.getFormattedMessage())
                .containsAnyOf(SECRET_TITLE, ASSIGNEE_EMAIL));
    }

    private static KnowledgeGapSignal signal(UUID signalId, Instant occurredAt) {
        KnowledgeGapSignal signal = BeanUtils.instantiateClass(KnowledgeGapSignal.class);
        ReflectionTestUtils.setField(signal, "id", signalId);
        ReflectionTestUtils.setField(signal, "topicId", null);
        ReflectionTestUtils.setField(signal, "text", SECRET_TITLE);
        ReflectionTestUtils.setField(signal, "occurredAt", occurredAt);
        return signal;
    }

    private static KnowledgeGapTopic openTopic(
            UUID id, UUID departmentId, String title, UUID assigneeId, LocalDate dueDate) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", id);
        ReflectionTestUtils.setField(topic, "departmentId", departmentId);
        ReflectionTestUtils.setField(topic, "title", title);
        ReflectionTestUtils.setField(topic, "status", GapStatus.OPEN);
        ReflectionTestUtils.setField(topic, "signalCount", 2);
        ReflectionTestUtils.setField(topic, "lastSignalAt", CLOSED_AT);
        ReflectionTestUtils.setField(topic, "assigneeId", assigneeId);
        ReflectionTestUtils.setField(topic, "dueDate", dueDate);
        ReflectionTestUtils.setField(topic, "assignedBy", assigneeId != null ? ASSIGNER_ID : null);
        ReflectionTestUtils.setField(topic, "assignedAt", assigneeId != null ? ASSIGNED_AT : null);
        ReflectionTestUtils.setField(topic, "createdAt", CREATED_AT);
        return topic;
    }

    private static KnowledgeGapTopic closedTopic(
            UUID id,
            UUID departmentId,
            String title,
            UUID assigneeId,
            LocalDate dueDate,
            GapLinkType linkType,
            UUID linkId,
            String linkTitle) {
        KnowledgeGapTopic topic = openTopic(id, departmentId, title, assigneeId, dueDate);
        ReflectionTestUtils.setField(topic, "status", GapStatus.CLOSED);
        ReflectionTestUtils.setField(topic, "closedAt", CLOSED_AT);
        ReflectionTestUtils.setField(topic, "closedBy", CLOSER_ID);
        ReflectionTestUtils.setField(topic, "linkType", linkType);
        ReflectionTestUtils.setField(topic, "linkId", linkId);
        ReflectionTestUtils.setField(topic, "linkTitle", linkTitle);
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
