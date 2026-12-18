package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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

    private static final ProjectMembership PM_OF_A_IN_DEPT_A =
            new ProjectMembership(PROJECT_A, "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER);

    private KnowledgeGapTopicRepository topics;
    private ProjectMembershipLookup membershipLookup;
    private AccountDirectory accountDirectory;
    private ApplicationEventPublisher events;
    private GapHandoverServiceImpl service;

    private Logger serviceLogger;
    private ListAppender<ILoggingEvent> serviceAppender;
    private Logger listenerLogger;
    private ListAppender<ILoggingEvent> listenerAppender;

    /** A hand-over that moves the previous PM's open topics. */
    record MoveCase(
            Set<UUID> recipients,
            Map<UUID, DirectoryAccount> accounts,
            Map<UUID, List<ProjectMembership>> recipientMemberships,
            List<ProjectMembership> previousMemberships,
            Instant eventTime,
            String eventDepartmentName,
            UUID expectedAssignee,
            Instant expectedMovedAt,
            String expectedDepartmentName) {}

    /** Hand-overs that end without moving anything and without a log line. */
    enum Silent {
        NO_EVENT,
        NO_PREVIOUS_ACCOUNT,
        PREVIOUS_ACCOUNT_IS_THE_NEW_ASSIGNEE,
        PREVIOUS_PM_STILL_MANAGES_ANOTHER_PROJECT_OF_THE_DEPARTMENT,
        NO_OPEN_TOPICS
    }

    /** Hand-overs skipped with a single warning. */
    enum Warned {
        NO_RECIPIENT,
        NO_PROJECT_ID,
        PROJECT_NOT_IN_ANY_RECIPIENT_MEMBERSHIP,
        PROJECT_MEMBERSHIP_WITHOUT_DEPARTMENT,
        RECIPIENT_MEMBERSHIPS_UNAVAILABLE
    }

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

    @ParameterizedTest
    @MethodSource("recipientOrderings")
    void choosesRecipientFirstByFullNameThenEmailThenIdAndDepartmentFromRecipientProjects_AC_008_1(
            Set<UUID> recipients, Map<UUID, DirectoryAccount> accounts, UUID expectedAssignee) {
        when(accountDirectory.findByIds(recipients)).thenReturn(accounts);
        for (UUID recipient : recipients) {
            when(membershipLookup.findProjects(recipient)).thenReturn(List.of(PM_OF_A_IN_DEPT_A));
        }
        when(membershipLookup.findProjects(PREVIOUS_PM)).thenReturn(List.of());
        KnowledgeGapTopic topic = openTopic(TOPIC_1, DEPT_A, "VPN reconnect fails", PREVIOUS_PM, DUE_DATE_1);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(topic));

        service.handOver(handoverEvent(PROJECT_A, PREVIOUS_PM, recipients, HANDOVER_TIME, "IT Support"));

        assertThat(topic.getAssigneeId()).isEqualTo(expectedAssignee);
        assertThat(serviceAppender.list).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("moveCases")
    void movesOpenTopicsKeepingDueDatesAndPublishesHandoverEvents_AC_008_2_AC_008_3(MoveCase scenario) {
        when(accountDirectory.findByIds(scenario.recipients())).thenReturn(scenario.accounts());
        for (UUID recipient : scenario.recipients()) {
            when(membershipLookup.findProjects(recipient))
                    .thenReturn(scenario.recipientMemberships().get(recipient));
        }
        when(membershipLookup.findProjects(PREVIOUS_PM)).thenReturn(scenario.previousMemberships());
        KnowledgeGapTopic overdueTopic = openTopic(TOPIC_1, DEPT_A, "Overdue gap", PREVIOUS_PM, DUE_DATE_PAST);
        KnowledgeGapTopic noDueDateTopic =
                openTopic(TOPIC_2, DEPT_A, "Reopened gap without due date", PREVIOUS_PM, null);
        when(topics.findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN))
                .thenReturn(List.of(overdueTopic, noDueDateTopic));

        service.handOver(handoverEvent(
                PROJECT_A, PREVIOUS_PM, scenario.recipients(), scenario.eventTime(), scenario.eventDepartmentName()));

        assertThat(overdueTopic.getAssigneeId()).isEqualTo(scenario.expectedAssignee());
        assertThat(overdueTopic.getDueDate()).isEqualTo(DUE_DATE_PAST);
        assertThat(noDueDateTopic.getAssigneeId()).isEqualTo(scenario.expectedAssignee());
        assertThat(noDueDateTopic.getDueDate()).isNull();
        assertThat(overdueTopic.getAssignedBy()).isNull();
        assertThat(overdueTopic.getAssignedAt()).isEqualTo(scenario.expectedMovedAt());
        verify(topics).save(overdueTopic);
        verify(topics).save(noDueDateTopic);

        ArgumentCaptor<KnowledgeGapAssignedEvent> captor = ArgumentCaptor.forClass(KnowledgeGapAssignedEvent.class);
        verify(events, times(2)).publishEvent(captor.capture());
        String expectedKey = "handover:" + PREVIOUS_PM + ":" + scenario.expectedMovedAt();
        assertThat(captor.getAllValues())
                .containsExactly(
                        new KnowledgeGapAssignedEvent(
                                TOPIC_1,
                                scenario.expectedAssignee(),
                                "Overdue gap",
                                scenario.expectedDepartmentName(),
                                DUE_DATE_PAST,
                                expectedKey),
                        new KnowledgeGapAssignedEvent(
                                TOPIC_2,
                                scenario.expectedAssignee(),
                                "Reopened gap without due date",
                                scenario.expectedDepartmentName(),
                                null,
                                expectedKey));
        assertThat(captor.getAllValues().getFirst().toString())
                .contains(TOPIC_1.toString(), expectedKey)
                .doesNotContain("Overdue gap");
        assertThat(serviceAppender.list).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Silent.class)
    void movesNothingAndLogsNothingWhenThereIsNoTopicToMove_Edge31_AC_008_2_AC_008_3(Silent scenario) {
        Set<UUID> recipients = Set.of(RECIPIENT_LOW);
        when(accountDirectory.findByIds(recipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "alice@example.test", "Alice Nguyen", true)));
        when(membershipLookup.findProjects(RECIPIENT_LOW)).thenReturn(List.of(PM_OF_A_IN_DEPT_A));
        when(membershipLookup.findProjects(PREVIOUS_PM))
                .thenReturn(List.of(
                        new ProjectMembership(PROJECT_A2, "SUP2", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));
        ProjectHandedOver event =
                switch (scenario) {
                    case NO_EVENT -> null;
                    case NO_PREVIOUS_ACCOUNT -> handoverEvent(PROJECT_A, null, recipients, HANDOVER_TIME, "IT Support");
                    case PREVIOUS_ACCOUNT_IS_THE_NEW_ASSIGNEE ->
                        handoverEvent(PROJECT_A, RECIPIENT_LOW, recipients, HANDOVER_TIME, "IT Support");
                    default -> handoverEvent(PROJECT_A, PREVIOUS_PM, recipients, HANDOVER_TIME, "IT Support");
                };
        if (scenario == Silent.NO_OPEN_TOPICS) {
            when(membershipLookup.findProjects(PREVIOUS_PM)).thenReturn(List.of());
        }

        service.handOver(event);

        verify(topics, never()).save(any());
        verifyNoInteractions(events);
        if (scenario != Silent.NO_OPEN_TOPICS) {
            verifyNoInteractions(topics);
        } else {
            verify(topics).findByDepartmentIdAndAssigneeIdAndStatusForUpdate(DEPT_A, PREVIOUS_PM, GapStatus.OPEN);
        }
        assertThat(serviceAppender.list).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Warned.class)
    void logsSingleWarnWithOnlyProjectIdAndMovesNothingWhenHandOverCannotBePlaced_AC_008_4(Warned scenario) {
        Set<UUID> recipients = scenario == Warned.NO_RECIPIENT ? Set.of() : Set.of(RECIPIENT_LOW);
        UUID projectId = scenario == Warned.NO_PROJECT_ID ? null : PROJECT_A;
        when(accountDirectory.findByIds(recipients))
                .thenReturn(Map.of(
                        RECIPIENT_LOW,
                        new DirectoryAccount(RECIPIENT_LOW, "alice@example.test", "Alice Nguyen", true)));
        switch (scenario) {
            case PROJECT_NOT_IN_ANY_RECIPIENT_MEMBERSHIP ->
                when(membershipLookup.findProjects(RECIPIENT_LOW))
                        .thenReturn(List.of(new ProjectMembership(
                                PROJECT_B, "OPS", DEPT_B, "Operations", ProjectRole.PROJECT_MANAGER)));
            case PROJECT_MEMBERSHIP_WITHOUT_DEPARTMENT ->
                when(membershipLookup.findProjects(RECIPIENT_LOW))
                        .thenReturn(List.of(
                                new ProjectMembership(PROJECT_A, "SUP", null, null, ProjectRole.PROJECT_MANAGER)));
            case RECIPIENT_MEMBERSHIPS_UNAVAILABLE ->
                when(membershipLookup.findProjects(RECIPIENT_LOW)).thenReturn(null);
            default -> {}
        }

        service.handOver(handoverEvent(projectId, PREVIOUS_PM, recipients, HANDOVER_TIME, "IT Support"));

        verifyNoInteractions(topics, events);
        if (scenario == Warned.NO_RECIPIENT || scenario == Warned.NO_PROJECT_ID) {
            verifyNoInteractions(membershipLookup);
        }
        if (scenario == Warned.NO_RECIPIENT) {
            verifyNoInteractions(accountDirectory);
        }
        assertThat(serviceAppender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
            assertThat(logEvent.getFormattedMessage())
                    .contains(String.valueOf(projectId))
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
    void listenerIgnoresNullEventDelegatesOtherwiseAndLogsSingleErrorWithOnlyProjectIdOnFailure_AC_008_6() {
        GapHandoverService delegate = mock(GapHandoverService.class);
        GapHandoverListener listener = new GapHandoverListener(delegate);
        ProjectHandedOver event =
                handoverEvent(PROJECT_A, PREVIOUS_PM, Set.of(RECIPIENT_LOW), HANDOVER_TIME, "IT Support");

        listener.on(null);
        verifyNoInteractions(delegate);
        assertThat(listenerAppender.list).isEmpty();

        listener.on(event);
        verify(delegate).handOver(event);
        assertThat(listenerAppender.list).isEmpty();

        doThrow(new DataAccessResourceFailureException(
                        "Failed handover for 'Payroll VPN secret' alice@example.test SUP"))
                .when(delegate)
                .handOver(event);

        assertThatCode(() -> listener.on(event)).doesNotThrowAnyException();

        verify(delegate, times(2)).handOver(event);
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

    private static Stream<Arguments> recipientOrderings() {
        DirectoryAccount bob = new DirectoryAccount(RECIPIENT_LOW, "a-bob@example.test", "Bob Tran", true);
        return Stream.of(
                Arguments.of(
                        Named.of("full name ignoring case", Set.of(RECIPIENT_LOW, RECIPIENT_MID, RECIPIENT_HIGH)),
                        Map.of(
                                RECIPIENT_LOW,
                                bob,
                                RECIPIENT_MID,
                                new DirectoryAccount(RECIPIENT_MID, "z-alice@example.test", "alice nguyen", true),
                                RECIPIENT_HIGH,
                                new DirectoryAccount(RECIPIENT_HIGH, "c-charlie@example.test", "Charlie Le", true)),
                        RECIPIENT_MID),
                Arguments.of(
                        Named.of("blank full name falls back to email", Set.of(RECIPIENT_LOW, RECIPIENT_HIGH)),
                        Map.of(
                                RECIPIENT_LOW,
                                bob,
                                RECIPIENT_HIGH,
                                new DirectoryAccount(RECIPIENT_HIGH, "amy@example.test", "   ", true)),
                        RECIPIENT_HIGH),
                Arguments.of(
                        Named.of("equal names break the tie by id", Set.of(RECIPIENT_HIGH, RECIPIENT_LOW)),
                        Map.of(
                                RECIPIENT_LOW,
                                new DirectoryAccount(RECIPIENT_LOW, "z@example.test", "Same Name", true),
                                RECIPIENT_HIGH,
                                new DirectoryAccount(RECIPIENT_HIGH, "a@example.test", "Same Name", true)),
                        RECIPIENT_LOW),
                Arguments.of(
                        Named.of(
                                "recipient missing from the directory sorts last",
                                Set.of(RECIPIENT_LOW, RECIPIENT_MID)),
                        Map.of(RECIPIENT_MID, new DirectoryAccount(RECIPIENT_MID, "zoe@example.test", "Zoe", true)),
                        RECIPIENT_MID),
                Arguments.of(
                        Named.of("no name and blank email sorts last", Set.of(RECIPIENT_LOW, RECIPIENT_HIGH)),
                        Map.of(
                                RECIPIENT_LOW,
                                new DirectoryAccount(RECIPIENT_LOW, "  ", null, true),
                                RECIPIENT_HIGH,
                                new DirectoryAccount(RECIPIENT_HIGH, "zed@example.test", "Zed", true)),
                        RECIPIENT_HIGH),
                Arguments.of(
                        Named.of("no name and no email sorts last", Set.of(RECIPIENT_LOW, RECIPIENT_HIGH)),
                        Map.of(
                                RECIPIENT_LOW,
                                new DirectoryAccount(RECIPIENT_LOW, null, null, true),
                                RECIPIENT_HIGH,
                                new DirectoryAccount(RECIPIENT_HIGH, "zed@example.test", "Zed", true)),
                        RECIPIENT_HIGH),
                Arguments.of(
                        Named.of("directory answers nothing, id order", Set.of(RECIPIENT_HIGH, RECIPIENT_LOW)),
                        null,
                        RECIPIENT_LOW));
    }

    private static Stream<Arguments> moveCases() {
        DirectoryAccount alice = new DirectoryAccount(RECIPIENT_LOW, "alice@example.test", "Alice Nguyen", true);
        Map<UUID, List<ProjectMembership>> lowIsPmOfA = Map.of(RECIPIENT_LOW, List.of(PM_OF_A_IN_DEPT_A));
        return Stream.of(
                // Managing a project in DEPT_B and being a non-PM member in DEPT_A must NOT block the hand-over.
                Arguments.of(Named.of(
                        "previous PM only manages another department and is a plain member here",
                        new MoveCase(
                                Set.of(RECIPIENT_LOW),
                                Map.of(RECIPIENT_LOW, alice),
                                lowIsPmOfA,
                                List.of(
                                        new ProjectMembership(
                                                PROJECT_B, "OPS", DEPT_B, "Operations", ProjectRole.PROJECT_MANAGER),
                                        new ProjectMembership(
                                                PROJECT_A2, "SUP2", DEPT_A, "IT Support", ProjectRole.MEMBER)),
                                HANDOVER_TIME,
                                "Event Department",
                                RECIPIENT_LOW,
                                HANDOVER_TIME,
                                "IT Support"))),
                Arguments.of(Named.of(
                        "no event time, unreadable memberships, department named by the event",
                        new MoveCase(
                                Set.of(RECIPIENT_LOW, RECIPIENT_HIGH),
                                null,
                                nullableMemberships(
                                        RECIPIENT_LOW,
                                        null,
                                        RECIPIENT_HIGH,
                                        List.of(new ProjectMembership(
                                                PROJECT_A, "SUP", DEPT_A, "  ", ProjectRole.PROJECT_MANAGER))),
                                null,
                                null,
                                "Event Department",
                                RECIPIENT_LOW,
                                CLOCK_NOW,
                                "Event Department"))),
                Arguments.of(Named.of(
                        "previous PM manages only this project, no department name anywhere",
                        new MoveCase(
                                Set.of(RECIPIENT_LOW),
                                Map.of(RECIPIENT_LOW, alice),
                                Map.of(
                                        RECIPIENT_LOW,
                                        List.of(new ProjectMembership(
                                                PROJECT_A, "SUP", DEPT_A, null, ProjectRole.PROJECT_MANAGER))),
                                List.of(PM_OF_A_IN_DEPT_A),
                                HANDOVER_TIME,
                                "   ",
                                RECIPIENT_LOW,
                                HANDOVER_TIME,
                                null))),
                Arguments.of(Named.of(
                        "no department name on the project or the event",
                        new MoveCase(
                                Set.of(RECIPIENT_LOW),
                                Map.of(RECIPIENT_LOW, alice),
                                Map.of(
                                        RECIPIENT_LOW,
                                        List.of(new ProjectMembership(
                                                PROJECT_A, "SUP", DEPT_A, null, ProjectRole.PROJECT_MANAGER))),
                                List.of(),
                                HANDOVER_TIME,
                                null,
                                RECIPIENT_LOW,
                                HANDOVER_TIME,
                                null))));
    }

    private static Map<UUID, List<ProjectMembership>> nullableMemberships(
            UUID first,
            List<ProjectMembership> firstMemberships,
            UUID second,
            List<ProjectMembership> secondMemberships) {
        Map<UUID, List<ProjectMembership>> memberships = new java.util.HashMap<>();
        memberships.put(first, firstMemberships);
        memberships.put(second, secondMemberships);
        return memberships;
    }

    private static ProjectHandedOver handoverEvent(
            UUID projectId, UUID previousAccountId, Set<UUID> recipients, Instant time, String departmentName) {
        return new ProjectHandedOver(
                projectId,
                previousAccountId,
                recipients,
                time,
                "SUP",
                departmentName,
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
