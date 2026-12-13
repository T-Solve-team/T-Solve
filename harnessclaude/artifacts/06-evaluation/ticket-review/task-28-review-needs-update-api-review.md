---
module: ticket-review
feature: review-needs-update-api
task: 28
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 28: review-needs-update-api (attempt 2)

## Summary
Attempt 1 failed on one High finding: the audit entry of Assign update used the action `ASSIGN_UPDATE`, while AC-018.2 and dashboard-audit AC-002.17 name `UPDATE_ASSIGNED` (BUG-461). Attempt 2 reviews the fix in branch `fix/KAN-548-ticket-review-update-assigned-audit` (`git diff origin/main...HEAD`, commit `9eb33fb9`, worktree `kan-548-audit`). The enum value, the call site, changeset 083, the OpenAPI text and the generated client now use `UPDATE_ASSIGNED`; `NeedsUpdateApiIT` expects it; `AuditActionRenameMigrationIT` tests the relabel and its rollback. The other six criteria were not touched and were re-checked through `NeedsUpdateApiIT` (25/25). The fix is complete and has real tests. The attempt 1 Medium and Low findings are not addressed and do not block. **Verdict: pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.2 now records `AuditAction.UPDATE_ASSIGNED`, target `TICKET`, the caller and `assigneeId` in details (`TicketDecisionServiceImpl.java:232`, `AuditAction.java:19`). AC-018.1 and AC-018.3 to AC-018.7 are unchanged and pass. |
| Completeness | pass | No `ASSIGN_UPDATE` remains outside the historic changesets 072, 077, 079 and the migration test (grep of `backend/src`, `frontend/src`, `frontend/openapi`). The OpenAPI description and `generated/review/review.ts` match. |
| Correctness | pass | `NeedsUpdateApiIT` 25/25 and `AuditActionRenameMigrationIT` 6/6, run here. Changeset 083 passed on a real database in those runs. |
| Integration | pass | Changeset 083 follows the pattern of 079: widens the check constraint with both names, switches the append-only trigger `audit_log_entry_no_update_delete` off only for the relabel inside the changeset transaction, relabels `ASSIGN_UPDATE` rows, re-enables the trigger, then narrows the constraint to `UPDATE_ASSIGNED` only. The rollback restores both names and the old rows. `AuditAction` is read by the audit screen and the audit constraint, which now agree with dashboard-audit AC-002.17. |

### Stage 1 — Spec compliance (changed criterion)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-018.2 | PASS | `NeedsUpdateApiIT.listsEligibleAssigneesAssignsReplacesAuditsAndExposesOnDetail_AC_018_2` asserts `eq(AuditAction.UPDATE_ASSIGNED)` (lines 445, 460, 510); `AuditActionRenameMigrationIT.relabelsAssignUpdateRows_BUG_461` and `rollsBackUpdateAssignedToAssignUpdate_BUG_461` |

AC-018.1, .3, .4, .5, .6 and .7 keep the PASS of attempt 1 (same tests, same result in this run for `NeedsUpdateApiIT`; `ReviewHistoryApiIT` was not re-run because the change does not touch it).

## Traceability
```
  ✓ AC-018.2  backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
trace ticket-review (STORY-018): 10/10 acceptance criteria have a test (attempt 1 output; no test file added or removed for the other criteria)
```

## Issues

No Critical or High finding. Findings of attempt 1 that remain open, none blocking:

1. **MEDIUM (performance): the list reads every Needs update Ticket of the managed Projects, asks triage for the wrong-mark count of each one, and only then sorts and pages in memory.** `TicketReviewReadServiceImpl.java:259-266` and `:302`. Fix: page first, then call `wrongMarkCount` for the rows of the page. No performance requirement in the spec, so it does not fail the task; it should be fixed before large Workspaces use the tab.
2. **LOW (N+1): the assignee picker runs `mayOpen` once per eligible account** (`TicketReviewReadServiceImpl.java:271-286`; the code comment names the fix).
3. **LOW (consistency): `stillRight` checks the reason length before stripping it** (`TicketDecisionServiceImpl.java:240-243`); acceptable under AC-018.4.
4. **LOW (merge note): after changeset 083 the constraint refuses `ASSIGN_UPDATE`.** Any open branch that still records that action fails at run time. The grep shows none on this branch; check open branches before merging.

Assumptions made (no user available):
- I did not re-run the 915 unit tests the developer reports; the change to unit-tested code is a rename, and the integration tests that exercise the audit constraint (`AuditLogEntryIT`, `AuditRecordingIT`, `TenantAuditLogIT`, `ConventionGuardIT`, `RegistryChangelogIT`, `UpdateSolutionAuditIT`) passed in the same Maven run.
- BUG-461 is marked Fixed by the branch; the person who found it closes it after the merge.

## Test Report
See `task-28-review-needs-update-api-test-report.md`. Summary: `NeedsUpdateApiIT` 25/25, `AuditActionRenameMigrationIT` 6/6, plus 53 other audit and changelog integration tests, 0 failures.
