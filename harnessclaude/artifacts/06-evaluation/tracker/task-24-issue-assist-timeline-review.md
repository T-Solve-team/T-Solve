---
module: tracker
feature: issue-assist-timeline
task: 24
verdict: pass
attempt: 2
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 24: Outcome and timeline storage (`IssueOutcomes`, `IssueAssistRecorder`)

Range: `03ec8469..c15df010` (PR #477), backend only. Attempt 2 re-checks the fix commit `c15df010` on top of the
attempt 1 review of `89de1e4f`.

## Summary
Attempt 1 (fail) found one High defect: the recorder wrote outcome and resolver unconditionally, even when every event
was a duplicate, so a replay overwrote newer state. Commit `c15df010` fixes it and the other four findings. No new
findings. Verdict: pass (MERGE).

## Attempt 2 — what was re-checked (read-only)

| Attempt 1 finding | Result | Evidence |
|-------------------|--------|----------|
| 1 HIGH replay overwrites outcome/resolver | FIXED | `IssueAssistRecorderImpl`: `if (!toRecord.isEmpty() && insertedCount == 0) return;` before any outcome, resolver, countdown write; new unit test and IT |
| 2 MEDIUM countdown only from NULL | CLOSED (lead decision) | AC-016.3 allows one Automatic comment; code comment in the recorder and on `markCountdownPending`, unit and IT tests. The Java check `countdownState == null` duplicates the conditional update, harmless |
| 3 LOW unused repository methods | FIXED | `updateOutcomeIf`, `transitionCountdown` removed |
| 4 LOW test names | FIXED | AC id last |
| 5 LOW input validation | FIXED | `validateEvents`: `text` at most 500, `reason` at most 40, ACCOUNT actor needs `actorAccountId`; messages do not echo the values |

Note (not a finding): a call mixing one duplicate and one new event still applies the outcome, which is the right reading
of "replay" (nothing new recorded means nothing applied).

Re-run: `mvn -B verify -Dtest='IssueAssistRecorderImplTest,IssueOutcomesImplTest' -Dit.test='ConventionGuardIT,SuggestionResultRepositoryIT,ReviewStorageIT'`:
unit 19/19 (recorder 13, outcomes 6), IT 31/31 (ConventionGuardIT 9, ReviewStorageIT 4, SuggestionResultRepositoryIT 18),
BUILD SUCCESS, Spotless check included.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-021.6 and AC-021.7 as specified; edge rows 69, 76, 77, 78 hold; replay no longer overwrites state |
| Completeness | pass | Task 24's Files list complete; AC-021.1 to AC-021.5 belong to later tasks |
| Correctness | pass | 50 tests across the unit and IT runs, 0 failures; Spotless pass |
| Integration | pass | `IssueOutcomes` / `IssueTimelineEntry` match the design superset; `AccountDirectory` used through its `service/` interface and DTO only |

## Checks requested (unchanged from attempt 1, still pass)
- Changeset 075: no `$$`, no `-- Rollback` comment lines, 7 single-line `--rollback` statements; CHECKs, partial dedupe
  index, cascade, `<table>_id` keys, append-only comment pass `ConventionGuardIT`.
- Transactions: `record` is a concrete `@Transactional` method on the `@Service` class (no interface default method);
  reads are `readOnly`.
- Privacy: logs carry ids and types only; `text` only on ANSWERED (recorder guard and CHECK).
- `AccountDirectory`: names read at call time, deactivated accounts keep their name, SYSTEM "T-Solve", REPORTER "Reporter".
- `ReviewStorageIT`: the `075` exclusion follows 071 and 073.

## Traceability
```
  ✗ AC-021.1 .. AC-021.5  no test (later tasks, not part of Task 24)
  ✓ AC-021.6  IssueAssistRecorderImplTest, IssueOutcomesImplTest, SuggestionResultRepositoryIT
  ✓ AC-021.7  IssueAssistRecorderImplTest, SuggestionResultRepositoryIT
trace tracker (STORY-021): 2/7 acceptance criteria have a test
```

## Issues
None open. CRITICAL: none.

## Assumptions made
- AC-021.1 to AC-021.5 are out of this task's scope; their ✗ rows are not a MISSING finding.
- Finding 2 (countdown restart) was decided by the lead from AC-016.3, not by the spec text of STORY-021; if KAN-543's
  reopen flow (AC-019) later records a second Automatic comment, revisit it.
- Proposed status: `issue-assist-timeline` to `passing`.

## Test Report
See `task-24-issue-assist-timeline-test-report.md` (attempt 1 run) and the attempt 2 re-run above. The developer's full
verify was not repeated; the changed files and the two guards were run.
