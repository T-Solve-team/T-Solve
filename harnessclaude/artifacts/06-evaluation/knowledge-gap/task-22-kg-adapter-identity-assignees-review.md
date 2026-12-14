---
module: knowledge-gap
feature: kg-adapter-identity
task: 22
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
---

# Review: knowledge-gap — Task 22 (assignees half): kg-adapter-identity

## Summary
`KnowledgeGapAssigneesAdapter` bridges `KnowledgeGapAssignees` to identity's `AssignableAccounts`. It follows the `KnowledgeGapSolutionLinksAdapter` pattern. No blocking issues. Two informational notes. The Department names adapter is out of scope (waits for identity Task 64).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `search` maps `DirectoryAccount` to `AssigneeOption(id, fullName, email)` in the order identity returns. Identity orders by full name (AC-015.8). `isEligible` delegates to `isAssignable`. |
| Completeness | pass | AC-004.4, AC-004.6 and AC-005.3 (fail-closed defaults) are covered. Only the assignees port is bound. The Department names, wiki and zone ports stay defaulted. |
| Correctness | pass | Not re-run: the card gives the main session's green run (557 tests, 70 classes, spotless applied) and the worktree was clean. I read the code and tests against it. |
| Integration | pass | The adapter lives in `vn.tsolve.integration`. Identity imports nothing from knowledgegap. See finding 2. |

Checks requested:
- **20 cap:** it is applied three times. `KnowledgeGapQueryServiceImpl:55,258,262` passes 20 and truncates. `GapPorts:51` forwards the limit unchanged. The adapter does `Math.min(limit, 20)` (`KnowledgeGapAssigneesAdapter.java:27`). The caps agree, so behaviour does not change. The adapter's cap is defence in depth, and a unit test covers it (50 becomes 20).
- **Null and negative limit:** `limit` is a primitive `int`, so it cannot be null. A negative or zero limit passes through `Math.min` unchanged, and `AssignableAccountsImpl.search` returns `List.of()` for `limit <= 0`. A null `q` is passed through, and identity treats it as "".
- **Mapping:** a null `fullName` is passed through (tested). The `DirectoryAccount.active` flag is ignored. Identity only returns active accounts, so that is fine.
- **Eligibility:** `isEligible` delegates to `isAssignable`, which handles a null id. It requires a bound Workspace (`tenantScope.currentWorkspaceId()`). Callers already run inside a tenant scope, and the IT wraps its calls in `scope.runIn`.
- **GapPortsBootIT:** fixtures (2 `app_user` rows, 1 `user_role` row, 2 departments) are cleaned in `@AfterEach`, in the right order: role, then user, then department. The same method also runs as a pre-clean in `@BeforeEach`. The "fail-closed default" test now asserts the assignees bean is the adapter. It keeps the empty-bean checks for `GapWikiLinks`, `GapWorkspaceZone` and `GapDepartmentNames`, and the defaults for wiki and zone. The deleted assertions (`searchAssignees` empty and `isEligibleAssignee` false with no bean) are the fail-closed case for this port, and no bean-less case remains for it. This is acceptable, because the adapter is now always present. A new IT checks real role data: an eligible Resolver is found, and an employee-only account and an unknown id are not eligible.
- **KnowledgeGapNotifyIT:** removing the stub bean loses no coverage. The IT seeds `ASSIGNEE_USER` with `TICKET_RESOLVER` and `PM_USER` with `PROJECT_MANAGER` in `user_role` (lines 95-103). The assign flow therefore passes through the real eligibility check. The same UUID exists in tenant B without a role, which also shows the check is scoped to the Workspace. A rejected-assignee case is covered elsewhere (`KnowledgeGapAssignTest`).

## Traceability
`sdd.ts trace knowledge-gap` (excerpt):
- AC-004.4: covered by `GapPortsTest`, `KnowledgeGapAssignTest`, `KnowledgeGapControllerTest`, `KnowledgeGapAssigneesAdapterTest` and `GapPortsBootIT`.
- AC-004.6: covered by the same five files.
- AC-005.3: covered by `GapPortsTest`, `KnowledgeGapCloseTest`, `KnowledgeGapControllerTest`, `KnowledgeGapSolutionLinksAdapterTest` and `GapPortsBootIT`.

## Issues
No CRITICAL findings.

Informational:
1. `KnowledgeGapAssigneesAdapterTest.java:44-58` — No test names a non-positive limit, so the adapter's pass-through relies on identity's guard. Fix, optional: add a test that `search("x", 0)` forwards 0 and returns empty.
2. `knowledgegap/service/impl/GapPorts.java:12-13` and `GapGroupingServiceImpl:16-17` — knowledgegap already imports identity types (`AccountDirectory`, `DirectoryAccount`, `UserListService`, `ProjectHandedOver`). This pre-dates the diff and the diff adds none. It conflicts with "knowledgegap must not import identity" as the card states it. The new adapter adds no import in either direction, and identity has no import of knowledgegap. Fix: confirm whether the architecture rule allows the existing identity reads. If it does not, open a separate cleanup task.

## Test Report
Not re-run, because the card reports the developer's verify green (557 tests in 70 classes, spotless applied) and the worktree was clean. The review is code and test reading plus `sdd.ts trace`. No separate test-report file was written.
