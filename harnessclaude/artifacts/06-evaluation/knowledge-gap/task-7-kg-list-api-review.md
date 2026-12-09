---
module: knowledge-gap
feature: kg-list-api
task: 7
verdict: fail
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 7: Scope, list and Departments endpoints

PR 490, branch feat/KAN-552-knowledge-gap-list-api, head 0fa69399 (code b9965f9a).

## Summary
Scope, filters, order, paging, overdue, the Departments list, `@PreAuthorize` and MSG codes match the spec and the merged
OpenAPI contract. No scope leak found: the `departmentId` filter is ANDed with the scope predicate in one JPQL where
clause, so a PM or Resolver cannot read a foreign Department. `mvn verify` is green. Verdict is fail on one requirement
of the task that is not met (assignee names are read one query per assignee) and on a test gap for the filters that
touch the scope boundary.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-003.1 to AC-003.4, .6, .7, .8, .10 implemented as specified (Stage 1 table below). |
| Completeness | fail | Task 7 asks for "assignee and Department names without N+1": Department names are one batch call, assignee names are not (Issue 1). |
| Correctness | pass | `mvn verify`: 4037 unit + 1352 IT, 0 failures, spotless:check passed. Test gaps in Issue 2. |
| Integration | pass | Response fields match `KnowledgeGap`, `KnowledgeGapPage`, `KnowledgeGapDepartment` field for field; nulls are serialized (no NON_NULL config). Springdoc annotations differ from the YAML (Issue 4). |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-003.1 shape | PASS | KnowledgeGapResponse.java, KnowledgeGapMapper; name = full name, else email (Impl `displayName`) |
| 2 | AC-003.2 scope | PASS | KnowledgeGapTopicRepository SCOPE_AND_FILTERS; GapScopeResolver uses `findProjects`, `roleInProject` PROJECT_MANAGER (OD2-A); KM sees all; assignee sees own |
| 3 | AC-003.3 filters AND, `none` | PASS | repository lines 26-29; `none` and a UUID cannot both arrive (one parameter) |
| 4 | AC-003.4 order, paging, cap | PASS | `order by count(s.id) desc, t.lastSignalAt desc, t.id asc`; signal join limited to `occurredAt >= now-30d`; size > 100 read as 100, size < 1 or page < 0 gives 400; offset above int range answered empty with the real total |
| 5 | AC-003.6 overdue | PASS | Impl `toResponse`: OPEN and due date before today in `workspaceZone`; Edge 18 test across the UTC day boundary |
| 6 | AC-003.7 / OD6-A | PASS | KM: all Active Departments plus No Department (id null) last; PM: managed plus assigned; Resolver: assigned only; ordered by name |
| 7 | AC-003.8 | PASS | class `@PreAuthorize` PM / TICKET_RESOLVER / KM; tests for 401, Employee 403, Admin-only 403 |
| 8 | AC-003.10 | PASS | `GapListQuery.parse`: status case-sensitive, `assignedToMe` only true/false, UUID strict round-trip, `NONE` refused; all MSG06 before the service is called |
| 9 | AC-003.5, .9, .11 | n/a | Task 8 |

Roles: PM sees own managed Departments plus own assigned; Resolver only assigned; KM all; a user holding several roles
gets the union (KM short-circuits to all). The Department filter is an AND, so it never widens the scope.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-003`: 8/11. AC-003.5, .9, .11 have no test; they belong to
Task 8 (kg-detail-api), not this task. AC-003.1, .2, .3, .4, .6, .7, .8, .10 are covered. Test names end with the AC id
(`..._Edge18_AC_003_6`, `..._AC_003_2_AC_003_4`), as `backend/AGENTS.md` asks.

## Issues
Attempt 1 = fail (CHANGES).

1. MAJOR — `KnowledgeGapQueryServiceImpl.java:240-252` (`resolveAssignees`, `resolvePerson`): one
   `accountDirectory.findById` per distinct assignee, each a repository query; up to 100 per page. Task 7 and
   `backend/AGENTS.md` (avoid N+1) require none. The unit test `mapsTopicFieldsAndResolvesNamesWithoutNPlusOne_AC_003_1`
   (`KnowledgeGapQueryServiceImplTest.java` ~l.198-200) only checks "once per distinct id", so it does not prove the
   requirement. Fix: add a batch read to identity (`AccountDirectory.findByIds(Collection<UUID>)`, one `findAllById`),
   use it here, and assert one call in the test. If the team accepts the bound (at most one query per assignee), record
   that in design.md and rename the test.
2. MEDIUM — `KnowledgeGapListIT.java`: no IT sends `departmentId=<uuid>`. The filters are checked with a mocked
   repository in the unit test, which cannot prove the JPQL AND. Add IT cases: PM with `departmentId` of a managed
   Department (only its gaps), PM with `departmentId` of a foreign Department (empty page, 200 — the scope-boundary
   case), Resolver with a foreign `departmentId`, and a user with KNOWLEDGE_MANAGER plus PROJECT_MANAGER. Also
   `assignedToMe=true` for a KM (own only, not all) and `status=CLOSED&departmentId=none`.
3. LOW — `KnowledgeGapTopicRepository.java:20-30`: the `:flag = true or ...` pattern keeps one plan for all callers but
   cannot use `idx_knowledge_gap_topic_department` / `_assignee`; the `left join ... group by t ... order by count`
   aggregates every topic in scope on each request. Fine for the expected volume (index `(topic_id, occurred_at DESC)`
   serves the 30-day join); note for a later iteration, no change now. A separate `count` query runs per page.
4. LOW — `KnowledgeGapResponse.java:12-19`, `GapDepartmentResponse.java:8`: `department`, `assignee`, `dueDate` and
   `GapDepartmentResponse.id` are required and nullable in the YAML but carry no
   `@Schema(requiredMode = REQUIRED, nullable = true)` (repo convention, see `CurrentUserResponse`). The generated
   springdoc schema would mark them optional. The runtime JSON is correct. Fix: add the annotation.
5. LOW — `KnowledgeGapQueryServiceImpl.java:198, 251`: an unknown Department or assignee gives name `""`. No spec rule;
   acceptable, consider a DEBUG log.

## Test Report
Full detail: `task-7-kg-list-api-test-report.md`. `mvn -B verify` in `backend/`: unit 4037 passed, IT 1352 passed,
0 failures, 0 skipped, spotless:check passed, BUILD SUCCESS (the card gave no full verify result, so it was run once).
Knowledge-gap classes: KnowledgeGapQueryServiceImplTest 23, KnowledgeGapControllerTest 23, KnowledgeGapListIT 7.
Proposed feature status: `fixing` (the card did not ask me to change it).

## Re-review (commit 9b0ce469, diff aa508999..9b0ce469)
Verdict: APPROVE (attempt 2 = pass; the frontmatter above still says attempt 1 / fail and is left as written).
The card gave the developer's result (65 unit, KnowledgeGapListIT 12, ConventionGuardIT 9, green); I did not re-run the suite.

| Earlier issue | Result | Evidence |
|---------------|--------|----------|
| 1 MAJOR N+1 assignee lookup | Fixed | `AccountDirectory.findByIds`; `AccountDirectoryImpl.findByIds` dedupes, drops nulls, one `accounts.findAllById`; the service calls it once. `AccountDirectoryImplTest` asserts one `findAllById`, no `findById`, empty and null input, Deactivated included. The service test asserts `findByIds(Set.of(..))` once and `findById` never. |
| 2 MEDIUM missing `departmentId` ITs | Fixed | `KnowledgeGapListIT` 7 -> 12. It now covers PM with a managed Department, a non-managed Department with an assigned gap, a foreign Department (empty page, 200), a Resolver with a foreign Department, KM+PM, KM `assignedToMe=true` (empty, then own only), and `status=CLOSED&departmentId=none`. The assertions check exact id lists. |
| 4 LOW `@Schema` markers | Fixed | `department`, `assignee`, `dueDate` and `GapDepartmentResponse.id` are `REQUIRED, nullable = true`. This matches `required: [...]` and the nullable types of `KnowledgeGap` and `KnowledgeGapDepartment` in `frontend/openapi/tsolve-api.yaml` (6897-6950). |
| 5 LOW unknown names | Fixed | DEBUG log for an unknown Department or assignee. `resolved.get(id) == null` replaces `containsKey`, so a null name also falls back to the scope name, then `""`. |
| 3 LOW index/aggregate note | Unchanged, no action requested | |

New-problem check:
- Tenant scoping: `findByIds` calls `tenantScope.currentWorkspaceId()` first (also for null or empty input), as `findById` does. `findAllById` goes through the same per-Workspace repository as `findById`, so there is no cross-tenant widening. `requiresBoundWorkspaceBeforeBatchLookup` tests it.
- The default method on the interface is a one-by-one fallback, and only `AccountDirectoryImpl` implements the interface. No other implementer or stub is affected. It is untested and unused in production.
- The `@Schema` changes alter only the generated springdoc output. The YAML is the contract and is unchanged, so `generate:api` is unaffected.

Findings:
1. INFO — `AccountDirectory.java:14-26`: the default `findByIds` loops `findById`. Any future implementer inherits the N+1 silently. Make it abstract, or document that implementers must override it. Not blocking.
2. INFO — The DEBUG log branches have no test. Not blocking.

Proposed feature status: `passing` (the card did not ask me to change it).
