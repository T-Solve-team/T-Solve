---
module: knowledge-gap
feature: kg-ports
task: 3
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: tsolve-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 3: Ports with fail-closed defaults

Range: `35c1ae83..a5b6aa0c` (PR #480). Judged from spec, design and code only.

## Summary
The six port types and `GapPorts` match the spec's "Required from other modules" and tasks.md Task 3 exactly. Defaults
are fail-closed (`List.of()`, `false`, `Optional.empty()`, Asia/Ho_Chi_Minh, identity `departments()` for names). No
stand-in class and no `@ConditionalOnMissingBean` (grep over `knowledgegap` main: none). Module boundary holds: the only
outside import is identity `UserListService` / `DepartmentRefResponse`, which the module map allows. Verdict MERGE, with
low-severity notes only.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `KnowledgeGapAssignees.search/isEligible`, `AssigneeOption(UUID id, String fullName, String email)`, `GapSolutionLinks.solution(UUID,UUID)`, `GapWikiLinks.wikiPage(UUID,UUID)` are identical to the spec; `GapWorkspaceZone.zone()` and `GapDepartmentNames.names(Set<UUID>)` match tasks.md / OD5-A. |
| Completeness | pass | All 7 files of Task 3 plus both tests exist. OD5-A inline default, OD7-A (interface lives here), OD8-A (no implementer elsewhere) respected: nothing outside `knowledgegap` is touched. |
| Correctness | pass | spotless 0; `GapPortsTest` 12/12, `GapPortsBootIT` 3/3 (run by me, `BUILD SUCCESS`). |
| Integration | pass | `GapPortsBootIT` uses `@SpringBootTest` (full context, two `@Nested` contexts) with `TwoTenantDatabases`. Context 1 asserts no bean of any of the 5 port types and the defaults, plus the real identity `departments()` fallback (ACTIVE kept, DEACTIVATED dropped) in `scope.runIn(ACME, ...)`. Context 2 proves a scanned `GapSolutionLinks` bean is used and exactly one exists. |

Gating of the test component (checked): `ComponentScannedGapSolutionLinks` (GapPortsBootIT.java:149-151) is a
package-private `@Component` in the test source set, guarded by
`@ConditionalOnProperty("tsolve.test.knowledge-gap.stub-solution-links"=true)`. Only the second nested context sets the
property; context 1 asserts the bean is absent (line 85) and no other test sets the property, so it cannot leak.

## Traceability
`sdd.ts trace knowledge-gap STORY-003 STORY-004 STORY-005`: 6/26 criteria have a test. Covered here: AC-003.1,
AC-003.6, AC-004.4, AC-004.6, AC-005.1, AC-005.3. The 20 uncovered ACs belong to Tasks 4-21 (controllers, assign,
close, notifier); Task 3 owns no behaviour for them, so they are not MISSING for this task. Test names end in the AC id
(`..._AC_005_3`) as AGENTS.md section 3 requires.

## Issues
No CRITICAL findings. Informational:

1. LOW — `GapPorts.java:52,57,62,67,72,81`: `getIfAvailable()` throws `NoUniqueBeanDefinitionException` when two beans
   implement one port (e.g. a future duplicate adapter). That fails the request instead of failing closed. tasks.md asks
   for `getIfAvailable()`, so it complies; consider `getIfUnique()` when Tasks 22-24 land.
2. LOW — `GapPortsBootIT.java:31-147`: two Spring contexts (about 22 s) for one small IT. AGENTS.md section 8 asks for
   few ITs. Acceptable (the second context needs another property); `@AutoConfigureMockMvc` (lines 50, 124) is unused
   and the repeated property block could be a shared constant.
3. LOW — `GapPorts.java:76-91`: a port's department result is returned as is, while the fallback skips null names;
   harmless, note it for the identity adapter (Task 22).
4. INFO — `GapPorts.java:32,71`: field and method both named `workspaceZone`; legal, mildly confusing.

## Test Report
See `task-3-kg-ports-test-report.md`. Proposed feature status: `kg-ports` to `passing` (the card does not ask me to change it).

## Assumptions made
- The uncovered ACs of later tasks do not fail this task.
- No developer verify result was given; I ran spotless and the changed tests myself, not the full suite (additive
  change, 9 new files, no shared code touched).
