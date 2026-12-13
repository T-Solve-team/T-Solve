---
module: project-integration
feature: project-settings-schema, project-people-and-state, project-sync-listener, project-assist-ports
task: 15-18
verdict: fail
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: PR #544 (KAN-542) — Issue Assist settings, state, sync listener, ports

Range: `origin/main...feat/KAN-542-project-integration-assist-settings` (STORY-015, 018..022).
Tests: not re-run in full (the card gives 979 unit / 305 IT green). No code changed after that run. Judged from the diff, spec and tests.

## Summary

The schema, the people and state logic, the listener and the ports match the spec on the main paths. This includes the 082 CHECKs, tenant binding, the Jira call kept outside the write transaction, and the notify key. One High finding gives a verdict of fail: the published OpenAPI contract is not updated for responses that can now carry a null Department. The other findings are Medium or Low.

## Criteria

| Criterion | Result |
|-----------|--------|
| Functionality | AC-015.2/.3/.4/.5, AC-020.3..020.5, AC-022.2..022.7 satisfied. AC-015.6 has a gap (M2). |
| Completeness | AC-015.1 has no publisher of `JiraSyncFinished` yet (M3). AC-015.7 and AC-022.1 (`AssistSettings`) are accepted as absent. |
| Correctness | Local run reported green. No failing test found. |
| Integration | The contract in `tsolve-api.yaml` is not updated (H1). |

## Stage 1 — AC check (key rows)

| AC | Status | Evidence |
|----|--------|----------|
| AC-015.2 | PASS (category part is null per W4) | `DepartmentDecider.java:28-52` — empty set, null Department or two Departments gives empty |
| AC-015.3 | PASS, audit atomicity see M1 | `ProjectSyncListener.java:138-146` — no write when equal, actor "Jira sync" |
| AC-015.4 | PASS | `ProjectSyncListener.java:67-74, 91` — keeps Departments, logs `workspaceId` only, `jiraList == null` handled |
| AC-015.5 | PASS | `ProjectStateResolver.java:31-40` — REMOVED by status, WAITING when no Department or no Project Manager |
| AC-015.6 | PARTIAL | M2 |
| AC-015.8 | PASS | `tenantContext.runIn(workspaceId, …)`; IT `…_AC_015_8` |
| AC-020.3/.4 | PASS | guarded `clearDefaultResolver`, notify after commit, key `runId:projectId`, ids-only log |
| AC-020.5 | PASS | `ProjectAssistPorts.defaultResolver` filters on `people.resolvers` |
| AC-022.2 | PASS | `ProjectAssistPorts.toAutoClose` — enabled only while the state is ACTIVE |
| AC-022.3/.4 | PASS | `ProjectAssistPorts` and `ProjectNeedsUpdateThresholds` |
| AC-022.5 | PASS | `tenantScope.currentWorkspaceId()` throws with no Workspace; null id or unknown Project gives defaults |
| AC-022.6 | PASS | read-only, no `@Transactional` swallowing, DB errors propagate |
| AC-022.7 | PASS | `StandInNeedsUpdateThresholds` deleted; `IssueAssistContextIT` asserts a single bean for each port |

Changeset 082: the CHECKs match AC-018.3, AC-019.2 and AC-021.2 (`NULL` passes the `IN` and `BETWEEN` checks, as intended). Defaults are 8, 16 and off. The rollback is complete. `department_id` is nullable. Inner JOINs are kept in the access and scope readers (`ScopeAccessRepository`, `ProjectAccessRepository`, `ManagedProjectRepository`, search, analytics and review), so no Department means no access. LEFT JOINs are used in the display readers (`ProjectLinkRepository`, `ProjectMemberRepository`, `ActiveJiraProjectsRepository`, `ProjectHandoverRepository`). `department_name` in `project_handover_pending` is nullable, and the `Map.of` to `MapSqlParameterSource` change is needed for the null name.

Traceability: `sdd.ts trace` printed "no test under this module's paths" for every AC of the six stories, including ACs from earlier, already passing features. The tool output is unusable for gating. Tests do name the ACs (`…_AC_015_1_AC_015_3`, and so on), which I checked in `ProjectSyncListenerTest` and `ProjectSyncListenerIT`.

## Findings

### Critical
None.

### High

**H1. Contract break: responses can now carry a null Department that the OpenAPI marks as required and non-null.**
- `frontend/openapi/tsolve-api.yaml:4992-4996`: `ProjectSummaryResponse.departmentName` is `required`, `type: string`. `ProjectMemberRepository.java:45` now LEFT JOINs, so it returns null for a Project without a Department.
- `tsolve-api.yaml:5218-5222`: `Project.departmentId` is `required`, `type: string`. `ProjectLinkRepository.readProject` (about line 163) now returns a null `department_public_id`.
- The PR changes nothing under `frontend/`. `generate:api` stays clean, but the spec is wrong, and the generated types promise a non-null string that the server breaks. Rendering code that calls `.length`, `.toLowerCase()` or similar on the field can crash.
- Fix: make both fields `type: [string, 'null']` (still required). Update the description, regenerate `src/shared/api/generated`, and add a controller or IT test for a Project with no Department. A Department-less Project is only produced once the listener runs, but the contract must change with the code.

### Medium

**M1. "One transaction" is not met for the audit entries.** `ProjectSyncListener.java:138-157`: `TenantAuditLog.record` always opens its own `REQUIRES_NEW` transaction (`TenantAuditLogImpl`), so each audit row commits on its own, outside `writeTransaction`.
- Scenario: a later update in the loop fails and rolls back the Department writes. The earlier audit rows are already committed and describe changes that never happened.
- Each audit call also takes a second pooled connection while the write transaction holds the first. Concurrent listeners on a small pool can deadlock.
- Fix: collect the audit entries and record them after `writeTransaction` commits, only for the rows that were changed. Or write the `audit_log_entry` row with the same `JdbcTemplate` inside the write transaction. Add a test where the second update throws and no audit row exists.

**M2. WAITING_TO_COMPLETE with no reason.** `ProjectStateResolver.java:48-80`: when the Department is null, the Project has Project Managers and they all share one Department, `waitingReason` returns empty (line 80, "next sync sets it"). `state()` still says WAITING_TO_COMPLETE (null Department), so AC-015.6 ("one reason") is violated for that window and the UI has no `MSG_NEW_PI_*` text.
- Fix: either raise the state to ACTIVE-pending, or add a fourth reason, or get the spec to define this case. Under the current spec it is a spec gap, so it should be raised with the user rather than guessed.
- Also add a test for this case. `ProjectStateResolverTest` has none.

**M3. The listener is inert.** `JiraSyncFinished` is published nowhere (grep shows only the record, the listener and tests), and `JiraSyncRequests` is a logging stand-in. AC-015.1 and AC-020.3 therefore cannot happen in production yet. Accepted if identity's publisher is a named later task. Please confirm the task id in `tasks.md` before the module is marked complete.

**M4. First sync can wipe existing Departments.** `ProjectSyncListener.java:~188` passes a null category (accepted, W4), so `decide()` falls back to the Project Managers' rule for every Active Project. An existing Project with no Project Manager, or with Project Managers in other Departments, gets `department_id = NULL` on the first run. Its members then lose scope and ticket access, because the access readers use inner JOINs. This follows AC-015.2 literally, but before W4 lands it is destructive for Projects whose Department came from activation. Suggest gating the department part of the listener on category availability, or at least a release note.

### Low

- **L1.** `ProjectSettingsRepository.updateDepartment` (about line 80) has no "expected before" guard, unlike `clearDefaultResolver`. A Project Manager change between the read and the write can be overwritten. Also, `d.status = 'ACTIVE'` is not checked in SQL.
- **L2.** `ProjectServiceImpl.java:~302` sends `department_name: ""` for MSG49 when the linked Project has no Department, so the message reads with a blank name. Use a neutral wording or ask for a spec message.
- **L3.** `ProjectSyncListener.reconcileWorkspace` has no catch around the read and decide phase. A failure there is logged only by Spring's after-commit handler, and not with ids only. The notify phase is guarded.
- **L4.** `DEFAULT_RESOLVER_CLEARED_TEXT` is a placeholder (accepted). `categoryIdFor` has an unused `row` parameter and `jiraProjects` parameter, which is lint-visible if the PMD checks tighten.

## Security

No auth, role, upload or user-URL change. All SQL is parameterised. No secrets or PII appear in the new logs (ids only). Tenant binding is by `TenantContext.runIn(workspaceId)` and the guarded updates run on the bound Workspace. No security finding.

## Assumptions made

- Treated the accepted items (null category, no triage `AssistSettings`, placeholder text) as out of scope.
- A "High" contract finding gives verdict fail, because it changes the interface the frontend generates from.

## Test Report

Not re-run (card gives 979 unit / 305 IT green for project, review and tracker; no code changed since). No targeted tests were run by this review.
