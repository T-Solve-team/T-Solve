package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraDirectoryCredentials;
import vn.tsolve.identity.signin.port.TenantScope;

class JiraConnectionReaderImplTest {

    private static final String TOKEN = "secret-app-token-value";
    private static final Instant SUCCEEDED_AT = Instant.parse("2026-12-10T09:00:00Z");

    private final UUID workspaceId = UUID.randomUUID();
    private final RecordingScope scope = new RecordingScope();
    private final JiraDirectoryCredentials credentials = mock(JiraDirectoryCredentials.class);
    private final JiraSyncRunRepository runs = mock(JiraSyncRunRepository.class);
    private final JiraConnectionReaderImpl reader = new JiraConnectionReaderImpl(scope, credentials, runs);

    @Test
    @DisplayName("AC-013.26 connected while a token is held")
    void connectedWhileATokenIsHeld_AC_013_26() {
        tokenHeld();
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.empty());

        assertThat(reader.isConnected(workspaceId)).isTrue();
    }

    @Test
    @DisplayName("AC-013.26 connected after a users sync has succeeded")
    void connectedAfterAUsersSyncHasSucceeded_AC_013_26() {
        when(credentials.current()).thenReturn(Optional.empty());
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.of(SUCCEEDED_AT));

        assertThat(reader.isConnected(workspaceId)).isTrue();
    }

    @Test
    @DisplayName("AC-013.26 not connected without a token or a success")
    void notConnectedWithoutTokenOrSuccess_AC_013_26() {
        when(credentials.current()).thenReturn(Optional.empty());
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.empty());

        assertThat(reader.isConnected(workspaceId)).isFalse();
    }

    @Test
    @DisplayName("AC-013.26 not connected with only failed runs")
    void notConnectedWithOnlyFailedRuns_AC_013_26() {
        when(credentials.current()).thenReturn(Optional.empty());
        when(runs.findLatestFinishedAt(Status.FAILED)).thenReturn(Optional.of(SUCCEEDED_AT));
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.empty());

        assertThat(reader.isConnected(workspaceId)).isFalse();
    }

    @Test
    @DisplayName("edge 1 reads only the asked Workspace")
    void readsOnlyTheAskedWorkspace_edge_1() {
        UUID other = UUID.randomUUID();
        List<UUID> tokenReads = new ArrayList<>();
        List<UUID> runReads = new ArrayList<>();
        when(credentials.current()).thenAnswer(call -> {
            UUID bound = scope.currentWorkspaceId();
            tokenReads.add(bound);
            return workspaceId.equals(bound)
                    ? Optional.of(new JiraDirectoryCredential("cloud", TOKEN))
                    : Optional.empty();
        });
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenAnswer(call -> {
            runReads.add(scope.currentWorkspaceId());
            return Optional.empty();
        });

        assertThat(reader.isConnected(workspaceId)).isTrue();
        assertThat(reader.isConnected(other)).isFalse();
        assertThat(tokenReads).containsExactly(workspaceId, other);
        assertThat(runReads).containsExactly(workspaceId, other);
    }

    @Test
    @DisplayName("AC-013.27 a failed token read throws")
    void failedTokenReadThrows_AC_013_27() {
        RuntimeException failure = new DataAccessResourceFailureException("redis down");
        when(credentials.current()).thenThrow(failure);
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reader.isConnected(workspaceId)).isSameAs(failure);
    }

    @Test
    @DisplayName("AC-013.27 a failed read of the runs throws")
    void failedReadThrows_AC_013_27() {
        RuntimeException failure = new DataAccessResourceFailureException("database down");
        when(credentials.current()).thenReturn(Optional.empty());
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenThrow(failure);

        assertThatThrownBy(() -> reader.isConnected(workspaceId)).isSameAs(failure);
    }

    @Test
    @DisplayName("AC-013.27 logs no token")
    void logsNoToken_AC_013_27() {
        Logger logger = (Logger) LoggerFactory.getLogger("vn.tsolve.identity");
        Level previous = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.TRACE);
        try {
            tokenHeld();
            when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.empty());
            assertThat(reader.isConnected(workspaceId)).isTrue();

            RuntimeException failure = new IllegalStateException("could not use " + TOKEN);
            // doThrow form: calling current() again here would return the stubbed credential first
            doThrow(failure).when(credentials).current();
            assertThatThrownBy(() -> reader.isConnected(workspaceId)).isSameAs(failure);

            assertThat(appender.list).allSatisfy(event -> {
                assertThat(event.getFormattedMessage()).doesNotContain(TOKEN);
                if (event.getThrowableProxy() != null) {
                    assertThat(ThrowableProxyUtil.asString(event.getThrowableProxy()))
                            .doesNotContain(TOKEN);
                }
            });
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(previous);
        }
    }

    @Test
    @DisplayName("AC-013.27 a failed token read throws although a sync has succeeded")
    void failedTokenReadThrowsAfterASuccess_AC_013_27() {
        RuntimeException failure = new DataAccessResourceFailureException("redis down");
        when(credentials.current()).thenThrow(failure);
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenReturn(Optional.of(SUCCEEDED_AT));

        assertThatThrownBy(() -> reader.isConnected(workspaceId)).isSameAs(failure);
    }

    @Test
    @DisplayName("AC-013.27 a failed read of the runs throws although a token is held")
    void failedRunsReadThrowsWithATokenHeld_AC_013_27() {
        RuntimeException failure = new DataAccessResourceFailureException("database down");
        tokenHeld();
        when(runs.findLatestFinishedAt(Status.SUCCEEDED)).thenThrow(failure);

        assertThatThrownBy(() -> reader.isConnected(workspaceId)).isSameAs(failure);
    }

    private void tokenHeld() {
        when(credentials.current()).thenReturn(Optional.of(new JiraDirectoryCredential("cloud", TOKEN)));
    }

    private static final class RecordingScope implements TenantScope {

        private UUID bound;

        @Override
        public UUID currentWorkspaceId() {
            if (bound == null) {
                throw new IllegalStateException("No Workspace is bound");
            }
            return bound;
        }

        @Override
        public <T> T runIn(UUID id, Supplier<T> work) {
            bound = id;
            try {
                return work.get();
            } finally {
                bound = null;
            }
        }
    }
}
