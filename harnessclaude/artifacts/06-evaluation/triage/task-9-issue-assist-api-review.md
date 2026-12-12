---
module: triage
feature: issue-assist-api
task: 9
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 1  # progress.json currentIteration: 1
---

# Review: triage — Task 9: Issue Assist list, detail and duplicate action (backend, KAN-540)

## Summary
The change is the backend part of squash commit `cc1ef3c4` (PR #511, range `cc1ef3c4^..cc1ef3c4`): `backend/**`, `frontend/openapi/tsolve-api.yaml` and `frontend/src/shared/api/generated/**`. No triage backend file has changed on `main` since that commit. It adds `GET /api/v1/issue-assist`, `GET /api/v1/issue-assist/{issueKey}` and `POST /api/v1/issue-assist/{issueKey}/duplicate`. It also extends the read-only `SuggestionResultRecord` with the tracker's stored fields and declares two ports, `ReportedIssues` and `SourceTicketAccess`. Each port falls back to an empty, fail-closed default when no bean exists.

All eight backend criteria, AC-009.1 to AC-009.8, are implemented and traced. Edge cases E18 to E22 are each tested directly. PR #511 CI is green: 15 checks pass and 1 (infra) is skipped. The CI run includes the backend unit job and the four IT shards.

There is no Critical or High finding. One Medium finding remains: Employee visibility (T7, by reporter email) has no data source yet, so in production an Employee sees an empty list. This depends on the tracker (KAN-544). I accepted it as a pending dependency (see Assumptions). Five Low/Nit findings follow. None of them blocks.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-009.1:** `list` builds one specification: Projects managed by a PROJECT_MANAGER (`ManagedProjects.of`, the AC-003.1 rule), OR Projects where a TICKET_RESOLVER is a `MEMBER` and `ProjectRoles.isResolver`, OR issue keys from `ReportedIssues`. It sorts by `createdAt` desc then issue key, with page 0 and size 20 by default and size limited to 1..100. A user with no Project and no reported key gets an empty page and no query runs. **AC-009.2:** the summary carries issueKey, `jiraIssueUrl` (the shared `issueUrl`, as in AC-003.5), project id and key, createdAt, classification, complexReason, confidence, possibleDuplicateKey, outcome (tracker `IssueOutcome`) and the Resolver's `fullName` through `AccountDirectory.findByIds`. **AC-009.3:** the filters are ANDed; the date pair reuses `SuggestionResultServiceImpl.range` (Asia/Ho_Chi_Minh whole days). **AC-009.4:** the detail adds `suggestedSolution`; the sources the caller may see (Tickets through `SourceTicketAccess`, titled by the port; Wiki through `WikiDocumentAccess`); `restrictedSourceCount = stored − visible`; the Possible duplicate with similarity and link; the wrong marks (one per Resolver); the tracker timeline; and `actions`. **AC-009.5:** the detail is looked up through the same visibility specification, so a hidden issue and a missing row both give 404 MSG04. **AC-009.6:** 401 comes from `@PreAuthorize("isAuthenticated()")`. A malformed `outcome`, `classification`, `projectId`, `page` or `size` gives 400 MSG06, and bad date-pair rules give 400 MSG39. A `projectId` outside the managed and Resolver Projects gives 403 MSG08. **AC-009.7:** CONFIRM calls `confirmDuplicate(issueKey, duplicateKey)` and DISMISS calls `dismissDuplicate(issueKey)`. The service is not `@Transactional`. The tracker checks whether the Automatic comment is eligible. **AC-009.8:** a caller who is not a Resolver gets 403 MSG08 and a row with no duplicate gets 409 MSG06; in both cases the tracker is never called. A tracker `JIRA_REFUSED`, `LINK_TYPE_MISSING` or `JIRA_UNAVAILABLE` becomes 502 MSG06, and the reason stays on the tracker timeline (E21). |
| Completeness | pass | AC-009.1–009.8 are implemented, and the task's files match the task list. Two files differ: `NoSourceTicketAccess` was replaced by an inline `ObjectProvider` default, and `ReportedIssues` was added. Both changes are recorded in the design diff of the same commit. E18 (another reporter's issue, 404) is covered by the service test and `IssueAssistQueryIT`. E19 (`projectId` not visible, 403) is covered by the service test. E20 (no `SourceTicketAccess` bean, so every Ticket is restricted and counted) is covered by an `ApplicationContextRunner` test. E21 (502 MSG06 with the reason on the timeline) is covered by the service and controller tests. E22 (legacy rows listed with nulls and dropped by the outcome/classification filters) is covered by the IT against the real schema. For Employee visibility see Issue 1. |
| Correctness | pass | PR #511 CI shows 15 checks passing and 1 skipped (backend-tests unit, it-keycloak-a/b and it-other-a/b; frontend checks and tests; gitleaks; pr-title). `sdd.ts trace triage STORY-009` reports 11/11. Following the team rule, I ran no local Maven or npm. The OpenAPI schemas match the DTOs: `IssueAssistDetail` unwraps the summary fields, and the outcome enum matches `IssueOutcome`. |
| Integration | pass | It uses the tracker's `IssueOutcomes.timeline` and `IssueAssistActions` as they exist on `main`. `IssueAssistActionsImpl` is idempotent on a repeated confirm or dismiss and records ACTION_FAILED before it throws. The `IssueAssistActionException.Failure` cases are mapped exhaustively in a switch. Identity's `ProjectRoles.isResolver` (T6) and `ProjectMembershipLookup` are used as the identity module exposes them. `SuggestionResultRecord` stays `@Immutable`, so triage writes nothing to the tracker table (Non-Functional 4). The generated client was produced from the edited spec in the same commit, and the CI `frontend-checks` job (which includes the `generate:api` diff check) passes. |

## Traceability

```
  ✓ AC-009.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.3  backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.4  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.5  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.6  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-009.7  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-009.8  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java
  ✓ AC-009.9  frontend/src/features/triage/pages/IssueAssistPage.test.tsx, frontend/src/features/triage/hooks/issue-assist-filters.test.ts
  ✓ AC-009.10  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.11  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-009): 11/11 acceptance criteria have a test
```

AC-009.9–009.11 belong to the frontend feature `issue-assist-screen` (Task 10), which this review does not evaluate. The `AC-004.5` warning comes from an older test and is outside this task.

## Issues

1. **Medium — Employee visibility (T7) has no data source yet.** `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistServiceImpl.java:229-234`. Reporter visibility comes only from the optional port `ReportedIssues`. No bean implements it, and no table or entity on `main` stores a reporter email (`grep reporter_email|reporterEmail` in `backend/src/main` finds nothing). So in production an Employee sees an empty list and gets 404 on every detail. AC-009.1 therefore holds for Project Managers and Resolvers only, until tracker KAN-544 provides the port. The behavior fails closed and the dependency is recorded in the design. Suggested fix: no triage code change now. Track KAN-544, and add a context or IT check when the tracker bean lands.
2. **Low — one `isResolver` query per membership on every request.** `IssueAssistServiceImpl.java:219-225`, with a repeat at `:159`. `visibleProjects` calls `projectRoles.isResolver` once for each MEMBER membership, on every list and detail call. Suggested fix: filter in one query, for example `ProjectRolesRepository` returning the caller's MEMBER Projects with the ACTIVE check. Or rely on `ProjectMembershipLookup` already being ACTIVE-scoped and drop the per-Project check.
3. **Low — the reporter key set is an unbounded `IN` list.** `IssueAssistServiceImpl.java:125,145` with `SuggestionResultRecordRepository.java:67-69`. Every list and detail call loads all keys the reporter ever filed and sends them as an `IN (...)` parameter. Design TP2 and line 531 planned a column predicate, `lower(reporter_email) = lower(:email)`. Suggested fix: when the tracker stores the reporter email (KAN-544), map it on `SuggestionResultRecord` and use the column predicate. Then update design.md line 531, which no longer matches the port-based code.
4. **Low — two Resolver tests in one flow.** List and detail visibility need the TICKET_RESOLVER Role plus `isResolver` (`:219-224`). `decideDuplicate` (`:190`) and `canDecideDuplicate` (`:159`) use `isResolver` alone. An account with a MEMBER membership but without the TICKET_RESOLVER Role can therefore POST a duplicate decision for an issue it cannot see. This matches T6 literally (`ProjectRoles.isResolver`), so it is not a spec breach. It is recorded as a judgment call.
5. **Nit — a decision on an already-decided duplicate.** `IssueAssistServiceImpl.java:193-203` does not check `duplicateDecision`. The tracker returns silently, so a second CONFIRM, or a DISMISS after a CONFIRM, answers 204 and does nothing (`tracker/service/impl/IssueAssistActionsImpl.java:162,234`). The spec is silent on this. The UI hides the action through `actions.canDecideDuplicate`. Optional: answer 409 MSG06 when a decision is already stored.
6. **Nit — 401 is tested only on the list endpoint.** `backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java:74`. The detail and duplicate endpoints use the same `@PreAuthorize(SIGNED_IN)`, but no test checks 401 on them. Optional: parameterize the 401 test over the three endpoints.

## Assumptions made
- **A1 (Issue 1):** Employee visibility that waits on tracker KAN-544, behind a fail-closed default, counts as meeting AC-009.1 for this task. This follows the pattern of the spec's other stand-ins (AC-004.3, AC-005.12, AC-006.2). It is not a fail. The spec's "Required from other modules" names "the reporter's Jira email on the result" from the tracker, and that has not landed. **Open for the user:** accept this, or block `issue-assist-api` until KAN-544?
- **A2 (Issue 4):** "Resolver of the Project" for the duplicate action is `ProjectRoles.isResolver` exactly as T6 says, even though list visibility also requires the TICKET_RESOLVER Role (T7, design). **Open for the user:** should the action also require the TICKET_RESOLVER Role?
- **A3:** The 404-before-403 order on `POST …/duplicate` follows the design decision ("keys are not secret inside a Workspace"). The spec is silent on this.
- **A4:** An Employee who passes `projectId` gets 403 MSG08 even for a Project of an issue they reported. This reads "a Project the user may see" as managed or Resolver Projects only, which is the design rule.
- **A5:** CI evidence from PR #511 replaces local test runs, following the team rule. The reviewer ran no Maven or npm.

## Test Report
See `harnessclaude/artifacts/06-evaluation/triage/task-9-issue-assist-api-test-report.md`. PR #511 CI shows 15 checks SUCCESS and 1 skipped (infra). Trace for STORY-009 is 11/11. The task adds 3 backend test classes: `IssueAssistServiceImplTest` with 16 tests (one parameterized ×2), `IssueAssistQueryIT` with 5 tests on the real schema, and `IssueAssistControllerTest` with 5 new tests next to the wrong-mark tests.
