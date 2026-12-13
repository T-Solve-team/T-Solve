---
module: ticket-review
feature: review-whole-company
task: 26
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 26: review-whole-company

## Summary
Independent review of AC-016.3, AC-016.4, AC-016.5 and the 400 half of AC-016.7 at `main` `f6fcd12c` (PR #455, KAN-547). `ApproveRequest.useForWholeCompany` uses `StrictBooleanDeserializer` (only JSON true, false or null). `decide(APPROVED, …, wholeCompany)` widens each approved Ticket of scope DEPARTMENT to COMPANY in the approval's transaction and leaves PROJECT and COMPANY alone. `ApproveDialog` replaces the Approve confirmation in the queue and in Ticket Detail, opens unchecked, and disables the box with "Restricted in Jira: this Project only" while every selected Ticket is PROJECT scoped. All four criteria are implemented and tested. Targeted tests: 16 backend (7 unit, 9 integration) and 2 frontend, 0 failures. No Critical or High finding; one Medium and three Low findings. **Verdict: pass.** The earlier combined review (`task-25-26-review-update-version-whole-company-review.md`) agrees; its notes N2 to N4 are repeated where they still apply.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.3: `TicketDecisionServiceImpl.java:130-136` calls `widenScope()` only for `SolutionScope.DEPARTMENT`, after `transitions.move` and before the commit; PROJECT and COMPANY Tickets are skipped. AC-016.4: `Boolean.TRUE.equals(body.useForWholeCompany())` (`ReviewDecisionController.java:52`) makes false, null and absent the same. AC-016.5: `ApproveDialog.tsx:34-43` resets the field to false on every open and `onConfirm(!allProjectScoped && …)` stops a disabled box from sending true. AC-016.7 (400): `StrictBooleanDeserializer.java:15-27` refuses strings and numbers through `handleUnexpectedToken`, and the IT shows 400 with no change. |
| Completeness | pass | AC-016.3 to .5 and the 400 half of .7 are implemented; E3, E4, E5 and E24 map to tests. The contract (`ApproveTicketsRequest.useForWholeCompany`, `solutionScope` on the queue item) is in `tsolve-api.yaml` and the generated client has no diff. |
| Correctness | pass | 16/16 backend and 2/2 frontend tests, spotless, typecheck, eslint and prettier pass. |
| Integration | pass | `ApproveRequest` is shared by approve, send-back, unpublish and re-publish, so those endpoints also accept `useForWholeCompany` and ignore it (Low 2). The widening happens before commit, so the AFTER_COMMIT embedding listener sees COMPANY. Authorization (`validateScope` against the managed Projects) runs before any change. |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-016.3 | PASS | `ReviewWholeCompanyIT.widensOnlyDepartmentTicketsWhenUseForWholeCompanyIsTrue_AC_016_3_E3` (DEPARTMENT, COMPANY and PROJECT in one batch) |
| 2 | AC-016.4 | PASS | `leavesScopeUnchangedWhenUseForWholeCompanyIsFalseNullOrAbsent_AC_016_4_E4` (3 cases) |
| 3 | AC-016.5 | PASS | `ApproveDialog.test.tsx` (opens unchecked, resets on reopen; disabled with the Jira explanation when all are PROJECT) |
| 4 | AC-016.7 (400) | PASS | `refusesNonBooleanUseForWholeCompanyWith400AndChangesNothing_AC_016_7_E4` (`"true"`, `"false"`, `1`, `0`); `StrictBooleanDeserializerTest` (7 cases) |

## Traceability
```
  ✓ AC-016.3  backend/src/test/java/vn/tsolve/review/ReviewWholeCompanyIT.java
  ✓ AC-016.4  backend/src/test/java/vn/tsolve/review/controller/StrictBooleanDeserializerTest.java, backend/src/test/java/vn/tsolve/review/ReviewWholeCompanyIT.java
  ✓ AC-016.5  frontend/src/features/review/components/ApproveDialog.test.tsx
  ✓ AC-016.7  backend/src/test/java/vn/tsolve/review/controller/StrictBooleanDeserializerTest.java, backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java, backend/src/test/java/vn/tsolve/review/ReviewWholeCompanyIT.java
trace ticket-review (STORY-016): 7/7 acceptance criteria have a test
```

## Issues

No Critical or High finding.

1. **MEDIUM (test depth, E5): the stale-batch test does not prove a rollback after the scope change.** `ReviewWholeCompanyIT.java:182-206`. The REJECTED Ticket fails in `validateBatch` before `widenScope()` runs, so the test shows "no partial write" but not that a widened scope is rolled back when a later step fails. Fix: add a case where `audit.record` (a `@MockBean`) throws after the widening, and assert the scope is still DEPARTMENT.
2. **LOW (contract): the shared `ApproveRequest` accepts `useForWholeCompany` on send-back, unpublish and re-publish** (`ReviewDecisionController.java:145-149`). The value is ignored, but a non-boolean there returns 400. Fix: a separate request type for approve, or document it in the OpenAPI text.
3. **LOW (audit, N4): the widening leaves no trace.** `TicketDecisionServiceImpl.java:130-136` writes the same APPROVE audit entry with or without the box. The spec is silent; a Project Manager widening a Solution to the whole company changes who can read it, so consider `details` (`scope: DEPARTMENT→COMPANY`) after a spec decision.
4. **LOW (i18n, N2): `ApproveDialog.tsx` hard-codes "Approve", "OK", "Use for the whole company" and "Restricted in Jira: this Project only".** The spec quotes the last two literally and no MSG id exists, so this is accepted; add catalog entries if the team wants one place.

Assumptions made (no user available):
- The Approve dialog also opens for a single Ticket (spec AC-002.3 was changed on main by PR #463 to match), so I did not treat it as scope creep.
- The `"false"` string case returns 400 as the spec asks (AC-016.7: "not a boolean").

## Test Report
See `task-26-review-whole-company-test-report.md`. Summary: backend `ReviewWholeCompanyIT` 9/9, `StrictBooleanDeserializerTest` 7/7; frontend `ApproveDialog.test.tsx` 2/2; spotless, typecheck, eslint, prettier and `generate:api` (no diff) pass.
