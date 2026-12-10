package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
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
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapHandoverService;

class GapHandoverServiceImplTest {

    private static final Instant HANDOVER_TIME = Instant.parse("2026-12-10T08:00:00Z");
    private static final Instant CLOCK_NOW = Instant.parse("2026-12-10T08:00:05Z");
    private static final LocalDate DUE_DATE_1 = LocalDate.of(2026, 12, 20);
    private static final LocalDate DUE_DATE_PAST = LocalDate.of(2026, 12, 1);

    private static final UUID PROJECT_A = UUID.fromString("14000000-0000-0000-0000-000000000001");
    private static final UUID PROJECT_A2 = UUID.fromString("14000000-0000-0000-0000-000000000002");
    private static final UUID PROJECT_B = UUID.fromString("14000000-0000-0000-0000-000000000003");
    private static final UUID DEPT_A = UUID.fromString("14000000-0000-0000-0001-000000000001");
    private static final UUID DEPT_B = UUID.fromString("14000000-0000-0000-0001-000000000002");
    private static final UUID PREVIOUS_PM = UUID.fromString("14000000-0000-0000-0002-000000000001");
    private static final UUID RECIPIENT_LOW = UUID.fromString("14000000-0000-0000-0002-000000000010");
    private static final UUID RECIPIENT_MID = UUID.fromString("14000000-0000-0000-0002-000000000020");
    private static final UUID RECIPIENT_HIGH = UUID.fromString("14000000-0000-0000-0002-000000000030");
    private static final UUID TOPIC_1 = UUID.fromString("14000000-0000-0000-0003-000000000001");
    private static final UUID TOPIC_2 = UUID.fromString("14000000-0000-0000-0003-000000000002");

    private KnowledgeGapTopicRepository topics;
    private ProjectMembershipLookup membershipLookup;
    private AccountDirectory accountDirectory;
    private ApplicationEventPublisher events;
    private GapHandoverServiceImpl service;

    private Logger serviceLogger;
    private ListAppender<ILoggingEvent> serviceAppender;
    private Logger listenerLogger;
    private ListAppender<ILoggingEvent> listenerAppender;

    @BeforeEach
    void setUp() {
        topics = mock(KnowledgeGapTopicRepository.class);
        membershipLookup = mock(ProjectMembershipLookup.class);
        accountDirectory = mock(AccountDirectory.class);
        events = mock(ApplicationEventPublisher.class);
        service = new GapHandoverServiceImpl(
                topics,
                membershipLookup,
                accountDirectory,
                events,
                provider(Clock.class, Clock.fixed(CLOCK_NOW, ZoneOffset.UTC)));

        serviceLogger = (Logger) LoggerFactory.getLogger(GapHandoverServiceImpl.class);
        serviceAppender = new ListAppender<>();
        serviceAppender.start();
        serviceLogger.addAppender(serviceAppender);

        listenerLogger = (Logger) LoggerFactory.getLogger(GapHandoverListener.class);
        listenerAppender = new ListAppender<>();
        listenerAppender.start();
        listenerLogger.addAppender(listenerAppender);
    }

    @AfterEach
    void tearDown() {
        serviceLogger.detachAppender(serviceAppender);
        serviceAppender.stop();
        listenerLogger.detachAppender(listenerAppender);
        listenerAppender.stop();
    }

    @Test
    void choosesRecipientFirstByFullNameAndDepartmentFromRecipientProjects_AC_008_1() {
        Set<UUID> recipients = Set.of(RECIPIENT_LOW, RECIPIENT_MID, RECIPIENT_HIGH);
        when(accountDirectory.findByIds(recipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "a-bob@example.test", "Bob Tran", true),
                        RECIPIENT_MID,
                        new DirectoryAccount(RECIPIENT_MID, "z-alice@example.test", "alice nguyen", true),
                        RECIPIENT_HIGH,
                        new DirectoryAccount(RECIPIENT_HIGH, "c-charlie@example.test", "Charlie Le", true)));
        when(membershipLookup.findProjects(RECIPIENT_MID))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));
        when(membershipLookup.findProjects(PREVIOUS_PM)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_1, DEPT_A, "VPN reconnect fails", PREVIOUS_PM, DUE_DATE_1);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(topic));

        service.handOver(handoverEvent(recipients));

        assertThat(topic.getAssigneeId()).isEqualTo(RECIPIENT_MID);
        assertThat(topic.getDueDate()).isEqualTo(DUE_DATE_1);
        assertThat(topic.getAssignedBy()).isNull();
        assertThat(topic.getAssignedAt()).isEqualTo(HANDOVER_TIME);
        verify(topics).save(topic);

        ArgumentCaptor<KnowledgeGapAssignedEvent> captor = ArgumentCaptor.forClass(KnowledgeGapAssignedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue())
                .isEqualTo(new KnowledgeGapAssignedEvent(
                        TOPIC_1,
                        RECIPIENT_MID,
                        "VPN reconnect fails",
                        "IT Support",
                        DUE_DATE_1,
                        "handover:" + PREVIOUS_PM + ":" + HANDOVER_TIME));
        assertThat(serviceAppender.list).isEmpty();
    }

    @Test
    void fallsBackToEmailWhenFullNameBlankAndBreaksTiesById_AC_008_1() {
        // Blank full name falls back to email and sorts before "Bob Tran".
        Set<UUID> emailFallbackRecipients = Set.of(RECIPIENT_LOW, RECIPIENT_HIGH);
        when(accountDirectory.findByIds(emailFallbackRecipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "bob@example.test", "Bob Tran", true),
                        RECIPIENT_HIGH,
                        new DirectoryAccount(RECIPIENT_HIGH, "amy@example.test", "   ", true)));
        when(membershipLookup.findProjects(RECIPIENT_HIGH))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));
        when(membershipLookup.findProjects(PREVIOUS_PM)).thenReturn(List.of());

        KnowledgeGapTopic topic1 = openTopic(TOPIC_1, DEPT_A, "Email fallback topic", PREVIOUS_PM, DUE_DATE_1);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(topic1));

        service.handOver(handoverEvent(emailFallbackRecipients));
        assertThat(topic1.getAssigneeId()).isEqualTo(RECIPIENT_HIGH);

        // Equal full names break tie by id ascending (RECIPIENT_LOW < RECIPIENT_HIGH).
        Set<UUID> sameNameRecipients = Set.of(RECIPIENT_HIGH, RECIPIENT_LOW);
        when(accountDirectory.findByIds(sameNameRecipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "z@example.test", "Same Name", true),
                        RECIPIENT_HIGH,
                        new DirectoryAccount(RECIPIENT_HIGH, "a@example.test", "Same Name", true)));
        when(membershipLookup.findProjects(RECIPIENT_LOW))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic2 = openTopic(TOPIC_2, DEPT_A, "Tie break topic", PREVIOUS_PM, DUE_DATE_1);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(topic2));

        service.handOver(handoverEvent(sameNameRecipients));
        assertThat(topic2.getAssigneeId()).isEqualTo(RECIPIENT_LOW);

        // Recipient missing from AccountDirectory sorts after a known recipient.
        Set<UUID> missingDirectoryRecipients = Set.of(RECIPIENT_LOW, RECIPIENT_MID);
        when(accountDirectory.findByIds(missingDirectoryRecipients))
                .thenReturn(
                        Map.of(RECIPIENT_MID, new DirectoryAccount(RECIPIENT_MID, "zoe@example.test", "Zoe", true)));
        when(membershipLookup.findProjects(RECIPIENT_MID))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic3 = openTopic(TOPIC_1, DEPT_A, "Missing directory entry", PREVIOUS_PM, DUE_DATE_1);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(topic3));

        service.handOver(handoverEvent(missingDirectoryRecipients));
        assertThat(topic3.getAssigneeId()).isEqualTo(RECIPIENT_MID);
    }

    @Test
    void movesOpenTopicsKeepingDueDatesAndPublishesHandoverEvents_AC_008_2() {
        Set<UUID> recipients = Set.of(RECIPIENT_LOW);
        when(accountDirectory.findByIds(recipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "alice@example.test", "Alice Nguyen", true)));
        when(membershipLookup.findProjects(RECIPIENT_LOW))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));
        // Managing a project in DEPT_B and being a non-PM MEMBER in DEPT_A must NOT block the handover.
        when(membershipLookup.findProjects(PREVIOUS_PM))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_B, "OPS", DEPT_B, "Operations", ProjectRole.PROJECT_MANAGER),
                        new ProjectMembership(PROJECT_A2, "SUP2", DEPT_A, "IT Support", ProjectRole.MEMBER)));

        KnowledgeGapTopic overdueTopic = openTopic(TOPIC_1, DEPT_A, "Overdue gap", PREVIOUS_PM, DUE_DATE_PAST);
        KnowledgeGapTopic noDueDateTopic =
                openTopic(TOPIC_2, DEPT_A, "Reopened gap without due date", PREVIOUS_PM, null);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(overdueTopic, noDueDateTopic));

        service.handOver(handoverEvent(recipients));

        assertThat(overdueTopic.getAssigneeId()).isEqualTo(RECIPIENT_LOW);
        assertThat(overdueTopic.getDueDate()).isEqualTo(DUE_DATE_PAST);
        assertThat(noDueDateTopic.getAssigneeId()).isEqualTo(RECIPIENT_LOW);
        assertThat(noDueDateTopic.getDueDate()).isNull();
        verify(topics).save(overdueTopic);
        verify(topics).save(noDueDateTopic);

        ArgumentCaptor<KnowledgeGapAssignedEvent> captor = ArgumentCaptor.forClass(KnowledgeGapAssignedEvent.class);
        verify(events, times(2)).publishEvent(captor.capture());
        String expectedKey = "handover:" + PREVIOUS_PM + ":" + HANDOVER_TIME;
        assertThat(captor.getAllValues())
                .containsExactly(
                        new KnowledgeGapAssignedEvent(
                                TOPIC_1, RECIPIENT_LOW, "Overdue gap", "IT Support", DUE_DATE_PAST, expectedKey),
                        new KnowledgeGapAssignedEvent(
                                TOPIC_2,
                                RECIPIENT_LOW,
                                "Reopened gap without due date",
                                "IT Support",
                                null,
                                expectedKey));
        assertThat(serviceAppender.list).isEmpty();
    }

    @Test
    void movesNoTopicWhenPreviousPmStillManagesAnotherProjectOfDepartment_Edge31_AC_008_3() {
        Set<UUID> recipients = Set.of(RECIPIENT_LOW);
        when(accountDirectory.findByIds(recipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "alice@example.test", "Alice Nguyen", true)));
        when(membershipLookup.findProjects(RECIPIENT_LOW))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));
        when(membershipLookup.findProjects(PREVIOUS_PM))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A2, "SUP2", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        service.handOver(handoverEvent(recipients));

        verifyNoInteractions(topics, events);
        assertThat(serviceAppender.list).isEmpty();
    }

    @Test
    void logsSingleWarnWithOnlyProjectIdWhenEventHasNoRecipient_AC_008_4() {
        service.handOver(handoverEvent(Set.of()));

        verifyNoInteractions(accountDirectory, membershipLookup, topics, events);
        assertThat(serviceAppender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
            assertThat(logEvent.getFormattedMessage())
                    .contains(PROJECT_A.toString())
                    .doesNotContain("SUP")
                    .doesNotContain("IT Support")
                    .doesNotContain("handover text secret")
                    .doesNotContain(PREVIOUS_PM.toString());
            assertThat(logEvent.getThrowableProxy()).isNull();
        });
    }

    @Test
    void logsSingleWarnWithOnlyProjectIdWhenProjectDepartmentCannotBeFound_AC_008_4() {
        Set<UUID> recipients = Set.of(RECIPIENT_LOW);
        when(accountDirectory.findByIds(recipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "alice@example.test", "Alice Nguyen", true)));
        when(membershipLookup.findProjects(RECIPIENT_LOW))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_B, "OPS", DEPT_B, "Operations", ProjectRole.PROJECT_MANAGER)));

        service.handOver(handoverEvent(recipients));

        verifyNoInteractions(topics, events);
        assertThat(serviceAppender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
            assertThat(logEvent.getFormattedMessage())
                    .contains(PROJECT_A.toString())
                    .doesNotContain("SUP")
                    .doesNotContain("IT Support")
                    .doesNotContain("Alice Nguyen")
                    .doesNotContain("alice@example.test")
                    .doesNotContain("handover text secret")
                    .doesNotContain(PREVIOUS_PM.toString())
                    .doesNotContain(RECIPIENT_LOW.toString());
            assertThat(logEvent.getThrowableProxy()).isNull();
        });
    }

    @Test
    void listenerLogsSingleErrorWithOnlyProjectIdAndDoesNotThrowOnFailure_AC_008_6() {
        GapHandoverService delegate = mock(GapHandoverService.class);
        ProjectHandedOver event = handoverEvent(Set.of(RECIPIENT_LOW));
        doThrow(new DataAccessResourceFailureException(
                        "Failed handover for 'Payroll VPN secret' alice@example.test SUP"))
                .when(delegate)
                .handOver(event);

        GapHandoverListener listener = new GapHandoverListener(delegate);

        assertThatCode(() -> listener.on(event)).doesNotThrowAnyException();

        verify(delegate).handOver(event);
        assertThat(listenerAppender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.ERROR);
            assertThat(logEvent.getFormattedMessage())
                    .contains(PROJECT_A.toString())
                    .doesNotContain("DataAccessResourceFailureException")
                    .doesNotContain("Payroll VPN secret")
                    .doesNotContain("alice@example.test")
                    .doesNotContain("SUP")
                    .doesNotContain("IT Support")
                    .doesNotContain("handover text secret")
                    .doesNotContain(PREVIOUS_PM.toString())
                    .doesNotContain(RECIPIENT_LOW.toString());
            assertThat(logEvent.getThrowableProxy()).isNull();
        });
    }

    private static ProjectHandedOver handoverEvent(Set<UUID> recipients) {
        return new ProjectHandedOver(
                PROJECT_A,
                PREVIOUS_PM,
                recipients,
                HANDOVER_TIME,
                "SUP",
                "IT Support",
                "handover text secret",
                "run-1:" + PREVIOUS_PM);
    }

    private static KnowledgeGapTopic openTopic(
            UUID id, UUID departmentId, String title, UUID assigneeId, LocalDate dueDate) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", id);
        ReflectionTestUtils.setField(topic, "departmentId", departmentId);
        ReflectionTestUtils.setField(topic, "title", title);
        ReflectionTestUtils.setField(topic, "status", GapStatus.OPEN);
        ReflectionTestUtils.setField(topic, "signalCount", 2);
        ReflectionTestUtils.setField(topic, "lastSignalAt", HANDOVER_TIME.minusSeconds(3600));
        ReflectionTestUtils.setField(topic, "assigneeId", assigneeId);
        ReflectionTestUtils.setField(topic, "dueDate", dueDate);
        ReflectionTestUtils.setField(topic, "assignedBy", PREVIOUS_PM);
        ReflectionTestUtils.setField(topic, "assignedAt", HANDOVER_TIME.minusSeconds(7200));
        ReflectionTestUtils.setField(topic, "createdAt", HANDOVER_TIME.minusSeconds(86400));
        return topic;
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
