package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.IssueOutcomeView;
import vn.tsolve.tracker.dto.IssueTimelineEntry;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.IssueAssistEvent;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;

@ExtendWith(MockitoExtension.class)
class IssueOutcomesImplTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID RESOLVER_A = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID RESOLVER_B = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID PM_ID = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final UUID UNKNOWN_ACCOUNT = UUID.fromString("99999999-8888-7777-6666-555555555555");
    private static final Instant T1 = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-09T10:00:00Z");

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private IssueAssistEventRepository eventRepository;

    @Mock
    private AccountDirectory accountDirectory;

    @Test
    void returnsOutcomeAndResolverNameFromAccountDirectory_AC_021_6() {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);
        given(row.getResolverId()).willReturn(RESOLVER_A);
        given(row.getDuplicateDecision()).willReturn("DISMISSED");
        given(row.getClosedAt()).willReturn(T2);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(row));
        given(accountDirectory.findById(RESOLVER_A))
                .willReturn(Optional.of(new DirectoryAccount(RESOLVER_A, "alice@acme.test", "Alice Nguyen", true)));

        Optional<IssueOutcomeView> view = service().of("ITSUP-1");

        assertThat(view)
                .contains(new IssueOutcomeView(
                        IssueOutcome.HANDED_TO_PERSON, RESOLVER_A, "Alice Nguyen", "DISMISSED", T2));
    }

    @Test
    void returnsEmptyForUnknownIssueKey_AC_021_6() {
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-404")).willReturn(Optional.empty());

        assertThat(service().of("ITSUP-404")).isEmpty();
        assertThat(service().timeline("ITSUP-404")).isEmpty();
        assertThat(service().of(null)).isEmpty();
        assertThat(service().of(" ")).isEmpty();
        assertThat(service().timeline(null)).isEmpty();
        assertThat(service().timeline(" ")).isEmpty();
        verifyNoInteractions(eventRepository, accountDirectory);

        // A known Issue with no recorded events has an empty timeline.
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(row));
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of());
        assertThat(service().timeline("ITSUP-1")).isEmpty();
    }

    @Test
    void returnsNullResolverNameWhenNoResolverOrUnknownAccount_AC_021_6() {
        SuggestionResult unassigned = mock(SuggestionResult.class);
        given(unassigned.getOutcome()).willReturn(IssueOutcome.WAITING_FOR_REPORTER);
        given(unassigned.getResolverId()).willReturn(null);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(unassigned));

        assertThat(service().of("ITSUP-1"))
                .contains(new IssueOutcomeView(IssueOutcome.WAITING_FOR_REPORTER, null, null, null, null));
        verifyNoInteractions(accountDirectory);

        SuggestionResult unknownResolver = mock(SuggestionResult.class);
        given(unknownResolver.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);
        given(unknownResolver.getResolverId()).willReturn(UNKNOWN_ACCOUNT);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-2")).willReturn(Optional.of(unknownResolver));
        given(accountDirectory.findById(UNKNOWN_ACCOUNT)).willReturn(Optional.empty());

        assertThat(service().of("ITSUP-2"))
                .contains(new IssueOutcomeView(IssueOutcome.HANDED_TO_PERSON, UNKNOWN_ACCOUNT, null, null, null));
    }

    @Test
    void timelineOldestFirstStableOnEqualTimes_E78_AC_021_6() {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(row));
        IssueAssistEvent first = new IssueAssistEvent(
                SUGGESTION_ID, TimelineEventType.COMMENTED, T1, ActorType.SYSTEM, null, null, null, null, null, "c");
        IssueAssistEvent secondAtT2 = new IssueAssistEvent(
                SUGGESTION_ID,
                TimelineEventType.ANSWERED,
                T2,
                ActorType.REPORTER,
                null,
                null,
                null,
                "SOLVED",
                "Worked well",
                "a");
        IssueAssistEvent thirdAtT2 = new IssueAssistEvent(
                SUGGESTION_ID, TimelineEventType.CLOSED, T2, ActorType.SYSTEM, null, null, null, null, null, "cl");
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of(first, secondAtT2, thirdAtT2));

        List<IssueTimelineEntry> timeline = service().timeline("ITSUP-1");

        verify(eventRepository).findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID);
        assertThat(timeline)
                .containsExactly(
                        new IssueTimelineEntry("COMMENTED", T1, "T-Solve", null, null, null, null),
                        new IssueTimelineEntry("ANSWERED", T2, "Reporter", "SOLVED", null, null, "Worked well"),
                        new IssueTimelineEntry("CLOSED", T2, "T-Solve", null, null, null, null));
    }

    @Test
    void mapsSystemReporterAndAccountLabelsAndUnknownIdToNull_AC_021_6() {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(row));
        IssueAssistEvent reassigned = new IssueAssistEvent(
                SUGGESTION_ID,
                TimelineEventType.REASSIGNED,
                T1,
                ActorType.ACCOUNT,
                PM_ID,
                RESOLVER_B,
                RESOLVER_A,
                null,
                null,
                null);
        IssueAssistEvent unknownActor = new IssueAssistEvent(
                SUGGESTION_ID,
                TimelineEventType.ACTION_FAILED,
                T2,
                ActorType.ACCOUNT,
                UNKNOWN_ACCOUNT,
                null,
                null,
                "ASSIGNEE_REFUSED",
                null,
                null);
        // The same actor and Resolver again: their names come from the per-call cache.
        IssueAssistEvent reassignedAgain = new IssueAssistEvent(
                SUGGESTION_ID,
                TimelineEventType.REASSIGNED,
                T2,
                ActorType.ACCOUNT,
                PM_ID,
                RESOLVER_B,
                RESOLVER_A,
                null,
                null,
                null);
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of(reassigned, unknownActor, reassignedAgain));
        given(accountDirectory.findById(PM_ID))
                .willReturn(Optional.of(new DirectoryAccount(PM_ID, "pm@acme.test", "Minh Tran", true)));
        given(accountDirectory.findById(RESOLVER_A))
                .willReturn(Optional.of(new DirectoryAccount(RESOLVER_A, "alice@acme.test", "Alice Nguyen", true)));
        given(accountDirectory.findById(RESOLVER_B))
                .willReturn(Optional.of(new DirectoryAccount(RESOLVER_B, "bob@acme.test", "Bob Le", true)));
        given(accountDirectory.findById(UNKNOWN_ACCOUNT)).willReturn(Optional.empty());

        List<IssueTimelineEntry> timeline = service().timeline("ITSUP-1");

        assertThat(timeline)
                .containsExactly(
                        new IssueTimelineEntry("REASSIGNED", T1, "Minh Tran", null, "Bob Le", "Alice Nguyen", null),
                        new IssueTimelineEntry("ACTION_FAILED", T2, null, "ASSIGNEE_REFUSED", null, null, null),
                        new IssueTimelineEntry("REASSIGNED", T2, "Minh Tran", null, "Bob Le", "Alice Nguyen", null));
        verify(accountDirectory, times(1)).findById(PM_ID);
    }

    @Test
    void showsCurrentNameAfterAccountRenamedOrDeactivated_E77_AC_021_6() {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(row));
        IssueAssistEvent event = new IssueAssistEvent(
                SUGGESTION_ID,
                TimelineEventType.REASSIGNED,
                T1,
                ActorType.ACCOUNT,
                PM_ID,
                RESOLVER_A,
                null,
                null,
                null,
                null);
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of(event));
        given(accountDirectory.findById(PM_ID))
                .willReturn(
                        Optional.of(new DirectoryAccount(PM_ID, "pm@acme.test", "Old PM Name", true)),
                        Optional.of(new DirectoryAccount(PM_ID, "pm@acme.test", "Renamed PM", false)));
        given(accountDirectory.findById(RESOLVER_A))
                .willReturn(Optional.of(new DirectoryAccount(RESOLVER_A, "alice@acme.test", "Alice Nguyen", false)));

        IssueOutcomesImpl outcomes = service();
        List<IssueTimelineEntry> before = outcomes.timeline("ITSUP-1");
        List<IssueTimelineEntry> after = outcomes.timeline("ITSUP-1");

        assertThat(before).singleElement().satisfies(entry -> {
            assertThat(entry.actorName()).isEqualTo("Old PM Name");
            assertThat(entry.resolverName()).isEqualTo("Alice Nguyen");
        });
        assertThat(after).singleElement().satisfies(entry -> {
            assertThat(entry.actorName()).isEqualTo("Renamed PM");
            assertThat(entry.resolverName()).isEqualTo("Alice Nguyen");
        });
    }

    private IssueOutcomesImpl service() {
        return new IssueOutcomesImpl(suggestionResultRepository, eventRepository, accountDirectory);
    }
}
