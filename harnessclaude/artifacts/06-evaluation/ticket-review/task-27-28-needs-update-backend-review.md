---
module: ticket-review
feature: review-needs-update-signals, review-needs-update-api
task: 27, 28
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-review — Tasks 27 and 28: Needs update signals and API (PR #454, KAN-548)

## Summary
Range `origin/main...HEAD` (3 feature commits, up to date with main). Signal service, listener, four endpoints,
Review History mapping, changeset 072 and the D47 button match STORY-017/018 and the OpenAPI already on main.
No blocking finding. Verdict: MERGE.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Counting since last STILL_RIGHT (`findLastStillRightAt`, `updated_at > since`); helpful rate strict `<` with `total >= min`; wrong marks use `max(since, now - days)` and a distinct Resolver set; rate signal first, then marks, one `moveToNeedsUpdate` (one decision) per check; Published only (AC-017.4). |
| Completeness | pass | AC-017.1-017.8, AC-018.1-018.7 covered; frontend AC-018.8-018.10 belong to task 29. |
| Correctness | pass (not re-run here) | `mvn` is not on PATH in this session, so backend suites were not run by the reviewer; developer reports 433 unit + 94 IT green, CI runs the full suites. Code unchanged since. |
| Integration | pass | `check` is `REQUIRES_NEW` behind an `AFTER_COMMIT` listener that catches RuntimeException and logs only UUID + exception class (AC-017.7); row lock via `lockForReview` serialises concurrent checks and assign vs Still right; 072 numbering follows main (070, 071); rollback restores exactly 071's list; env vars in `application.yml` (blank default) and `.env.example`; frontend change minimal. |

## Traceability
`sdd.ts trace ticket-review STORY-017 STORY-018`: 18/18 acceptance criteria have a test (AC-017.1-017.8 in
NeedsUpdateSignalServiceImplTest / NeedsUpdateSignalIT / NeedsUpdateDefaultsTest; AC-018.1-018.7 in NeedsUpdateApiIT and
ReviewHistoryApiIT; AC-018.8-018.10 frontend, task 29). Tests carry E-numbers (E7-E11, E14-E20).

## Issues (non-blocking)
1. `TicketReviewReadServiceImpl.needsUpdate` - loads every Needs update row of the managed Projects, calls the
   wrong-mark port once per row, then sorts and pages in memory. Fine with the stand-in and small lists; once triage
   implements `SuggestionWrongMarks` this is N calls per page request. Fix: page first (or batch the port) when triage lands.
2. `StandInNeedsUpdateThresholds` / `StandInSuggestionWrongMarks` are plain `@Component`s; the real adapters will make
   two beans of one port (ambiguity at start). Add `@ConditionalOnMissingBean` or remove the stand-in in the same PR as the adapter.
3. No production code publishes `TicketRatingChangedEvent` / `SuggestionMarkedWrongEvent` yet (only the IT does); the
   signals are inert until `search` and `triage` publish them. Expected per D-R4/D-R5; track it in the plan.
4. `TicketDecisionServiceImpl.stillRight` duplicates `TicketReportService.confirmStillRight` (same lock, check,
   move, decision). Two code paths can drift; consider delegating.
5. `TicketDecisionRepository` history filter now also admits `source = 'UPDATE'` for every decision, not only
   NEEDS_UPDATE/STILL_RIGHT. Consistent with AC-016.1 but not named in AC-018.6; confirm it is intended.

## Test Report
- Trace: 18/18 (above). Backend suites not executed by me (no `mvn`/`mvnw` in this environment); relied on the
  developer's result in the PR and on CI, with the code read in full. The frontend change is 2 lines plus one test
  (AC-013.13, D47) and uses the generated `updateAssigneeId` field.
