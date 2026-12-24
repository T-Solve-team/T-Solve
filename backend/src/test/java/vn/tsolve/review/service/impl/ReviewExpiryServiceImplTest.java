package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.review.repository.ReviewExpiryRepository;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class ReviewExpiryServiceImplTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private final ReviewExpiryRepository repository = mock(ReviewExpiryRepository.class);
    private final LocalDate today = LocalDate.of(2026, 11, 9);

    @ParameterizedTest
    @MethodSource("expiryCases")
    void groupsReturnedTicketsByProjectAndLogsWorkspace_AC_014_5(
            StaticListableBeanFactory beans,
            Consumer<Runnable> runner,
            List<UUID> expired,
            Map<UUID, Integer> expectedCounts,
            List<String> expectedLogs) {
        var service = new ReviewExpiryServiceImpl(repository, beans.getBeanProvider(WorkerTenantService.class));
        when(repository.expireOverdue(today)).thenReturn(expired);
        Logger logger = (Logger) LoggerFactory.getLogger(ReviewExpiryServiceImpl.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            runner.accept(
                    () -> assertThat(service.expireOverdue(today)).containsExactlyInAnyOrderEntriesOf(expectedCounts));
            assertThat(events.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .containsExactlyInAnyOrderElementsOf(expectedLogs);
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    private static Stream<Arguments> expiryCases() {
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        return Stream.of(
                Arguments.of(
                        new StaticListableBeanFactory(Map.of("tenants", tenants)),
                        (Consumer<Runnable>) work -> tenants.runIn(WORKSPACE, work),
                        List.of(FIRST, SECOND, FIRST),
                        Map.of(FIRST, 2, SECOND, 1),
                        List.of(
                                "JOB-02 expired 2 tickets in Project " + FIRST + " of Workspace " + WORKSPACE,
                                "JOB-02 expired 1 tickets in Project " + SECOND + " of Workspace " + WORKSPACE)),
                Arguments.of(
                        new StaticListableBeanFactory(),
                        (Consumer<Runnable>) Runnable::run,
                        List.of(FIRST),
                        Map.of(FIRST, 1),
                        List.of("JOB-02 expired 1 tickets in Project " + FIRST + " of Workspace unbound")));
    }

    @Test
    void noOverdueTicketsReturnsEmptyWithoutAWorkerBean_AC_014_5() {
        var beans = new StaticListableBeanFactory();
        var service = new ReviewExpiryServiceImpl(repository, beans.getBeanProvider(WorkerTenantService.class));
        when(repository.expireOverdue(today)).thenReturn(List.of());
        assertThat(service.expireOverdue(today)).isEmpty();
    }

    @Test
    void reportsCountsOnlyAfterCommitWithWorkspaceCaptured_AC_014_5_AC_014_6() {
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var beans = new StaticListableBeanFactory(Map.of("tenants", tenants));
        var service = new ReviewExpiryServiceImpl(repository, beans.getBeanProvider(WorkerTenantService.class));
        when(repository.expireOverdue(today)).thenReturn(List.of(FIRST, FIRST));
        Logger logger = (Logger) LoggerFactory.getLogger(ReviewExpiryServiceImpl.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        TransactionSynchronizationManager.initSynchronization();
        try {
            tenants.runIn(WORKSPACE, () -> service.expireOverdue(today));
            assertThat(events.list).isEmpty();
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            assertThat(events.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                    .isEqualTo("JOB-02 expired 2 tickets in Project " + FIRST + " of Workspace " + WORKSPACE));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            logger.detachAppender(events);
            events.stop();
        }
    }
}
