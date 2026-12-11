---
module: search
feature: membership-visible-scope
task: 21
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
currentIteration: 2
---

# Review: search — Task 21: Visible scope from Workspace membership (STORY-012, KAN-354)

## Summary
I judged the current code on `chore/KAN-503-search-evaluate` against the current spec. Squash `78d5a4f6` (#278)
located the code; later work added `memberProjectIds` (AC-012.7). `MembershipVisibleScope` builds the scope from
identity's `ScopeAccessService` and `ProjectMembershipLookup`, reads the database on every call, and is the only
`VisibleScope` unless `SEARCH_DEV_SCOPE` is exactly `all`. `NoVisibleScope` is gone. The Ticket List matches the
writer by `ticket.writer_id`. AC-012.1 to AC-012.7 all have tests that name them. I did not run Maven (no Docker);
CI on #278 passed and main is green. No CRITICAL or High finding. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `MembershipVisibleScope.java:38-52`: Departments are the `ACTIVE` ones (`ScopeTicketRepository.activeDepartmentRefs`, `status = 'ACTIVE'`) for which `access.canAccessDepartment(accountId, publicId)` is true (AC-012.1); managed Projects are the `PROJECT_MANAGER` memberships mapped to internal ids (AC-012.2); member Projects are every membership (AC-012.7); `writerId = Optional.of(user.id())` (AC-012.3). `TicketListSpecs.java:33-34,70-72` compares `ticket.writerId` (column `t.writer_id`, `SearchTicket.java:18,49`); an imported ticket with null `writer_id` never equals the account id. No field caches anything (AC-012.5). |
| Completeness | pass | AC-012.1 to AC-012.7, AC-006.1, AC-006.2, AC-006.11, AC-006.12 are covered. `NoVisibleScope` is deleted and a test asserts `ClassNotFoundException` (AC-012.6). `DevAllVisibleScope` is `@ConditionalOnExpression("'${SEARCH_DEV_SCOPE:}' == 'all'")`, the Membership bean is `!= 'all'`. |
| Correctness | pass | No scope leak: Department access goes through identity's own rule, so Ticket Detail and search agree. The empty-scope case keeps only the writer, as AC-012.4 asks (`TicketListSpecs.visible`: another writer's non-searchable ticket is shown only to its writer or the managing PM). Unit tests and ITs pass on CI; I did not rerun them. |
| Integration | pass | `Scope` record matches the spec's Interface Contracts (`Set<Long>` x3 and `Optional<UUID> writerId`). Other modules use `VisibleScope` only through the port (Feedback, suggestions, ranking). |

## Traceability
```
  ✓ AC-012.1  MembershipVisibleScopeTest
  ✓ AC-012.2  MembershipVisibleScopeTest
  ✓ AC-012.3  MembershipVisibleScopeTest
  ✓ AC-012.4  MembershipVisibleScopeTest
  ✓ AC-012.5  MembershipVisibleScopeTest
  ✓ AC-012.6  VisibleScopeSelectionTest
  ✓ AC-012.7  MembershipVisibleScopeTest
trace search (STORY-012): 7/7 acceptance criteria have a test
```
Task-only criteria outside STORY-012: AC-006.1 (`TicketListRepositoryIT.appliesSolutionScopeToBothSearchableStatuses_AC_006_1`,
`TicketListServiceImplTest:51`), AC-006.11 and AC-006.12 (`VisibleScopeSelectionTest`), AC-012.1/012.2/012.3/012.4
in `TicketListRepositoryIT:304-340` (writer by `writer_id`, Department and Project ids, no membership gives nothing).

## Issues
None blocking.

Informational:
1. [`MembershipVisibleScope.java:38-40`] One `canAccessDepartment` call per ACTIVE Department on every request (an N
   call loop over all Departments). Fine at the current size; the spec asks for no cache (AC-012.5). Revisit only if
   the Department count grows into the hundreds.
2. [`ScopeTicketRepository.java:28-31,33`] Native SQL for `department` and `project` lookups; `backend/AGENTS.md`
   limits native SQL to pgvector and full-text. Same Informational note as the earlier Task 16 review; not a spec
   violation.

## Assumptions made
- The task text lists AC-006.1 and AC-006.2 as covered. Their wording changed after Task 21 (Solution scope, version
  chain, `memberProjectIds`); I judged them against the current spec text, not the 17/11 text.

## Test Report
See `task-21-membership-visible-scope-test-report.md`.
