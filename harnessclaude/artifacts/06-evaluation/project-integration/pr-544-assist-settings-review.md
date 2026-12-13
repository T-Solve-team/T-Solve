---
module: project-integration
feature: project-settings-schema, project-people-and-state, project-sync-listener, project-assist-ports
task: 15-18
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: PR #544 (KAN-542) — Issue Assist settings, state, sync listener, ports

Range: `origin/main...feat/KAN-542-project-integration-assist-settings` (STORY-015, 018..022).
Attempt 2 reviews the delta `cabfea40..818a2208` against the attempt-1 findings. Tests were not re-run by me. The coordinator reports 982 unit / 277 IT green for project, review and tracker, and frontend format, lint, typecheck and jira-integration tests green. The diff adds tests for each fix.

## Summary (attempt 2)

No Critical or High finding remains. The attempt-1 High (contract) and the Mediums M1 and M4 are fixed. M2 and L2 wait for a spec decision. M3 belongs to identity.

## Criteria

| Criterion | Result |
|-----------|--------|
| Functionality | AC-015.2/.3/.4/.5, AC-020.3..020.5, AC-022.2..022.7 satisfied. AC-015.6 has a known spec gap (M2). |
| Completeness | AC-015.1 has no publisher of `JiraSyncFinished` yet (M3, identity). AC-015.7 and AC-022.1 (`AssistSettings`) are accepted as absent. |
| Correctness | Local run reported green. No failing test found. |
| Integration | `tsolve-api.yaml` and the generated client are updated for a null Department. |

## Stage 1 — AC check (key rows, unchanged from attempt 1)

| AC | Status | Evidence |
|----|--------|----------|
| AC-015.2 | PASS (category part null per W4) | `DepartmentDecider.java:28-52` |
| AC-015.3 | PASS | `ProjectSyncListener.applyChanges` — no write when equal, actor "Jira sync", audit only for changed rows |
| AC-015.4 | PASS | keeps Departments, logs the Workspace id only |
| AC-015.5 | PASS | `ProjectStateResolver.state` |
| AC-015.6 | PARTIAL | M2, spec decision |
| AC-015.8 | PASS | `tenantContext.runIn(workspaceId, …)`; IT `…_AC_015_8` |
| AC-020.3/.4/.5 | PASS | guarded `clearDefaultResolver`, notify after commit, key `runId:projectId` |
| AC-022.2..022.7 | PASS | `ProjectAssistPorts`, `ProjectNeedsUpdateThresholds`, stand-in deleted |

`sdd.ts trace` printed "no test under this module's paths" for every AC (even already passing ones), so I did not use it for gating. I checked the AC-named tests by hand.

## Attempt-1 findings, re-checked

| Finding | Status | Evidence |
|---|---|---|
| H1 contract | Fixed | `tsolve-api.yaml`: `departmentName` and `departmentId` are now `[string, 'null']` (still required). The generated client is regenerated. `ProjectHeader.tsx` uses `?? ''`. A new `ProjectDetailPage.test.tsx` case covers null. |
| M1 audit atomicity | Fixed | `applyChanges` collects `PendingAudit`. `recordAudit` runs after `writeTransaction` commits, only for rows whose update count is above 0. An audit failure is caught and logged with the project id only. No second connection is held while the write transaction is open. |
| M4 Department wipe | Fixed | `shouldUpdateDepartment` never clears a stored Department while `CATEGORY_IDS_AVAILABLE` is false. A decided non-null Department that differs still updates, as AC-015.2 says. |
| L1 guard | Fixed | `updateDepartment(projectId, expectedBefore, after)` uses `IS NOT DISTINCT FROM`, and a new Department must be `ACTIVE`. `ProjectSettingsRepositoryIT` was extended. |
| L3, L4 | Fixed | The plan phase is wrapped in a try/catch that logs the Workspace id only. The unused parameters are gone. |
| M2 (waiting reason when Project Managers share one Department but none is stored) | Open, spec decision (owner) | `ProjectStateResolver.waitingReason` still returns empty while the state is WAITING_TO_COMPLETE. |
| L2 (MSG49 blank department name) | Open, spec decision (owner) | `ProjectServiceImpl` still sends `""`. |
| M3 (no `JiraSyncFinished` publisher) | Open, identity's work | Out of this PR. Confirm the identity task id before the module is completed. |

## Remaining findings

Critical: none. High: none.

Medium (needs the owner, not blocking this PR):
- M2 — spec gap for AC-015.6, see above.
- M3 — listener is inert until identity publishes `JiraSyncFinished`.

Low:
- `ProjectSyncListener.recordAudit` — a failed audit write leaves a committed change with no audit row. It is logged only. This is the accepted trade-off against M1. Consider a retry if auditing is a compliance need.
- With the "never clear" rule, a Project whose Project Managers all leave keeps its old Department until category ids (W4) land. The state still follows AC-015.5 (WAITING without a Project Manager), so access stays correct.
- L2 — blank department name in MSG49.
- `DEFAULT_RESOLVER_CLEARED_TEXT` is a placeholder (accepted).

## Security

No auth, role, upload or user-URL change. All SQL is parameterised, including the new guarded `updateDepartment`. Logs carry ids only. Tenant binding is by `TenantContext.runIn(workspaceId)`. No security finding.

## Assumptions made

- Treated the accepted items (null category, no triage `AssistSettings`, placeholder text) as out of scope.
- M2 and L2 are spec decisions and are not counted against this PR. M3 is identity's work.

## Test Report

Not re-run by the reviewer; see the coordinator's figures at the top. No code changed after those runs.

## History

Attempt 1 (verdict fail): H1 contract break (null Department in the OpenAPI), M1 audit not in the write transaction, M2 waiting reason gap, M3 no publisher, M4 first sync could clear Departments, plus Lows L1 to L4. Attempt 2 fixes H1, M1, M4, L1, L3 and L4.
