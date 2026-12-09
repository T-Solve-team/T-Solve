---
module: tracker
feature: issue-assist-timeline
task: 24
verdict: fail
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 24: Outcome and timeline storage (`IssueOutcomes`, `IssueAssistRecorder`)

Range: `03ec8469..89de1e4f` (PR #477), backend only. Judged from the spec (STORY-021, AC-021.6, AC-021.7), the
iteration-2 design (Data Model, edge rows 69, 76, 77, 78), the code and the tests.

## Summary
The storage half is mostly sound: the changeset passes the convention guard, the transaction boundaries are correct,
privacy holds (ids and types only in logs; `text` guarded in the recorder and by the CHECK), names come from
`AccountDirectory`. One real defect blocks: `IssueAssistRecorderImpl` writes outcome and resolver unconditionally,
even when every event was skipped as a duplicate, so a retried or late `record` call overwrites newer state
(design: "every change goes through conditional updates"; edge row 69). Verdict: CHANGES (fail, attempt 1).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-021.6 / AC-021.7 behave as specified on the happy path; finding 1 (stale overwrite) and finding 2 (countdown restart) deviate from the design |
| Completeness | pass | Everything in Task 24's Files list exists; AC-021.1 to AC-021.5 belong to Tasks 26-30 and are out of scope here |
| Correctness | pass | 43 tests, 0 failures (see test report); Spotless check ran as part of the run |
| Integration | pass | `IssueOutcomes` / `IssueTimelineEntry` match the design superset; `AccountDirectory` used through its `service/` interface and `dto/` record only |

## Stage 1 — spec compliance (STORY-021, this task's part)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-021.6 outcome, Resolver, timeline (type, time, actor, reason), newest last, stable on equal times | PASS | `IssueOutcomesImpl.timeline`, `findBySuggestionIdOrderByOccurredAtAscIdAsc`; `IssueOutcomesImplTest.AC_021_6_timelineOldestFirstStableOnEqualTimes_E78`; IT `AC_021_6_timelineOldestFirstStableOnEqualTimesAndCascadesOnDelete_E78` |
| 2 | AC-021.7 text stored only on the ANSWERED one-line comment, logs only ids and types | PASS | recorder guard `IssueAssistRecorderImpl.validateEvents`; CHECK `ck_issue_assist_event_text`; `AC_021_7_*` unit and IT tests |
| 3 | Edge 69 (storage half): repeated dedupe key records once | PASS (see finding 1) | `uq_issue_assist_event_dedupe` + `ON CONFLICT DO NOTHING`; IT `AC_021_6_dedupeIndexRecordsOnceAndAllowsMultipleNullDedupeKeys_E69` |
| 4 | Edge 76, 77, 78 | PASS | names from `AccountDirectory` at read time, SYSTEM = "T-Solve", REPORTER = "Reporter", unknown id null |

AC-021.1 to AC-021.5 show as uncovered in the trace below; they belong to later tasks, not this one.

## Checks requested

- **Changeset 075** — PASS. No `$$`, no `-- Rollback` comment lines; 7 single-line `--rollback` statements in a valid
  order (tables, index, constraints, columns). CHECKs, partial dedupe index, `ON DELETE CASCADE`, `ON DELETE SET NULL`
  on `resolver_id`, keys named `issue_assist_event_id` / `tracker_countdown_pause_id` (convention `<table>_id`; the
  design's `event_id` / `pause_id` were corrected), append-only comment: `ConventionGuardIT` 9/9 green. The design says
  "forward-only" and the file carries rollbacks anyway; harmless (071 does the same).
- **Transactions** — PASS. `record` is a concrete method on the `@Service` class annotated `@Transactional`; no
  interface default method, so no proxy bypass. Repository `@Transactional` methods join the caller's transaction.
  `IssueOutcomesImpl` reads are `readOnly = true`. The `clearAutomatically` modifying queries detach the entity, but
  the recorder reads only `getId()` before them.
- **Conditional updates** — PARTIAL. Countdown updates are conditional (`markCountdownPending`, `stopRunningCountdown`,
  `transitionCountdown`, `updateOutcomeIf`); outcome and resolver writes in the recorder are not (finding 1).
- **Privacy** — PASS. Logs carry issue key, type, outcome, resolver id; exceptions never echo `text`
  (`AC_021_7_refusesTextOnNonAnsweredEvent_E76` asserts the message and the captured output). Residual: finding 5.
- **`AccountDirectory`** — PASS. `findById` includes deactivated accounts, so a removed Account keeps its name; one
  lookup per distinct id per call (map cache).
- **ReviewStorageIT** — PASS. Adding `075-tracker-issue-assist` to the stripped includes of the "master before the
  project UUID" scenario follows 071 and 073; 4/4 green. Not a hidden test weakening.
- **backend/AGENTS.md** — pass with Low notes (findings 3, 4).

## Traceability
```
  ✗ AC-021.1 .. AC-021.5  no test (later tasks, not part of Task 24)
  ✓ AC-021.6  IssueAssistRecorderImplTest, IssueOutcomesImplTest, SuggestionResultRepositoryIT
  ✓ AC-021.7  IssueAssistRecorderImplTest, SuggestionResultRepositoryIT
trace tracker (STORY-021): 2/7 acceptance criteria have a test
```
`sdd.ts trace` ran against the whole STORY-021; the two criteria of this task are covered by tests that check them.

## Issues

CRITICAL: none.

1. **HIGH** `backend/src/main/java/vn/tsolve/tracker/service/impl/IssueAssistRecorderImpl.java:46-52` — outcome and
   resolver are written by unconditional `updateOutcome` / `updateResolver`, independent of whether any event was
   inserted. A retried or late `record` (the case of edge row 69, where every event is skipped by dedupe) still
   overwrites newer state: a retried HANDED_OVER after a REASSIGNED event puts the default Resolver back; a retried
   COMMENTED + WAITING_FOR_REPORTER after the Reporter answered turns SOLVED_AUTOMATICALLY back into
   WAITING_FOR_REPORTER. The design (Data Model, row 93) requires conditional updates; `updateOutcomeIf` exists but is
   never used. The dedupe unit test (`AC_021_6_repeatedDedupeKeySkipsDuplicateEvent_E69`) passes an outcome and never
   checks that it was not applied, so it hides the gap.
   Fix: when `events` is non-empty and every `insertIfAbsent` returned 0, return without touching outcome, resolver or
   countdown (the call is a replay); or apply outcome and resolver only after the first inserted event. Add a unit test
   and an IT case: a replay with a changed outcome leaves the stored outcome and resolver unchanged.
2. **MEDIUM** `SuggestionResultRepository.java:70`, `IssueAssistRecorderImpl.java:70,79` — `markCountdownPending` applies
   only when `countdown_state IS NULL`. The design says a COMMENTED event "sets the countdown to PENDING from its time".
   After STOPPED or FINISHED (a REOPENED issue, then a new Automatic comment) a new COMMENTED never restarts the
   countdown. Either restart from STOPPED/FINISHED (and reset `reminded_at`, `countdown_attempts`) or record the
   narrowing in the design. Judgment call, see below.
3. **LOW** `SuggestionResultRepository.java:56,81` — `updateOutcomeIf` and `transitionCountdown` have no caller in main
   code (Tasks 32/35 will use them), and `transitionCountdown` takes states as `String` while the outcome is an enum.
   AGENTS §9 "no unused code": acceptable only because the task lists them; they are tested in the IT.
4. **LOW** test names — `AC_021_6_recordsOutcome...` puts the AC id first; AGENTS §2 gives `behaviorName_AC_003_2`.
   `sdd.ts trace` still finds them. Rename on next touch.
5. **LOW** `075-tracker-issue-assist.sql:47-48` / `IssueAssistRecorderImpl.validateEvents` — the recorder does not check
   the length of ANSWERED `text` (500) or `reason` (40); Postgres refuses a longer value and the whole `record` rolls
   back, including the outcome change (the "value too long" error does not echo the value). Validate lengths in the
   recorder; also reject an `ACCOUNT` actor without `actorAccountId`.

## Assumptions made
- AC-021.1 to AC-021.5 are out of this task's scope (later tasks); their ✗ rows are not a MISSING finding here.
- The OD10 option (b) columns (`confidence` ... `best_ticket_id`) are in the changeset as the card says.
- Finding 2 is a judgment call the spec does not settle: whether a COMMENTED after STOPPED/FINISHED restarts the
  countdown. Proposed status: `issue-assist-timeline` to `fixing`.

## Test Report
`mvn -B verify -Dtest='IssueAssistRecorderImplTest,IssueOutcomesImplTest' -Dit.test='ConventionGuardIT,SuggestionResultRepositoryIT,ReviewStorageIT'`:
unit 14/14, IT 29/29 (ConventionGuardIT 9, ReviewStorageIT 4, SuggestionResultRepositoryIT 16), BUILD SUCCESS, Spotless
check included. Full report: `task-24-issue-assist-timeline-test-report.md`. The developer's full verify was not
re-run; the code is unchanged since the PR head `89de1e4f`.
