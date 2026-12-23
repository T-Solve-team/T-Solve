package vn.tsolve.workspace.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.workspace.dto.JiraAppToken;
import vn.tsolve.workspace.entity.WorkspaceInfo;
import vn.tsolve.workspace.repository.WorkspaceInfoRepository;
import vn.tsolve.workspace.service.JiraAppTokenService;

class WorkspaceJiraServiceAccountTest {

    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String SITE = "https://example.atlassian.net";
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String TOKEN = "obviously-fake-app-token";
    private static final Instant AT = Instant.parse("2026-11-17T03:00:00Z");

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceInfoRepository repository = mock(WorkspaceInfoRepository.class);
    private final JiraAppTokenService tokens = mock(JiraAppTokenService.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AccountBeans.class)
            .withBean(TenantScope.class, () -> scope)
            .withBean(WorkspaceInfoRepository.class, () -> repository)
            .withBean(JiraAppTokenService.class, () -> tokens);

    @BeforeEach
    void bindWorkspace() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
    }

    private static JiraAppToken appToken(String cloudId, String token) {
        return new JiraAppToken(token, cloudId, AT, AT.plusSeconds(3600));
    }

    private void row(UUID workspaceId, String site, String cloudId) {
        when(repository.findById(workspaceId))
                .thenReturn(Optional.of(new WorkspaceInfo(workspaceId, "Example", site, cloudId)));
    }

    @Test
    @DisplayName("AC-008.1 returns the Workspace's site with the cloud id and app token held by STORY-014")
    void returnsSiteAndAppToken() {
        row(WORKSPACE, SITE, CLOUD_ID);
        when(tokens.current(WORKSPACE)).thenReturn(Optional.of(appToken(CLOUD_ID, TOKEN)));

        withAccount(account -> assertThat(account.current()).contains(new JiraAccount(SITE, CLOUD_ID, TOKEN)));
    }

    static Stream<Arguments> unusableAccountCases() {
        Optional<JiraAppToken> held = Optional.of(appToken(CLOUD_ID, TOKEN));
        return Stream.of(
                Arguments.of(Optional.empty(), Optional.empty()),
                Arguments.of(Optional.of(new WorkspaceInfo(WORKSPACE, "Example", SITE, CLOUD_ID)), Optional.empty()),
                Arguments.of(Optional.of(new WorkspaceInfo(WORKSPACE, "Example", SITE, null)), held),
                Arguments.of(Optional.of(new WorkspaceInfo(WORKSPACE, "Example", null, CLOUD_ID)), held),
                Arguments.of(Optional.of(new WorkspaceInfo(WORKSPACE, "Example", "   ", CLOUD_ID)), held));
    }

    @ParameterizedTest
    @MethodSource("unusableAccountCases")
    @DisplayName("AC-008.1 AC-008.4 returns empty without a row, site, cloud id or token")
    void returnsEmptyWhenUnusable(Optional<WorkspaceInfo> stored, Optional<JiraAppToken> token) {
        when(repository.findById(WORKSPACE)).thenReturn(stored);
        when(tokens.current(WORKSPACE)).thenReturn(token);

        withAccount(account -> assertThat(account.current()).isEmpty());
    }

    @Test
    @DisplayName("AC-008.4 never uses a token of another site and logs only the Workspace id")
    void refusesATokenOfAnotherSite() {
        row(WORKSPACE, SITE, CLOUD_ID);
        when(tokens.current(WORKSPACE))
                .thenReturn(Optional.of(appToken("2324a887-45db-1bf4-1e99-ef0ff456d421", TOKEN)));
        Logger logger = (Logger) LoggerFactory.getLogger(WorkspaceJiraServiceAccount.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            withAccount(account -> assertThat(account.current()).isEmpty());
        } finally {
            logger.detachAppender(logs);
        }
        assertThat(logs.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                .contains(WORKSPACE.toString())
                .doesNotContain(TOKEN));
    }

    @Test
    @DisplayName("AC-008.1 a worker job reads the Workspace bound by WorkerTenantService without touching TenantScope")
    void usesWorkerBinding() {
        WorkerTenantService worker = mock(WorkerTenantService.class);
        when(worker.currentWorkspaceId()).thenReturn(Optional.of(OTHER_WORKSPACE));
        row(OTHER_WORKSPACE, SITE, CLOUD_ID);
        when(tokens.current(OTHER_WORKSPACE)).thenReturn(Optional.of(appToken(CLOUD_ID, TOKEN)));

        runner.withBean(WorkerTenantService.class, () -> worker).run(context -> assertThat(
                        context.getBean(JiraServiceAccount.class).current())
                .contains(new JiraAccount(SITE, CLOUD_ID, TOKEN)));

        verify(repository).findById(OTHER_WORKSPACE);
        verifyNoInteractions(scope);
    }

    @Test
    @DisplayName("AC-008.1 falls back to TenantScope when the worker binds no Workspace")
    void fallsBackWhenWorkerUnbound() {
        WorkerTenantService worker = mock(WorkerTenantService.class);
        when(worker.currentWorkspaceId()).thenReturn(Optional.empty());
        row(WORKSPACE, SITE, CLOUD_ID);
        when(tokens.current(WORKSPACE)).thenReturn(Optional.of(appToken(CLOUD_ID, TOKEN)));

        runner.withBean(WorkerTenantService.class, () -> worker).run(context -> assertThat(
                        context.getBean(JiraServiceAccount.class).current())
                .contains(new JiraAccount(SITE, CLOUD_ID, TOKEN)));

        verify(scope).currentWorkspaceId();
    }

    @Test
    @DisplayName("AC-008.2 the application discovers exactly one JiraServiceAccount bean owned by workspace")
    void discoversOnlyWorkspaceAccountBean() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(JiraServiceAccount.class);
            assertThat(context.getBean(JiraServiceAccount.class).getClass().getName())
                    .isEqualTo("vn.tsolve.workspace.service.impl.WorkspaceJiraServiceAccount");
        });
    }

    private void withAccount(Consumer<JiraServiceAccount> check) {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            check.accept(context.getBean(JiraServiceAccount.class));
        });
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ComponentScan(
            basePackages = "vn.tsolve",
            useDefaultFilters = false,
            includeFilters =
                    @ComponentScan.Filter(
                            type = FilterType.ASSIGNABLE_TYPE,
                            classes = {JiraServiceAccount.class, BoundWorkspace.class}))
    static class AccountBeans {}
}
