---
module: search
feature: member-project-scope
task: 29
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 29: Member Projects in the visible scope

## Summary
Judged against the current code (squash 1886def1, PR #438). `VisibleScope.Scope` carries `memberProjectIds` as the spec's Interface Contract declares, copied immutably, and `isEmpty()` counts it. `MembershipVisibleScope` maps every `ProjectMembership` of `ProjectMembershipLookup.findProjects(user.id)`, whatever the role, to internal ids; `DevAllVisibleScope` answers every Project for both project sets and no writer. Membership is read on every call with no cache. All covered criteria have tests; CI passed. Backend tests were not run here (no Docker).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-012.7: `MembershipVisibleScope.of` builds `member` from all memberships and resolves them with `repository.projectIds(member)`; the `member.equals(managed)` shortcut reuses the managed result when both sets are equal (correct, saves a query). Managed Projects stay limited to `PROJECT_MANAGER` (AC-012.2). AC-006.11: `DevAllVisibleScope` returns `repository.projects()` as both managed and member Projects, writer empty. |
| Completeness | pass | STORY-012 7/7 and AC-006.11 have tests; callers that build `Scope` in tests were updated to the 4-argument record. |
| Correctness | pass | Empty membership gives empty sets without a query (`managed.isEmpty() ? Set.of() : ...`; empty `member` equals empty `managed`). `Scope` compact constructor makes the sets unmodifiable. No tenant or scope leak: ids come from the identity lookup of the signed-in account only. |
| Integration | pass | Uses identity's `ProjectMembershipLookup` and `ScopeAccessService` as the spec's "Required from other modules" lists. `memberProjectIds` is consumed later by Task 33 (and by `TicketFeedbackServiceImpl.isUsable` now). |

## Traceability
```
  ✓ AC-012.1  backend/src/test/java/vn/tsolve/search/scope/service/impl/MembershipVisibleScopeTest.java
  ✓ AC-012.2  backend/src/test/java/vn/tsolve/search/scope/service/impl/MembershipVisibleScopeTest.java
  ✓ AC-012.3  backend/src/test/java/vn/tsolve/search/scope/service/impl/MembershipVisibleScopeTest.java
  ✓ AC-012.4  backend/src/test/java/vn/tsolve/search/scope/service/impl/MembershipVisibleScopeTest.java
  ✓ AC-012.5  backend/src/test/java/vn/tsolve/search/scope/service/impl/MembershipVisibleScopeTest.java
  ✓ AC-012.6  backend/src/test/java/vn/tsolve/search/scope/service/impl/VisibleScopeSelectionTest.java
  ✓ AC-012.7  backend/src/test/java/vn/tsolve/search/scope/service/impl/MembershipVisibleScopeTest.java
trace search (STORY-012): 7/7 acceptance criteria have a test
  ✓ AC-006.11  backend/src/test/java/vn/tsolve/search/scope/service/impl/DevAllVisibleScopeTest.java, backend/src/test/java/vn/tsolve/search/scope/service/impl/VisibleScopeSelectionTest.java
```

## Issues
None blocking.
- Note (Low, spec wording): AC-012.4's "so that ... search and suggestions find nothing" is no longer literally true for a user who is only a plain member of a Project (they now reach `PROJECT`-scope Solutions through `memberProjectIds`, by AC-012.7). The code follows AC-012.7 and the AC-012.4 test asserts the no-Department/no-managed part plus the member Project. Suggest rewording AC-012.4 in the next spec change; not a code defect.

### Assumptions made
- AC-012.4 and AC-012.7 are read together: AC-012.7 (newer, specific) wins for the `PROJECT` scope; AC-012.4 still governs Departments and managed Projects.

## Test Report
See `task-29-member-project-scope-test-report.md`. Backend: CI evidence only (PR #438 green, main green at 03ec8469).
