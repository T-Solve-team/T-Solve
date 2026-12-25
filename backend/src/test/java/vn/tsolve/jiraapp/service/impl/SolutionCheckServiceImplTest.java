package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import vn.tsolve.ai.dto.MergeSuggestion;
import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SensitiveFinding;
import vn.tsolve.ai.dto.SensitiveKind;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.dto.SolutionSection;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.ai.service.SensitiveDataScanner;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.jiraapp.dto.JiraAppJobStatus;
import vn.tsolve.jiraapp.dto.JiraIssueContext;
import vn.tsolve.jiraapp.dto.MergeCandidate;
import vn.tsolve.jiraapp.dto.SensitiveText;
import vn.tsolve.jiraapp.dto.SolutionCheckJobResult;
import vn.tsolve.jiraapp.dto.SolutionCheckRequest;
import vn.tsolve.jiraapp.dto.SolutionChecks;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.exception.SolutionCheckJobNotFoundException;
import vn.tsolve.jiraapp.service.JiraIssueAccess;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.SolutionNotUsableException;
import vn.tsolve.ticket.exception.TicketAlreadyExistsException;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.ticket.service.SolutionUseRecorder;

/** The checks on Finish and "Solved with an existing Solution" (jira-app AC-004.11 to AC-004.21, BUG-629). */
class SolutionCheckServiceImplTest {

    private static final String ISSUE = "ITSUP-12";
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID SOLUTION = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final JiraAppPrincipal CALLER = new JiraAppPrincipal("cloud", "account", null);
    private static final TSolveUser USER = new TSolveUser(UUID.randomUUID(), "an@acme.test", "An", Set.of());
    private static final SolutionCheckRequest REQUEST =
            new SolutionCheckRequest("VPN drops", new SolutionSections("Drops", "Old", "password: Abc12345", "", ""));
    private static final vn.tsolve.ai.dto.SolutionSections AI_SECTIONS =
            new vn.tsolve.ai.dto.SolutionSections("Drops", "Old", "password: Abc12345", "", "");

    private final JiraIssueAccess access = mock(JiraIssueAccess.class);
    private final ProjectRoles roles = mock(ProjectRoles.class);
    private final SolutionAiService ai = mock(SolutionAiService.class);
    private final SensitiveDataScanner scanner = mock(SensitiveDataScanner.class);
    private final WorkspaceSiteOrigin origins = mock(WorkspaceSiteOrigin.class);
    private final SolutionFormTicketService tickets = mock(SolutionFormTicketService.class);
    private final SolutionDraftService drafts = mock(SolutionDraftService.class);
    private final SolutionUseRecorder uses = mock(SolutionUseRecorder.class);
    private final FakeStore jobs = new FakeStore();
    private final Queue<Runnable> queue = new ArrayDeque<>();
    private final List<CompletableFuture<?>> futures = new ArrayList<>();
    private final List<Duration> limits = new ArrayList<>();
    private int capacity = Integer.MAX_VALUE;
    private final SolutionCheckServiceImpl service = new SolutionCheckServiceImpl(
            access,
            roles,
            ai,
            scanner,
            origins,
            tickets,
            drafts,
            uses,
            jobs,
            task -> {
                if (queue.size() >= capacity) {
                    throw new RejectedExecutionException("full");
                }
                queue.add(task);
            },
            Runnable::run,
            (future, limit) -> {
                futures.add(future);
                limits.add(limit);
            });

    @BeforeEach
    void aResolverOfTheProject() {
        givenMember(true);
        when(roles.isResolver(USER.id(), PROJECT)).thenReturn(true);
        when(origins.of("cloud")).thenReturn(Optional.of("https://acme.tsolve.io.vn"));
        when(tickets.findStatus(ISSUE)).thenReturn(Optional.empty());
    }

    @Test
    void answersAtOnceThenBothChecks_AC_004_11_AC_004_12_AC_004_19_BUG_629() {
        givenCloseSolution();
        when(scanner.scan(AI_SECTIONS)).thenReturn(new ScanResult(List.of(password()), true));

        UUID job = service.start(CALLER, ISSUE, REQUEST).jobId();

        verifyNoInteractions(ai, scanner);
        assertThat(service.result(CALLER, job))
                .isEqualTo(new SolutionCheckJobResult(JiraAppJobStatus.PENDING, null, null, null));
        assertThat(limits).containsExactly(Duration.ofSeconds(15), Duration.ofSeconds(70));
        drain();
        assertThat(service.result(CALLER, job))
                .isEqualTo(new SolutionCheckJobResult(
                        JiraAppJobStatus.DONE,
                        new MergeCandidate(
                                SOLUTION, "Reset VPN", "https://acme.tsolve.io.vn/tickets/" + SOLUTION, 93, true),
                        List.of(new SensitiveText(
                                SensitiveKind.PASSWORD, null, SolutionSection.RESOLUTION_STEPS, "Ab***45")),
                        true));
    }

    @Test
    void doesNotLetAProjectManagerUseTheCloseSolution_AC_004_14() {
        when(roles.isResolver(USER.id(), PROJECT)).thenReturn(false);
        givenCloseSolution();
        when(scanner.scan(any())).thenReturn(new ScanResult(List.of(), true));

        UUID job = service.start(CALLER, ISSUE, REQUEST).jobId();
        drain();

        assertThat(service.result(CALLER, job).merge().canUse()).isFalse();
        assertThatThrownBy(() -> service.useExisting(CALLER, ISSUE, SOLUTION))
                .isInstanceOf(JiraIssueAccessDeniedException.class);
        verifyNoInteractions(uses, drafts);
    }

    @Test
    void keepsTheOtherAnswerWhenOneCheckFailsOrIsTooSlow_AC_004_13() {
        when(ai.mergeCandidate(any(), any())).thenThrow(new IllegalStateException("private"));
        when(scanner.scan(any())).thenReturn(new ScanResult(List.of(password()), false));
        UUID failedMerge = service.start(CALLER, ISSUE, REQUEST).jobId();
        drain();

        assertThat(service.result(CALLER, failedMerge)).satisfies(result -> {
            assertThat(result.status()).isEqualTo(JiraAppJobStatus.DONE);
            assertThat(result.merge()).isNull();
            assertThat(result.findings()).hasSize(1);
            assertThat(result.aiChecked()).isFalse();
        });

        UUID slow = service.start(CALLER, ISSUE, REQUEST).jobId();
        futures.get(2).completeExceptionally(new TimeoutException());
        futures.get(3).completeExceptionally(new TimeoutException());

        assertThat(service.result(CALLER, slow))
                .isEqualTo(new SolutionCheckJobResult(JiraAppJobStatus.DONE, null, List.of(), false));
    }

    @Test
    void refusesANonMemberAndAFullPoolAndLeavesNoJob_AC_004_19() {
        capacity = 1;
        assertThatThrownBy(() -> service.start(CALLER, ISSUE, REQUEST)).isInstanceOf(AiUnavailableException.class);
        assertThat(jobs.records).isEmpty();

        givenMember(false);
        assertThatThrownBy(() -> service.start(CALLER, ISSUE, REQUEST))
                .isInstanceOf(JiraIssueAccessDeniedException.class);
        assertThat(jobs.records).isEmpty();
    }

    @Test
    void hidesTheJobFromAnotherAccountOrSite_AC_004_19_AC_007_6() {
        UUID job = service.start(CALLER, ISSUE, REQUEST).jobId();

        for (JiraAppPrincipal other :
                List.of(new JiraAppPrincipal("other", "account", null), new JiraAppPrincipal("cloud", "other", null))) {
            assertThatThrownBy(() -> service.result(other, job)).isInstanceOf(SolutionCheckJobNotFoundException.class);
        }
    }

    @Test
    void readsBackAStoredAnswer_AC_004_19() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        SolutionChecks checks = new SolutionChecks(
                new MergeCandidate(SOLUTION, "Reset VPN", null, 93, true),
                List.of(new SensitiveText(SensitiveKind.OTHER, "badge", SolutionSection.SYMPTOMS, "1***9")),
                true);
        var job = RedisAskJobStore.Job.<SolutionChecks>pending(CALLER, false).done(checks);

        assertThat(mapper.readValue(
                        mapper.writeValueAsString(job), new TypeReference<RedisAskJobStore.Job<SolutionChecks>>() {}))
                .isEqualTo(job);
    }

    @Test
    void recordsTheUseThenDeletesTheDraftAndCreatesNoTicket_AC_004_14() {
        service.useExisting(CALLER, ISSUE, SOLUTION);

        var order = inOrder(uses, drafts);
        order.verify(uses).recordResolverUse(ISSUE, SOLUTION, USER.id());
        order.verify(drafts).delete(USER.id(), PROJECT, ISSUE);
        verify(tickets, never()).submit(any());
    }

    @Test
    void changesNothingWhenTheSolutionIsNoLongerUsable_AC_004_15() {
        doThrow(new SolutionNotUsableException()).when(uses).recordResolverUse(any(), any(), any());

        assertThatThrownBy(() -> service.useExisting(CALLER, ISSUE, SOLUTION))
                .isInstanceOf(SolutionNotUsableException.class);
        verifyNoInteractions(drafts);
    }

    @Test
    void recordsNoUseForAnIssueWithATicket_AC_004_21() {
        when(tickets.findStatus(ISSUE)).thenReturn(Optional.of(TicketStatus.CHANGES_REQUESTED));

        assertThatThrownBy(() -> service.useExisting(CALLER, ISSUE, SOLUTION))
                .isInstanceOf(TicketAlreadyExistsException.class);
        verifyNoInteractions(uses, drafts);
    }

    private void givenMember(boolean member) {
        JiraIssueContext context = new JiraIssueContext(Optional.of(USER), Optional.of(PROJECT), member);
        when(access.inIssue(eq(CALLER), eq(ISSUE), any())).thenAnswer(call -> {
            Function<JiraIssueContext, Object> work = call.getArgument(2);
            return work.apply(context);
        });
    }

    private void givenCloseSolution() {
        when(ai.mergeCandidate(USER.id(), new SolutionContent("VPN drops", "", AI_SECTIONS)))
                .thenReturn(Optional.of(new MergeSuggestion(SOLUTION, "Reset VPN", 0.934)));
    }

    private static SensitiveFinding password() {
        return new SensitiveFinding(
                SensitiveKind.PASSWORD,
                SensitiveFinding.Source.PATTERN,
                SolutionSection.RESOLUTION_STEPS,
                "Ab***45",
                null);
    }

    private void drain() {
        while (!queue.isEmpty()) {
            queue.remove().run();
        }
    }

    private static class FakeStore extends RedisAskJobStore {
        final Map<String, Job<?>> records = new HashMap<>();

        FakeStore() {
            super(mock(StringRedisTemplate.class), new ObjectMapper());
        }

        @Override
        <T> void create(String prefix, UUID id, Job<T> job) {
            records.put(prefix + id, job);
        }

        @Override
        @SuppressWarnings("unchecked")
        <T> Optional<Job<T>> find(String prefix, UUID id, Class<T> payloadType) {
            return Optional.ofNullable((Job<T>) records.get(prefix + id));
        }

        @Override
        <T> void update(String prefix, UUID id, Job<T> job) {
            records.computeIfPresent(prefix + id, (key, old) -> job);
        }

        @Override
        void delete(String prefix, UUID id) {
            records.remove(prefix + id);
        }
    }
}
