package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.identity.repository.JiraUserSyncRepository.AccountState;
import vn.tsolve.identity.repository.ProjectHandoverRepository;
import vn.tsolve.identity.repository.ProjectHandoverRepository.WaitingHandover;
import vn.tsolve.identity.signin.IdentityClock;

class ProjectHandoverServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final UUID RUN_ID = UUID.randomUUID();
    private static final UUID PROJECT_ADDED = UUID.randomUUID();
    private static final UUID PROJECT_EXISTING = UUID.randomUUID();
    private static final UUID PROJECT_EMPTY = UUID.randomUUID();

    private ProjectHandoverRepository repository;
    private ApplicationEventPublisher events;
    private PlatformTransactionManager transactions;
    private ProjectHandoverServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(ProjectHandoverRepository.class);
        events = mock(ApplicationEventPublisher.class);
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(ignored -> new SimpleTransactionStatus());
        service = new ProjectHandoverServiceImpl(
                repository, events, new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)), transactions);
    }

    private static AccountState account(
            UUID id, String email, String fullName, AccountStatus status, Map<UUID, String> memberships) {
        return new AccountState(
                id,
                email,
                fullName,
                AccountSource.JIRA,
                status,
                null,
                null,
                false,
                null,
                Set.of(Role.EMPLOYEE),
                memberships);
    }

    @Test
    void stagesRemovedAndDeactivatedManagersMarksReadyWithFallbackNamesAndDeliversAfterCommit() {
        UUID deactivatedPm = UUID.randomUUID();
        UUID demotedPm = UUID.randomUUID();
        UUID stayedPm = UUID.randomUUID();
        UUID newPmBlankName = UUID.randomUUID();
        UUID newPmNullName = UUID.randomUUID();
        UUID alreadyInactivePm = UUID.randomUUID();

        List<AccountState> before = List.of(
                account(
                        deactivatedPm,
                        "old@acme.test",
                        "Old Manager",
                        AccountStatus.ACTIVE,
                        Map.of(PROJECT_ADDED, "PROJECT_MANAGER", PROJECT_EMPTY, "MEMBER")),
                account(
                        demotedPm,
                        "demoted@acme.test",
                        null,
                        AccountStatus.ACTIVE,
                        Map.of(PROJECT_EXISTING, "PROJECT_MANAGER")),
                account(
                        stayedPm,
                        "stayed@acme.test",
                        "Stayed Manager",
                        AccountStatus.ACTIVE,
                        Map.of(PROJECT_EXISTING, "PROJECT_MANAGER", PROJECT_ADDED, "PROJECT_MANAGER")),
                account(newPmBlankName, "blank@acme.test", "   ", AccountStatus.ACTIVE, Map.of()),
                account(newPmNullName, "null@acme.test", null, AccountStatus.ACTIVE, Map.of()),
                account(
                        alreadyInactivePm,
                        "inactive@acme.test",
                        "Inactive",
                        AccountStatus.DEACTIVATED,
                        Map.of(PROJECT_EMPTY, "PROJECT_MANAGER")));

        List<AccountState> after = List.of(
                account(
                        deactivatedPm,
                        "old@acme.test",
                        "Old Manager",
                        AccountStatus.DEACTIVATED,
                        Map.of(PROJECT_ADDED, "PROJECT_MANAGER")),
                account(demotedPm, "demoted@acme.test", null, AccountStatus.ACTIVE, Map.of(PROJECT_EXISTING, "MEMBER")),
                account(
                        stayedPm,
                        "stayed@acme.test",
                        "Stayed Manager",
                        AccountStatus.ACTIVE,
                        Map.of(PROJECT_EXISTING, "PROJECT_MANAGER", PROJECT_ADDED, "PROJECT_MANAGER")),
                account(
                        newPmBlankName,
                        "blank@acme.test",
                        "   ",
                        AccountStatus.ACTIVE,
                        Map.of(PROJECT_ADDED, "PROJECT_MANAGER")),
                account(
                        newPmNullName,
                        "null@acme.test",
                        null,
                        AccountStatus.ACTIVE,
                        Map.of(PROJECT_ADDED, "PROJECT_MANAGER")),
                account(
                        alreadyInactivePm,
                        "inactive@acme.test",
                        "Inactive",
                        AccountStatus.DEACTIVATED,
                        Map.of(PROJECT_EMPTY, "PROJECT_MANAGER")));

        WaitingHandover waitingEmpty =
                new WaitingHandover(UUID.randomUUID(), PROJECT_EMPTY, alreadyInactivePm, "EMP", "Ops");
        WaitingHandover waitingAdded =
                new WaitingHandover(UUID.randomUUID(), PROJECT_ADDED, deactivatedPm, "ADD", "Support");
        WaitingHandover waitingExisting =
                new WaitingHandover(UUID.randomUUID(), PROJECT_EXISTING, demotedPm, "EX", "Support");
        when(repository.findWaiting()).thenReturn(List.of(waitingEmpty, waitingAdded, waitingExisting));

        UUID readyOk = UUID.randomUUID();
        UUID readyGone = UUID.randomUUID();
        UUID readyFails = UUID.randomUUID();
        when(repository.readyIds()).thenReturn(List.of(readyOk, readyGone, readyFails));

        ProjectHandedOver okEvent = new ProjectHandedOver(
                PROJECT_ADDED,
                deactivatedPm,
                Set.of(newPmBlankName, newPmNullName),
                NOW,
                "ADD",
                "Support",
                "Handed over",
                RUN_ID + ":" + deactivatedPm);
        ProjectHandedOver failingEvent = new ProjectHandedOver(
                PROJECT_EXISTING,
                demotedPm,
                Set.of(stayedPm),
                NOW,
                "EX",
                "Support",
                "Handed over",
                RUN_ID + ":" + demotedPm);
        when(repository.lockReady(readyOk)).thenReturn(Optional.of(okEvent));
        when(repository.lockReady(readyGone)).thenReturn(Optional.empty());
        when(repository.lockReady(readyFails)).thenReturn(Optional.of(failingEvent));
        doThrow(new IllegalStateException("listener failed")).when(events).publishEvent(failingEvent);

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.stage(RUN_ID, before, after);

            verify(repository).add(PROJECT_ADDED, deactivatedPm, RUN_ID);
            verify(repository).add(PROJECT_EXISTING, demotedPm, RUN_ID);
            verify(repository, never()).add(eq(PROJECT_EMPTY), any(), any());
            verify(repository, never()).add(eq(PROJECT_EXISTING), eq(stayedPm), any());

            verify(repository, never()).markReady(eq(waitingEmpty), any(), any(), any());
            verify(repository)
                    .markReady(
                            waitingAdded,
                            Set.of(newPmBlankName, newPmNullName),
                            "Handed over from Old Manager to blank@acme.test, null@acme.test",
                            NOW);
            verify(repository)
                    .markReady(
                            waitingExisting,
                            Set.of(stayedPm),
                            "Handed over from demoted@acme.test to Stayed Manager",
                            NOW);

            List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
            assertThat(syncs).hasSize(1);
            syncs.getFirst().afterCommit();

            verify(events).publishEvent(okEvent);
            verify(repository).remove(readyOk);
            verify(repository, never()).remove(readyGone);
            verify(events).publishEvent(failingEvent);
            verify(repository, never()).remove(readyFails);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void removesWaitingHandoverWhenManagerReturnsAlone_AC_016_7_BUG_667() {
        UUID returning = UUID.randomUUID();
        var waiting = new WaitingHandover(UUID.randomUUID(), PROJECT_EMPTY, returning, "EMP", "Ops");
        when(repository.findWaiting()).thenReturn(List.of(waiting));
        var before = account(returning, "a@acme.test", "A", AccountStatus.ACTIVE, Map.of());
        var after =
                account(returning, "a@acme.test", "A", AccountStatus.ACTIVE, Map.of(PROJECT_EMPTY, "PROJECT_MANAGER"));

        service.stage(RUN_ID, List.of(before), List.of(after));

        verify(repository).remove(waiting.id());
        verify(repository, never()).markReady(any(), any(), any(), any());
        verifyNoInteractions(events);
    }

    @Test
    void removesOnlyReturningManagersHandoverWhenAnotherManagerJoins_AC_016_7_AC_016_3_BUG_667() {
        UUID returning = UUID.randomUUID();
        UUID joining = UUID.randomUUID();
        UUID removed = UUID.randomUUID();
        var cancelled = new WaitingHandover(UUID.randomUUID(), PROJECT_EMPTY, returning, "EMP", "Ops");
        var pending = new WaitingHandover(UUID.randomUUID(), PROJECT_EMPTY, removed, "EMP", "Ops");
        when(repository.findWaiting()).thenReturn(List.of(cancelled, pending));
        var manager = Map.of(PROJECT_EMPTY, "PROJECT_MANAGER");
        var former = account(removed, "c@acme.test", "C", AccountStatus.ACTIVE, Map.of());
        var before = List.of(account(returning, "a@acme.test", "A", AccountStatus.ACTIVE, Map.of()), former);
        var after = List.of(
                account(returning, "a@acme.test", "A", AccountStatus.ACTIVE, manager),
                account(joining, "b@acme.test", "B", AccountStatus.ACTIVE, manager),
                former);

        service.stage(RUN_ID, before, after);

        verify(repository).remove(cancelled.id());
        verify(repository, never()).markReady(eq(cancelled), any(), any(), any());
        verify(repository, never()).remove(pending.id());
        verify(repository).markReady(pending, Set.of(returning, joining), "Handed over from C to A, B", NOW);
    }

    @Test
    void registersNoSynchronizationWhenNoHandoversAreReady() {
        when(repository.findWaiting()).thenReturn(List.of());
        when(repository.readyIds()).thenReturn(List.of());

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.stage(RUN_ID, List.of(), List.of());

            assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
            verifyNoInteractions(events);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
