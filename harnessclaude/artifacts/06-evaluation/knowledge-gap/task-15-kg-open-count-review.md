---
module: knowledge-gap
feature: kg-open-count
task: 15
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 15: Open Knowledge gap count for the Dashboard

PR 501, branch feat/KAN-552-knowledge-gap-dashboard-count, range `0de0c43b..HEAD` (code: `KnowledgeGapTopics`,
`KnowledgeGapTopicsImpl`, two derived count methods on `KnowledgeGapTopicRepository`; tests `KnowledgeGapTopicsImplTest`,
`KnowledgeGapTopicsIT`).

## Summary
`KnowledgeGapTopics.openCount(Set<UUID> departmentIds)` returns `long` and matches the Interface Contracts signature in
spec.md (line 294 to 297) and dashboard-audit's expectation (AC-006.15, "Required from other modules": `openCount(departmentIds)`).
A non-empty set counts `OPEN` topics of those Departments; an empty set counts every `OPEN` topic of the bound Workspace,
"No Department" included. Null set or a null element gives `IllegalArgumentException`; no bound Workspace gives the tenant
exception; the service reads only and checks no caller. No blocking finding. The dashboard-audit side is not on `main`, so
no wiring belongs in this task (see Integration). The developer result is green and the worktree is clean at the PR head; I
did not re-run the tests (Maven is not on this shell's PATH, and the card says not to re-run the suite).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | AC-009.1 to AC-009.4 and Edge 33 each have a unit test and an IT test (`sdd.ts trace`: 4/4). |
| Correctness | pass | Developer result green (KnowledgeGapTopicsImplTest 5, KnowledgeGapTopicsIT 4, ConventionGuardIT 9, 128 knowledge-gap unit). Tests read against the spec. See issues 1 to 3. |
| Integration | pass | Signature, package and return type match the spec and the dashboard-audit requirement; no consumer exists on `main` yet. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-009.1 non-empty set: open topics of those Departments in the bound Workspace | PASS | `KnowledgeGapTopicsImpl.openCount` calls `countByStatusAndDepartmentIdIn(OPEN, ids)`. Unit `countsOpenTopicsForGivenDepartments_AC_009_1`; IT `countsOpenTopicsOfRequestedDepartmentsInBoundWorkspaceOnly_AC_009_1` (CLOSED excluded, unknown Department 0, second Workspace with the same Department id counted apart) |
| 2 | AC-009.2 empty set: whole Workspace, "No Department" included | PASS | `countByStatus(OPEN)` has no Department predicate, so `department_id IS NULL` rows count. IT `countsAllOpenTopicsIncludingNoDepartment...Edge33_AC_009_2` (5 and 4, and 0 after clearing one Workspace without touching the other); unit `...Edge33_AC_009_2` |
| 3 | AC-009.3 null set, or no Workspace: throw, count nothing | PASS | Null set and null element throw `IllegalArgumentException` before any repository call; `tenantContext.requireWorkspaceId()` runs before the repository and the IT shows `IllegalStateException` (the tenant exception) for both set shapes. Units `rejectsNullDepartmentIdsAndCountsNothing...`, `propagatesTenantExceptionWhenNoWorkspaceIsBound...` (`verifyNoInteractions(topics)`) |
| 4 | AC-009.4 read only, no access check | PASS | Class is `@Transactional(readOnly = true)`; no `GapScope`, `Authentication` or role use. Unit `declaresReadOnlyTransactionAndPerformsNoAccessCheck_AC_009_4` (reads the annotation and the constructor/fields); IT `readsWithoutAuthenticationAndLeavesTablesUnchanged_AC_009_4` clears the security context, then compares topic and signal row counts |

### Points the card asked about
- Contract: `long openCount(Set<UUID> departmentIds)` in `vn.tsolve.knowledgegap.service`, impl in `service/impl`, as the spec and design (line 379) say. Dashboard-audit AC-006.15 expects a `long` over the Departments of the scope (its stand-in answers null until this bean exists); the spec's Proposed shared change lets that stand-in give way to this bean.
- What counts as open: `GapStatus.OPEN` only. A reopened topic is `OPEN` with `reopened = true` (design: the reopen sets status OPEN), so it counts, which matches "open topics". CLOSED does not.
- Scope: the argument is the only scope. Empty means the whole Workspace, not "no Department", exactly as KG12 and AC-009.2 say. The caller (dashboard-audit) turns its own scope (AC-004.2 to AC-004.7) into the set, and AC-009.4 forbids a check here. One caller consequence worth noting in the hand-off: a caller whose scope is a non-empty set that happens to resolve to zero Departments must not pass `Set.of()`, or it would get the whole Workspace. That rule belongs to the dashboard-audit side.
- Dashboard wiring: not on `main` (no `KnowledgeGapTopics` or `knowledgeGaps` reference outside this module); iteration-1 design says "This module ships the interface; dashboard-audit wires it", and Task 15 only asks to tell the owner (Trần Hải Anh). Not a defect here, but the hand-off message is a manual step for the main session.
- Tenant scoping: the database is per Workspace (routing `DataSource`); the queries carry no Workspace predicate, as the other repository methods. `requireWorkspaceId()` is called first so an unbound call fails explicitly instead of reaching a default database. The IT proves isolation with two Workspaces and a shared Department id.
- Query and index: both are derived counts, `select count(*) ... where status = ? [and department_id in (?)]`. The non-empty case uses `idx_knowledge_gap_topic_department (department_id, status)` (changelog 076). The empty case filters on `status` only, which is not the leading column, so it scans the Workspace's topic table. See issue 2.
- IT container: `@Import(TwoTenantDatabases.class, ...)` reuses the shared test database (AGENTS.md section 8); the `Fixtures` routing `TenantContext` override is the same pattern as `KnowledgeGapNotifyIT` and the notification ITs. Rows are cleaned in `@AfterEach` in all three databases.
- Conventions: constructor injection, interface in `service/`, `@Service` impl in `service/impl/`, no entity or repository exposed across the module boundary (the interface takes and returns JDK types only, so another module needs nothing outside `service/`). Test names end with AC and Edge ids.

## Quality (Stage 2)
- Security review: not triggered. No auth, personal data, upload or URL surface; the method returns a number and takes UUIDs.
- Scout: the only change to shared code is two new methods on `KnowledgeGapTopicRepository`; nothing else calls them. `ConventionGuardIT` is green per the card.

## Issues
No blocking issues. Informational:
1. `KnowledgeGapTopics.java:6-8` — the Javadoc does not state the throws of AC-009.3 or the no-access-check rule of AC-009.4, which a dashboard-audit developer reads first. Fix: add `@throws IllegalArgumentException` for a null set or null element, the tenant exception when no Workspace is bound, and one line "reads only; the caller applies its scope".
2. `KnowledgeGapTopicRepository.java:118` (`countByStatus`) — the whole-Workspace case cannot use `idx_knowledge_gap_topic_department` (leading column `department_id`). Topics per Workspace are few and the count is one query per Dashboard load, so this is fine now; if topic volume grows, add a partial index on `status` where `status = 'OPEN'` in a later changelog. No change needed in this task.
3. `KnowledgeGapTopicsImplTest.java:103` — the AC-009.4 unit test checks the annotation and the absence of other collaborators by reflection; it is valid but the IT is the real proof of "no authentication needed". No action.
4. Hand-off (not code): tell the dashboard-audit owner (Trần Hải Anh) the bean is ready for AC-006.15, and mention the empty-set rule above. Feature `kg-open-count` is `in-progress` in `progress.json`; proposed status after the user agrees: `passing` (the card did not ask me to change it).

## Test Report
Commands from the card (developer result, not re-run): backend unit `KnowledgeGapTopicsImplTest` 5 pass, 128 knowledge-gap unit pass,
`KnowledgeGapTopicsIT` 4 pass, `ConventionGuardIT` 9 pass. Maven was not on the PATH of the reviewer shell, so I could
not re-run them; HEAD `8ec014c3` is the commit the card names and the worktree is clean (`git status`).
Traceability (`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-009`):
```
  ✓ AC-009.1  KnowledgeGapTopicsImplTest.java, KnowledgeGapTopicsIT.java
  ✓ AC-009.2  KnowledgeGapTopicsImplTest.java, KnowledgeGapTopicsIT.java
  ✓ AC-009.3  KnowledgeGapTopicsImplTest.java, KnowledgeGapTopicsIT.java
  ✓ AC-009.4  KnowledgeGapTopicsImplTest.java, KnowledgeGapTopicsIT.java
trace knowledge-gap (STORY-009): 4/4 acceptance criteria have a test
```
