---
module: dashboard-audit
feature: outcomes-update-source
task: 15
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: dashboard-audit — Task 15: outcomes-update-source (BUG-460, KAN-547)

## Summary
The change meets the reworded AC-004.8. `findOutcomeCounts` now counts the APPROVED, REJECTED and CHANGES_REQUESTED
decisions on tickets of source `SOLUTION_FORM` or `UPDATE`, and counts as approved by `created_at` only tickets of source
`JIRA_IMPORT`, `CSV` or `MANUAL`. This is the exact set of `TicketSource.isReviewed()` for the decisions part, and its
complement (the other three enum values) for the imports part, so every ticket source falls in exactly one part and an
Update ticket is never both. Spec (AC-004.8 plus changelog row), `design.md` query note, the Task 15 entry and the
BUG-460 row agree with the code. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `DashboardRepository.java:133` `t.source in ('SOLUTION_FORM', 'UPDATE')`; `:142` `t.source in ('JIRA_IMPORT', 'CSV', 'MANUAL')`. Decision values, period, scope filter and the per-day / per-Project grouping are unchanged. |
| Completeness | pass | The only dashboard query that tests ticket source is this one (grep of `backend/src/main/java/vn/tsolve/analytics`: two hits, lines 133 and 142). Pending review / Expired counts (`findTicketStatusCounts`), coverage and feedback do not use `source`. |
| Correctness | pass | `DashboardOutcomesIT` 10 tests, 0 failures, re-run by me (see Test Report). The new test fails against the old query by construction (the old decisions filter drops UPDATE; the old imports filter adds the UPDATE ticket as APPROVED on its creation day). |
| Integration | pass | Consistent with ticket-review AC-016.1 ("a Ticket of source Update as a Solution Form ticket"), `TicketSource.isReviewed()` and `TicketDecisionRepository.java:22` (same `('SOLUTION_FORM', 'UPDATE')` pair). No API shape change; no frontend change needed. |

## Stage 1 — Spec compliance (AC-004.8)

| # | Part of AC-004.8 | Status | Evidence |
|---|------------------|--------|----------|
| 1 | Decisions APPROVED / REJECTED / CHANGES_REQUESTED on Solution Form or Update tickets | PASS | `DashboardRepository.java:133-134`; test: rejected UPDATE counts 1 rejected on the review day; a CHANGES_REQUESTED then APPROVED on a published UPDATE count 1 and 1 |
| 2 | Plus as approved the tickets of source Jira import, CSV, Manual by `created_at`; an Update ticket never counted this way | PASS | `:142-143`; test: MANUAL ticket in `appLower` counts 1 approved; the two UPDATE tickets add no approved on `created_at` (day 1 shows 1 approved only from the MANUAL ticket) |
| 3 | Per day with zeros, per Project | PASS | Test asserts 3 `DayOutcome` rows and both `ProjectOutcome` rows, in the all-scope and the single-Project scope |
| 4 | Approval rate approved / all three, null at zero | PASS | Test: 2 / 4 = 0.5 (all scope) and 1 / 3 (Project APP), as the decisions on Update tickets are now in the denominator |
| 5 | Current Pending review / Expired counts | PASS | Unchanged code, asserted 0 / 0 in the test |

Arithmetic of the new test checked by hand: approved = UPDATE approve (day 3) + MANUAL import (day 1) = 2; rejected 1;
changes requested 1; rate 2/4. Project APP: approved 1, rejected 1, changes 1, rate 1/3. Correct.

## Cross-checks asked for
- **Other queries treating `source <> 'SOLUTION_FORM'` as imports:** none left. `grep` over `backend/src/main` finds no
  `source <>` / `source !=`; the other `source` filters (`TicketRepository` 267 `= 'SOLUTION_FORM'` for the Jira issue's
  Solution Form ticket; 310-349 `in (SOLUTION_FORM, ...)`; `TicketDecisionRepository:22`) belong to ticket-repository /
  ticket-review and are not dashboard figures.
- **Frontend formula catalog:** `frontend/src/features/knowledge-dashboard/catalog.ts` has 12 formulas (solved
  automatically, MTTR, hours saved, chatbot deflection, ...); none describes the Solution outcomes, and a grep of the
  feature for "other than the Solution Form", "imported" and "created manually" finds nothing. `OutcomesSection.tsx`
  shows Approved / Rejected / Changes requested with no source wording. The generated OpenAPI client has no such text.
  No frontend contradiction.
- **Other ACs in `DashboardOutcomesIT`:** `AC_010_5` (an imported CSV ticket with an APPROVED decision counts once)
  still holds: a CSV ticket is not in the decisions part, so only the imports part counts it; the test passes. The
  other AC-004.8 tests (restrict to Department / Project, send-back ignored, empty days) pass.
- **Spec text elsewhere:** grep of `harnessclaude/artifacts/03-modules`, `04-plans` and `docs` for "other than the Solution
  Form" / "source other" finds no leftover old wording; the design note is updated.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace dashboard-audit STORY-004` (AC-004.8 line):
```
✓ AC-004.8  backend/src/test/java/vn/tsolve/analytics/DashboardOutcomesIT.java
```

## Issues
No blocking issues.

Informational (does not block):
1. `DashboardRepository.java:133,142` — the two source lists are string literals, duplicating `TicketSource.isReviewed()`;
   a new `TicketSource` value would need an edit here by hand and a value on neither list would drop silently out of
   the figures. Fix (optional): a one-line comment naming `isReviewed()` above the two filters, or a test that iterates
   `TicketSource.values()` and checks each lands in exactly one part. Same literal pair already exists in
   `TicketDecisionRepository:22`, so this follows the codebase's style.
2. The pre-existing `DashboardOutcomesIT.countsDecisionsAndImportsPerDayAndProject_AC_004_8` does not use an UPDATE ticket,
   so only the new test covers it; acceptable, the new test also covers the two scopes.

## Assumptions made
- I treat the BUG-460 spec edit as approved by the user (the card says so and `harnessclaude/approvals.json` is in the diff);
  I did not re-verify the approval hash.

## Test Report
- `D:/apache-maven-3.9.9/bin/mvn -q -o verify -Dit.test=DashboardOutcomesIT -Dtest=NoSuch ...` (spotless skipped, full
  `mvn verify` not re-run: the card gives 184 analytics tests, 0 failures, and no code changed since commit 017f931a):
  `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0` in `DashboardOutcomesIT` (includes
  `countsReviewDecisionsOfUpdateTicketsAndNoImport_AC_004_8_BUG_460`). Log:
  `C:/Users/anime/AppData/Local/Temp/claude/s/943146933467/scratchpad/dash.log`.
- Frontend not touched, so no frontend run.
