---
module: tracker
feature: issue-reassign
task: 28
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 28: A Project Manager reassigns the Resolver (PR #491, 175e05e3)

## Summary
Meets AC-021.3 and AC-021.4, plus the AC-021.5 refusal path. The controller makes one service call. The endpoint has
`@PreAuthorize`. The service checks in this order: row lookup, caller is a PM of the Issue's Project, target is a
Resolver of it, then the Jira assign, then the record. The class is not `@Transactional`. A refusal touches nothing:
no Jira call, no recorder, no notifier. No blocking finding; three informational items.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-021.3: `IssueAssistActionsImpl.java:124-127` assigns in Jira, then records REASSIGNED (actor PM, new, previous). AC-021.4: `:93-103` throws REFUSED (403 MSG08) before any Jira call or store. AC-021.5: `:113-130` records REASSIGNED + ACTION_FAILED and tells the PMs; returns 204. |
| Completeness | pass | OpenAPI path, `ReassignRequest`, controller, `IssueAssistActions` with `reassign` only, `IssueAssistActionException(Failure)` extending `MessageCodeException` (no module handler). No unrelated changes. |
| Correctness | pass | 33 targeted tests (15 service + 18 controller) 0 failures, re-run by me. Ordering is asserted with `InOrder`. A test asserts the class is not `@Transactional`. |
| Integration | pass | Path, body, 204 and status codes match the Interface Contracts row. The controller is under `/api/v1/issue-assist`, with `@Pattern` on the key and `@Valid` on the body, so the GlobalExceptionHandler yields MSG06 / MSG01. |

Security: IDOR is closed. The Project comes from the stored row (`row.getProjectId()`), not from the request. A PM
of another Project is refused (test `refusesWhenCallerIsNotProjectManagerOfIssueProject_E74_AC_021_4`). The target
is checked against the same Project's Resolvers, so a cross-Project or cross-Workspace Resolver is refused. The
actor is taken from the session principal. Logs carry only the key, the project id, a reason code and the status.
The exception carries no cause or Jira body. `jira_issue_key` is UNIQUE, so the lookup is unambiguous.

## Traceability
```
✓ AC-021.3  IssueAssistReassignTest, IssueAssistResolverControllerTest
✓ AC-021.4  IssueAssistReassignTest, IssueAssistResolverControllerTest
✓ AC-021.5  (Task 28 tests plus earlier ones)
```
Every test name ends with the AC id (`..._E74_AC_021_4`).

## Issues (informational, none blocking)
1. `IssueAssistActionsImpl.java:88-91` — the unknown key returns 404 before the PM check, so any PM can tell whether
   a key exists in another Project (404 vs 403). This follows design rows 74 and 75, and the keys are not secret in
   the Workspace. Optional: return 403 for an unknown key too, which needs a design change. Low.
2. `IssueAssistActionsImpl.java:113-130` — on AC-021.5 the code sets the stored `resolver_id` to the target even
   though Jira refused, and 204 is returned. I read "keep the Resolver in T-Solve" as it is read for the hand-over
   (Task 27), so this is consistent. Note that T-Solve and Jira then differ until a retry. Judgment call, see below.
3. `IssueAssistActionsImpl.java:124-127` — if the recorder fails after a successful Jira assign, Jira and T-Solve
   differ. This is inherent to "Jira outside a transaction"; a retry sets the same assignee. Low.

No Critical or High finding.

## Assumptions made
- AC-021.5 "keep the Resolver in T-Solve" is read as "record the target as the Resolver in T-Solve", as in the
  hand-over. If the spec owner means "keep the previous Resolver", this implementation would need to change
  (`recorder.record(..., resolverId = null, ...)` on the failure path).
- A global PM-role gate (`@PreAuthorize`) comes before the per-Project check. ADMIN alone gets 403 MSG08 (tested);
  that matches AC-021.4 ("principal is a Project Manager").

## Test Report
Command: `mvn -q -B test -Dtest=IssueAssistReassignTest,IssueAssistResolverControllerTest`
(`mvn.cmd` from `D:\apache-maven-3.9.9`). Result: IssueAssistReassignTest 15 / 0 failures,
IssueAssistResolverControllerTest 18 / 0 failures. The developer's full verify (frontend checks, backend unit 57,
IT 2) is on the card; the code is unchanged since (HEAD 674b2ee5 only adds harness tracking). Full verify not re-run.
