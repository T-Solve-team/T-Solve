---
module: ticket-repository
feature: solution-scope
task: 34
verdict: pass
attempt: 2
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 34: Solution scope on import and on Ticket Detail

Code: squash commit `6174ef76` (PR #449, `6174ef76^..6174ef76`), reviewed as it is on `main` at `dbcbe841`. Judged
against the current approved spec, including the 2026-12-08 change. Story: STORY-011 (AC-011.2 to AC-011.6; AC-011.1
is Task 33's).

## Previous attempts
- **Attempt 1 (pass):** AC-011.1 to AC-011.6 met; no blocking issue; `widenScope()` on a COMPANY ticket is a no-op
  (accepted). The PR verdict was held by Task 33's attempt-1 Issue 1, now fixed.

## Summary
AC-011.2 to AC-011.6 are met on `main`. The Jira pull asks for `security` and stores `has_security_level` per preview
row; Finish saves PROJECT only for a Jira row with a level, everything else (other Jira rows, CSV, manual) DEPARTMENT;
`Ticket.widenScope()` refuses PROJECT with MSG06 (409 by `GlobalExceptionHandler`); Ticket Detail returns
`solutionScope`; the web app shows "Department", "Whole company" or "This Project only". One spec drift is recorded
below (non-blocking 1): the 2026-12-08 change made AC-008.1 scope-aware, and an IT added by this task asserts the old
rule. That change is planned as Task 39; see "Assumptions made".

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `JiraRestIssueSource.java:47` FIELDS includes `security`, `:165` `fields.hasNonNull("security")` (AC-011.2); `JiraImportServiceImpl.java:165-173` → `ImportPreviewRow.jiraIssue(…, hasSecurityLevel)`; `ImportConfirmServiceImpl.java:396-397` PROJECT only for `isJira && hasSecurityLevel`, `Ticket.manual` / `imported` default DEPARTMENT (AC-011.3); `Ticket.java:273-278` `widenScope()` MSG06 on PROJECT (AC-011.4); `TicketReviewView.Detail.solutionScope` via `TicketReviewMapper`, OpenAPI `ReviewTicketDetail.solutionScope` (AC-011.5); `SolutionScopeTag.tsx`, `TicketDetailPage.tsx:29`, `ReviewTicketContent.tsx:91-99` (AC-011.6) |
| Completeness | pass | All Task 34 files and tests present. `TicketReviewReadServiceImpl.java` not changed for scope beyond the mapping (planned: access stays AC-008.1, T9) |
| Correctness | pass | Not re-run locally; CI green on the code now on `main` (see Test Report). No CRITICAL finding |
| Integration | pass | ticket-review's approve-for-whole-company (`TicketDecisionServiceImpl.java:129-135`) widens only DEPARTMENT tickets, so it never trips AC-011.4 on a PROJECT ticket; review queue rows carry `solutionScope` and the queue page uses it (`ReviewQueuePage.tsx:61`); `Ticket.newVersion` copies the scope (D48) |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-011.2 | PASS | `JiraRestIssueSourceTest.readsWhetherEachIssueHasAJiraSecurityLevel_AC_011_2` (+ `fields` query param asserted at :126); `SolutionScopeImportIT.storesSecurityLevelOnJiraPreviewRows…` |
| 2 | AC-011.3 | PASS | `SolutionScopeImportIT.storesSecurityLevel…AndSavesProjectOrDepartmentOnFinish…`, `savesDepartmentScopeForCsvAndManualImports_AC_011_3` |
| 3 | AC-011.4 | PASS | `SolutionScopeTicketTest.refusesWideningProjectScopeWithMsg06AndChangesNothing_AC_011_4` (entity level; MSG06 → 409 by the global handler) |
| 4 | AC-011.5 | PASS | `SolutionScopeDetailIT.returnsSolutionScopeInTicketDetailForAllThreeScopes_AC_011_5` |
| 5 | AC-011.6 | PASS | `SolutionScopeTag.test.tsx` (3 labels), `TicketDetailPage.test.tsx:124-129` |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-005 STORY-010 STORY-011 STORY-013`: `35/35 acceptance
criteria have a test`. AC-011.2 (JiraRestIssueSourceTest, SolutionScopeImportIT), AC-011.3 (SolutionScopeImportIT),
AC-011.4 (SolutionScopeTicketTest), AC-011.5 (SolutionScopeDetailIT), AC-011.6 (TicketDetailPage.test.tsx,
SolutionScopeTag.test.tsx). No uncovered criterion.

## Issues
No blocking issue for this task.

Non-blocking:
1. Spec drift after the 2026-12-08 change (AC-008.1 now scope-aware: COMPANY → any Department, PROJECT → Resolvers and
   PMs of its Project). On `main`, `TicketReviewReadServiceImpl.java:386-391` still applies the Department check to
   every Published / Needs update ticket, so a PROJECT-scope Solution is readable by everyone in the Department and a
   COMPANY one is refused outside it. `backend/src/test/java/vn/tsolve/ticket/assist/SolutionScopeDetailIT.java:109-116`
   (`keepsDepartmentAccessRuleForCompanyScopeTicketDetail_AC_011_5`) asserts 403 for a COMPANY ticket outside the
   Department — the opposite of current AC-008.1 — and is labelled AC-011.5, which it does not test. Fix (Task 39):
   implement `TicketOpenAccess.mayOpen`, invert or remove this test, and do not label it AC-011.5. Until Task 39 lands,
   restricted (Jira security level) Solutions are visible beyond their Project on Ticket Detail.
2. AC-011.4 is tested only on the entity; no test drives a request to 409. Today no endpoint can attempt to widen a
   PROJECT ticket (ticket-review skips them), so the entity test is the only reachable path. Add an HTTP-level test if
   an endpoint that sets scope is added.
3. `frontend/src/features/review/components/ReviewTicketContent.tsx:10-14` duplicates the labels of
   `frontend/src/features/tickets/components/SolutionScopeTag.tsx:4-8` (carried from Task 33 attempt 1).

## Assumptions made
- AC-008.1's scope-aware rule (spec change of 2026-12-08) is judged against Task 39, which the plan created for it, and
  not against Task 34, whose description kept AC-008.1 unchanged (T9). Under a stricter reading — "judge every merged
  code path against the current spec" — non-blocking 1 is a data-exposure gap (PROJECT Solutions readable Department-
  wide) and would fail this task. Open judgment call for the user: accept the pass and track it on Task 39, or fail
  Task 34 until Task 39 lands.
- Test evidence is GitHub CI, not a local run (no mvn/java/node on this machine), as the dispatcher directed; the user
  has not confirmed that CI evidence is enough. Coverage not collected; the spec sets no threshold.

## Test Report
See `task-34-solution-scope-test-report.md`. Suites not re-run locally; CI evidence: PR #449 run 48075545672 (all
backend and frontend jobs pass), PR #458 run 48132171286 (backend unit + 4 IT shards pass), PR #457 run 48126099588
(frontend checks + 4 test shards pass); no backend/frontend change on `main` after PR #458.

## User decision (2026-12-09)
Accepted as pass: the scope-aware AC-008.1 read rule for Ticket Detail is fixed in Task 39 (`scope-aware-ticket-detail`); `SolutionScopeDetailIT.keepsDepartmentAccessRuleForCompanyScopeTicketDetail_AC_011_5` must be inverted or removed there.
