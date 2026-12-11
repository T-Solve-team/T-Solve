---
module: tracker
feature: duplicate-dismiss
task: 30
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 30: Dismiss a Possible duplicate (PR #503, 58e2ff93..HEAD)

## Summary
Meets AC-020.2 (STORY-020) and edge rows 83-85. `dismissDuplicate` validates the key, loads the row (NOT_FOUND if
absent), returns at once when the decision is CONFIRMED, records DUPLICATE_DISMISSED through the recorder only when
the decision is not yet DISMISSED, then, if eligible (OD8: no comment yet, stored reason POSSIBLE_DUPLICATE, non-blank
suggestion), calls the poster through `IssueAssistPorts`. The recorder sets `duplicate_decision = DISMISSED` in the
same transaction as the event insert. A poster failure records ACTION_FAILED and throws `JIRA_UNAVAILABLE` with the
dismissal kept. No blocking finding; four Low items.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-020.2 and rows 83-85 checked item by item below. |
| Completeness | pass | Interface method, service, repository update, recorder branch. Extra but consistent with Task 29: an ACTION_FAILED event on poster failure; the `hasComment()` skip comes from design row 84. |
| Correctness | pass | I re-ran `IssueAssistDuplicateDismissTest` and `IssueAssistRecorderImplTest`: exit 0. Developer results on the card (284 unit, SuggestionResultRepositoryIT, ConventionGuardIT 29) were not re-run. |
| Integration | pass | `IssueAssistActions.dismissDuplicate(String)` is the spec signature. `IssueAssistActionException` failures (`NOT_FOUND`, `JIRA_UNAVAILABLE`) match the design hand-off to triage (404 / 503). |

### Task 30 "Tests" line, item by item
| Required | Test | Result |
|----------|------|--------|
| Eligible: DISMISSED + DUPLICATE_DISMISSED, poster once | `recordsDismissedAndCallsPosterOnceForEligibleIssue_AC_020_2` (InOrder record then post) | PASS |
| No poster bean: logged, nothing posted, dismissal kept | `logsAndPostsNothingWhileKeepingDismissalWhenNoPosterBean_AC_020_2` (real `IssueAssistPorts` log line `IssueAssistPorts.java:79`, no summary or solution in output) | PASS |
| RESTRICTED_SOURCE, BELOW_THRESHOLD, ASKED_BEFORE: no poster call | `recordsDismissedWithoutCallingPosterWhenReasonIsIneligible_E83_AC_020_2` (also null and ASSIST_OFF); the code uses `equals(POSSIBLE_DUPLICATE)`, so any other reason is excluded | PASS |
| Suggestion missing or blank: no poster call | `..SuggestedSolutionMissing_E83..` (null, "", "   ") | PASS |
| After confirm: nothing | `changesNothingAndPostsNothingAfterConfirm_E84_AC_020_2` (code returns before recorder and poster) | PASS |
| Dismiss twice: one event, poster again | `recordsOneEventAndCallsPosterAgainOnSecondDismissWhenNoCommentExists_E84`; plus `skipsPosterOnSecondDismissWhenCommentAlreadyExists_E84` (design row 84) | PASS |
| Poster throws: dismissal kept, exception out as JIRA_UNAVAILABLE | `keepsDismissalRecordsActionFailedAndThrowsJiraUnavailable..._E85` (order: dismissed, post, ACTION_FAILED; cause null); `retriesPoster..._E85` | PASS |
| Countdown only when the poster records COMMENTED | `doesNotStartCountdownOnDismissAlone..` (no `markCountdownPending`) and `startsCountdownOnlyWhenPosterRecordsCommentedThroughRecorderSeam` (real recorder, order: dismissed, outcome, pending) | PASS |

### Transactions and ordering
- `IssueAssistActionsImpl` has no `@Transactional` (a test asserts it). The decision write is the recorder's own
  short transaction (event insert + `markDuplicateDismissed`); the poster runs after it returns. No outbound call
  inside a transaction. A poster failure cannot roll the dismissal back.

### Repository update `markDuplicateDismissed`
- `where id = :id and duplicate_decision is null`: idempotent (second call returns 0), never overwrites CONFIRMED.
  IT `recorderMarksDuplicateDismissedOnceAndNeverOverwritesConfirmed_E84_AC_020_2` covers both and the event count (1).
- Recorder: `markDuplicateDismissed` runs only when the event was newly inserted (replay skipped by dedupe key).
  `else if` after the CONFIRMED branch is fine: one call never mixes both.

### Consistency with `confirmDuplicate` (Task 29)
- Confirm after dismiss is allowed: `markDuplicateConfirmed` updates any value `<> 'CONFIRMED'`, and the IT does
  confirm after dismiss (returns 1). Dismiss after confirm is a no-op in the service and in the query. Same
  Assumption as Task 29's review.
- Same shape: key validation, NOT_FOUND, recorder-owned decision update, `recordDuplicateActionFailed` reused.

### Logging
- Poster failure logs the issue key, the reason code and the exception class name only (`warn`), no message or
  cause; `IssueAssistActionException` carries no cause. A captured-output test checks no ticket content. The
  recorder logs key and decision only.

### backend/AGENTS.md
- No stray `@Transactional` on a service doing I/O, constructor injection kept, the port reached through
  `IssueAssistPorts` (no new bean lookup, no stand-in), Javadoc on the interface, spotless is part of the card's verify.
  Test names cite AC ids and edge ids (`_E83_AC_020_2`, `_E84_`, `_E85_`).

### Existing tests not weakened
- `IssueAssistRecorderImplTest` and `SuggestionResultRepositoryIT`: diff is additions only (+69, +38); no existing
  assertion or setup is changed.

## Traceability
```
✓ AC-020.1  IssueAssistDuplicateConfirmTest, IssueAssistRecorderImplTest, JiraClientIssueLinkTest, SuggestionResultRepositoryIT
✓ AC-020.2  IssueAssistDuplicateDismissTest, IssueAssistPortsTest, IssueAssistRecorderImplTest, SuggestionResultRepositoryIT
✓ AC-020.3  IssueAssistDuplicateConfirmTest, JiraClientIssueLinkTest
trace tracker (STORY-020): 3/3 acceptance criteria have a test
```
The "ids in tests but not in the spec" line (AC-001.72, AC-002.13, AC-002.16, AC-010.13) comes from other modules'
tests, not this change.

## Issues
No Critical or High finding.

1. Low — `IssueAssistActionsImpl.java:~257-268` — `catch (RuntimeException)` maps every poster exception (including a
   programming error such as NPE) to `JIRA_UNAVAILABLE` and logs only the class name. Matches "poster throws ->
   JIRA_UNAVAILABLE"; acceptable until KAN-543's poster defines its exceptions. Fix: when the poster lands, narrow to
   its Jira exceptions or log the cause at debug.
2. Low — `IssueAssistActionsImpl.java:~268` — if `recordDuplicateActionFailed` itself throws (database down), the
   original poster failure is replaced by that exception. Fix: none now; or wrap the record call in its own try/catch
   and still throw `JIRA_UNAVAILABLE`.
3. Low — `IssueAssistActionsImpl.dismissDuplicate` — the decision is read before the recorder runs. A confirm that
   lands in between leaves CONFIRMED (the query protects it) but appends a DUPLICATE_DISMISSED event and may post the
   comment. Narrow race, same class as Task 29 Issue 3. Fix: none now; note as a known limit.
4. Low — `IssueAssistDuplicateDismissTest` — eligibility is unit-tested with rows set up in the test, as the task
   requires (OD10 (b)). Fix: add the end-to-end test in KAN-543's job task once it writes the reason and suggestion
   columns (already tracked in Task 30's description).

## Assumptions made
- An ACTION_FAILED event on poster failure (reason `JIRA_UNAVAILABLE`, no dedupe key, so each failed retry adds one)
  is accepted: Task 29 does the same and the design gives the PM a timeline reason.
- A row that already has a Jira comment (`hasComment()`) is treated as ineligible for a second post; this follows
  design row 84 ("the post retried only if no comment exists").
- Confirm after dismiss overrides DISMISSED, as in Task 29.

## Test Report
Commands (`mvn.cmd` from `D:\apache-maven-3.9.9`, in `backend/`):
`mvn -q -B test -Dtest=IssueAssistDuplicateDismissTest,IssueAssistRecorderImplTest`: exit 0. The worktree is clean at
HEAD `dd8d785f`; the last code commit is `b638b3e3`. The developer's full results are on the card; the full verify and
the ITs were not re-run. Proposed feature status: `passing`.
