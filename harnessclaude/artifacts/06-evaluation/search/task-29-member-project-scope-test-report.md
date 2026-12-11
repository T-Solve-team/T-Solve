# Test report: search — Task 29 member-project-scope (attempt 1)

Date: 2026-12-09 · Branch `chore/KAN-503-search-evaluate` (= origin/main 03ec8469) · Squash 1886def1 (PR #438)

## Executed here
- `bun harnessclaude/hooks/sdd.ts trace search STORY-012` → 7/7; `trace search STORY-006` AC-006.11 has tests (`DevAllVisibleScopeTest`, `VisibleScopeSelectionTest`).

## Not run locally (rule: no local tests; evidence is CI)
- Maven (`MembershipVisibleScopeTest`, `DevAllVisibleScopeTest`, `VisibleScopeSelectionTest` and the updated callers' tests): no Docker here, per the dispatch rules.

## CI evidence (tests verified on CI, not run locally)
- PR #438 CI passed (`mvn verify` + spotless). Main CI green at 03ec8469.

## Test inventory read
- `MembershipVisibleScopeTest`: `includesInternalProjectIdsForEveryRole_AC_012_7` (manager and plain member both in `memberProjectIds`, only the manager in `managedProjectIds`); `memberProjectAloneMakesScopeNonempty_AC_012_7`; member-only user keeps only the writer and the member Project (AC-012.4).
- `DevAllVisibleScopeTest.returnsEveryProjectInBothProjectSets_AC_006_11`.

Coverage: not measured here.
