package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jobrunr.jobs.lambdas.JobRequest;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.jiraapp.dto.DraftReminderDispatchRequest;
import vn.tsolve.jiraapp.dto.DraftReminderEmailRequest;
import vn.tsolve.jiraapp.dto.DraftReminderWorkspaceRequest;
import vn.tsolve.review.service.impl.ReviewExpiryRegistration;
import vn.tsolve.ticket.dto.OpenDraft;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;
import vn.tsolve.worker.exception.InvalidOutboundEmailException;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

@ExtendWith(OutputCaptureExtension.class)
class DraftReminderHandlersTest {

    private static final UUID WORKSPACE = new UUID(336, 100);
    private static final UUID OTHER_WORKSPACE = new UUID(336, 200);
    private static final UUID WRITER = new UUID(336, 1);
    private static final UUID SECOND = new UUID(336, 2);
    private static final String EMAIL = "ngo.bao@acme.example";
    // 2026-11-14 01:00 UTC is 08:00 in Asia/Ho_Chi_Minh.
    private static final Instant NOW = Instant.parse("2026-11-14T01:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 14);
    private static final OpenDraft DRAFT = new OpenDraft(WRITER, "SAM1-16", NOW);

    private final WorkerTenantService tenants = mock(WorkerTenantService.class);
    private final TenantExecutionService execution = mock(TenantExecutionService.class);
    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);
    private final JobRequestScheduler scheduler = mock(JobRequestScheduler.class);
    private final SolutionDraftService drafts = mock(SolutionDraftService.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final JiraServiceAccount jira = mock(JiraServiceAccount.class);

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @BeforeEach
    void wire() {
        given(runtime.scheduler()).willReturn(scheduler);
        given(tenants.isWorkspaceActive(WORKSPACE)).willReturn(true);
        willAnswer(call -> {
                    ((Runnable) call.getArgument(1)).run();
                    return null;
                })
                .given(execution)
                .runInTenant(eq(WORKSPACE), any());
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {"'', 0 8 * * *", "NULL, 0 8 * * *", "' 30 17 * * 1-5 ', 30 17 * * 1-5"})
    void runsDailyAtEightInVietnamUnlessTheEnvironmentSetsTheRunTime_AC_011_1(String setting, String cron) {
        assertThat(DraftReminderRegistration.ID)
                .isEqualTo("jira-app-draft-reminder")
                .isNotEqualTo(ReviewExpiryRegistration.ID);
        assertThat(DraftReminderRegistration.CRON).isEqualTo("0 8 * * *");
        assertThat(DraftReminderRegistration.ZONE.getId()).isEqualTo("Asia/Ho_Chi_Minh");

        new DraftReminderRegistration(runtime, setting).register();

        verify(scheduler)
                .scheduleRecurrently(
                        eq("jira-app-draft-reminder"),
                        eq(cron),
                        eq(DraftReminderRegistration.ZONE),
                        any(DraftReminderDispatchRequest.class));
    }

    @Test
    void refusesToStartWithAnInvalidCronNamingTheVariable_AC_011_1() {
        assertThatThrownBy(() -> new DraftReminderRegistration(runtime, "8am"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JIRA_APP_DRAFT_REMINDER_CRON");
    }

    @Test
    void queuesOneRunPerActiveWorkspaceForTodaysVietnamDate_AC_011_1() {
        given(tenants.activeWorkspaceIds()).willReturn(Set.of(WORKSPACE, OTHER_WORKSPACE));

        dispatch().run(new DraftReminderDispatchRequest());

        ArgumentCaptor<DraftReminderWorkspaceRequest> queued =
                ArgumentCaptor.forClass(DraftReminderWorkspaceRequest.class);
        verify(scheduler, times(2)).enqueue(queued.capture());
        assertThat(queued.getAllValues())
                .containsExactlyInAnyOrder(
                        new DraftReminderWorkspaceRequest(WORKSPACE, TODAY),
                        new DraftReminderWorkspaceRequest(OTHER_WORKSPACE, TODAY));
    }

    @Test
    void queuesTheEmailInTheOutboxInsideTheWritersWorkspace_AC_011_4_AC_011_6() {
        given(accounts.findActive(WRITER)).willReturn(Optional.of(new TSolveUser(WRITER, EMAIL, "Ngo Bao", Set.of())));
        // The outbox reads the bound Workspace, so the queue call must run inside runInTenant.
        boolean[] inTenant = {false};
        willAnswer(call -> {
                    inTenant[0] = true;
                    ((Runnable) call.getArgument(1)).run();
                    inTenant[0] = false;
                    return null;
                })
                .given(execution)
                .runInTenant(eq(WORKSPACE), any());
        given(drafts.findOpenDrafts(WRITER)).willReturn(List.of(DRAFT));
        willAnswer(call -> {
                    assertThat(inTenant[0]).isTrue();
                    return UUID.randomUUID();
                })
                .given(outbox)
                .queue(any());

        email("").run(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY));

        verify(outbox).queue(any());
    }

    @Test
    void queuesOneEmailPerWriterWithADayKeyedJobId_AC_011_2_AC_011_5() {
        given(drafts.findOpenDrafts())
                .willReturn(List.of(DRAFT, new OpenDraft(SECOND, "SAM1-9", NOW), new OpenDraft(WRITER, "SAM1-8", NOW)));

        workspace().run(new DraftReminderWorkspaceRequest(WORKSPACE, TODAY));
        workspace().run(new DraftReminderWorkspaceRequest(WORKSPACE, TODAY));

        ArgumentCaptor<UUID> ids = ArgumentCaptor.forClass(UUID.class);
        ArgumentCaptor<DraftReminderEmailRequest> queued = ArgumentCaptor.forClass(DraftReminderEmailRequest.class);
        verify(scheduler, times(4)).enqueue(ids.capture(), queued.capture());
        assertThat(queued.getAllValues().subList(0, 2))
                .containsExactly(
                        new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY),
                        new DraftReminderEmailRequest(WORKSPACE, SECOND, TODAY));
        // The second run reuses the same job ids, so JobRunr does not queue the emails again.
        assertThat(ids.getAllValues().subList(2, 4))
                .isEqualTo(ids.getAllValues().subList(0, 2));
        assertThat(ids.getAllValues().get(0))
                .isNotEqualTo(DraftReminderWorkspaceHandler.jobId(WORKSPACE, WRITER, TODAY.plusDays(1)));
    }

    static Stream<Consumer<DraftReminderHandlersTest>> runsForAWorkspace() {
        return Stream.of(
                test -> test.workspace().run(new DraftReminderWorkspaceRequest(OTHER_WORKSPACE, TODAY)),
                test -> test.email("").run(new DraftReminderEmailRequest(OTHER_WORKSPACE, WRITER, TODAY)));
    }

    @ParameterizedTest
    @MethodSource("runsForAWorkspace")
    void skipsAWorkspaceThatIsNoLongerActive_AC_011_1(Consumer<DraftReminderHandlersTest> run) {
        run.accept(this);

        verifyNoInteractions(scheduler, execution, accounts, drafts, outbox);
    }

    @Test
    void mailsTheWritersOpenDraftsWithLinksToTheWorkspaceSite_AC_011_2_AC_011_3() {
        given(accounts.findActive(WRITER)).willReturn(Optional.of(new TSolveUser(WRITER, EMAIL, "Ngo Bao", Set.of())));
        given(drafts.findOpenDrafts(WRITER)).willReturn(List.of(DRAFT));

        email("https://acme.atlassian.net").run(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY));

        ArgumentCaptor<OutboundEmail> queued = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queue(queued.capture());
        assertThat(queued.getValue().recipient()).isEqualTo(EMAIL);
        assertThat(queued.getValue().subject()).isEqualTo("You have 1 unsubmitted Solution draft in T-Solve");
        assertThat(queued.getValue().bodyText()).contains("SAM1-16", "https://acme.atlassian.net/browse/SAM1-16");
        assertThat(queued.getValue().bodyHtml())
                .contains("Hi Ngo Bao,", "href=\"https://acme.atlassian.net/browse/SAM1-16\"", ">Open issue</a>");
    }

    @Test
    void mailsTheKeysWithoutLinksWhenTheWorkspaceHasNoTrackerAccount_AC_011_3() {
        given(accounts.findActive(WRITER)).willReturn(Optional.of(new TSolveUser(WRITER, EMAIL, "Ngo Bao", Set.of())));
        given(drafts.findOpenDrafts(WRITER)).willReturn(List.of(DRAFT));

        email("").run(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY));

        ArgumentCaptor<OutboundEmail> queued = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queue(queued.capture());
        assertThat(queued.getValue().bodyHtml()).contains("SAM1-16").doesNotContain("href=");
    }

    static Stream<Arguments> writersWithNothingToMail() {
        return Stream.of(
                Arguments.of(Optional.empty(), List.of(DRAFT), 0),
                Arguments.of(Optional.of(new TSolveUser(WRITER, EMAIL, "Lan", Set.of())), List.of(), 1),
                Arguments.of(Optional.of(new TSolveUser(WRITER, "", "Ngo Bao", Set.of())), List.of(DRAFT), 0),
                Arguments.of(Optional.of(new TSolveUser(WRITER, " ", "Ngo Bao", Set.of())), List.of(DRAFT), 0));
    }

    @ParameterizedTest
    @MethodSource("writersWithNothingToMail")
    void mailsNobodyForAnInactiveOrAddresslessAccountOrNoOpenDraftLeft_AC_011_2(
            Optional<TSolveUser> account, List<OpenDraft> open, int draftReads) {
        given(accounts.findActive(WRITER)).willReturn(account);
        given(drafts.findOpenDrafts(WRITER)).willReturn(open);

        email("").run(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY));

        verify(drafts, times(draftReads)).findOpenDrafts(WRITER);
        verifyNoInteractions(outbox);
    }

    @Test
    void failsOnlyThisWritersJobSoJobRunrRetriesItAndLogsNoAddress_AC_011_4_AC_011_7(CapturedOutput output) {
        given(accounts.findActive(WRITER)).willReturn(Optional.of(new TSolveUser(WRITER, EMAIL, "Ngo Bao", Set.of())));
        given(drafts.findOpenDrafts(WRITER)).willReturn(List.of(DRAFT));
        willThrow(new EmailOutboxUnavailableException()).given(outbox).queue(any());

        assertThatThrownBy(() -> email("").run(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY)))
                .isInstanceOf(DraftReminderEmailHandler.EmailNotQueuedException.class)
                .hasMessageNotContaining(EMAIL);
        assertThat(output.getAll()).doesNotContain(EMAIL).doesNotContain("SAM1-16");
    }

    @Test
    void dropsAnAddressTheOutboxRejectsInsteadOfRetryingForever_AC_011_4_AC_011_7(CapturedOutput output) {
        given(accounts.findActive(WRITER)).willReturn(Optional.of(new TSolveUser(WRITER, EMAIL, "Ngo Bao", Set.of())));
        given(drafts.findOpenDrafts(WRITER)).willReturn(List.of(DRAFT));
        willThrow(new InvalidOutboundEmailException()).given(outbox).queue(any());

        email("").run(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY));

        assertThat(output.getAll()).contains("invalid email").doesNotContain(EMAIL);
    }

    static Stream<Arguments> reminderRequests() {
        return Stream.of(
                Arguments.of(new DraftReminderDispatchRequest(), DraftReminderDispatchHandler.class),
                Arguments.of(new DraftReminderWorkspaceRequest(WORKSPACE, TODAY), DraftReminderWorkspaceHandler.class),
                Arguments.of(new DraftReminderEmailRequest(WORKSPACE, WRITER, TODAY), DraftReminderEmailHandler.class));
    }

    @ParameterizedTest
    @MethodSource("reminderRequests")
    void runsEachReminderRequestWithItsOwnHandler_AC_011_1_AC_011_2(JobRequest request, Class<?> handler) {
        assertThat(request.getJobRequestHandler()).isEqualTo(handler);
    }

    private DraftReminderDispatchHandler dispatch() {
        return new DraftReminderDispatchHandler(tenants, runtime, clock);
    }

    private DraftReminderWorkspaceHandler workspace() {
        return new DraftReminderWorkspaceHandler(tenants, execution, drafts, runtime);
    }

    private DraftReminderEmailHandler email(String site) {
        given(jira.current())
                .willReturn(site.isBlank() ? Optional.empty() : Optional.of(new JiraAccount(site, "cloud", "token")));
        return new DraftReminderEmailHandler(tenants, execution, drafts, accounts, outbox, jira);
    }
}
