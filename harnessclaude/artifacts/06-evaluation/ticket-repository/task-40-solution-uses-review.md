---
module: ticket-repository
feature: solution-uses
task: 40
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer (Claude)
iteration: 1
---

# Review: ticket-repository — Task 40: Solution uses (record, read, count, gap link)

## Summary
I checked commits `9ea92ea7..b49ad51e` against STORY-014: AC-014.1, .2, .4, .5, .6 and .7. AC-014.3 belongs to Task 41 and is out of scope.

- `SolutionUseServiceImpl` implements three interfaces: `SolutionUseRecorder`, `SolutionUses` and knowledge-gap's existing port `GapSolutionLinks`. It adds no second interface, as the user decided on 10/12.
- Changeset 074 creates `solution_use`. Ticket Detail returns `useCount`.
- The web app shows "Used N times".
- All tests pass. That covers the local unit and frontend runs, plus CI run 48618160238 at head `b49ad51e`, which ran SolutionUseIT, GapPortsBootIT, ReviewStorageIT and ConventionGuardIT.

I found no blocking issue. Four minor findings are listed below.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-014.1:** Published or Needs update, checked with `TicketOpenAccess.mayOpen`. One native `INSERT … ON CONFLICT (issue_key) DO UPDATE`, so the same issue key is replaced atomically with no read-then-write race (`SolutionUseRepository.java:25-38`). **AC-014.2:** any other status raises `SolutionNotUsableException`, a `BusinessRuleException`, which the global handler turns into 409 MSG06. An account without access raises `ScopeAccessDeniedException` (403); nothing is stored in either case. **AC-014.4:** Resolver uses only (`account_id is not null`), with the Ticket's `public_id`. **AC-014.5:** `countByTicketId`, which counts automatic uses too. **AC-014.6:** Published only, then `mayOpen`, and empty otherwise. **AC-014.7:** columns are exactly issue_key (unique), ticket_id (FK), nullable account_id and used_at; there is no text column. |
| Completeness | pass | All six in-scope criteria have code and tests. The `useCount` field is in OpenAPI (required, int64, min 0) and in the generated client. The UI line is present. |
| Correctness | pass | Unit tests 20 + 26 + 14 pass locally. Frontend: 109 tests, format, lint and typecheck pass, and `generate:api` leaves no diff. CI is green: SolutionUseIT 6/6, GapPortsBootIT 3/3, ReviewStorageIT 4/4, ConventionGuardIT 9/9. |
| Integration | pass | **Ports:** GapPorts reads `GapSolutionLinks` through `ObjectProvider.getIfAvailable()`, and production has one bean. GapPortsBootIT now expects this bean, and its test stub is `@Primary`. **Module dependencies:** `ticket` → `knowledgegap.service` is an interface in `service/`, which backend/AGENTS.md §1 allows. `knowledgegap` imports nothing from `ticket`, so there is no cycle. **Tenant table:** `<table>_id UUID DEFAULT gen_random_uuid()`, a singular name and no `workspace_id`. The entity maps `@GeneratedValue(UUID)`, and ConventionGuardIT (row policy included) is green. **Changeset:** a new file, one logical change, FK and index declared, rollback present, and placed in master between 073 and 075. **Frontend:** the fixture changes only add `useCount: 0`, apart from the new AC-014.5 test and the component line. |

## Traceability
Output of `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-014`:

```
✓ AC-014.1  SolutionUseServiceTest.java, SolutionUseIT.java
✓ AC-014.2  SolutionUseServiceTest.java, SolutionUseIT.java
✗ AC-014.3  ambiguous: ReviewExpiryJobHandlerTest.java, ReviewExpiryIT.java (also ticket-review)   ← Task 41, out of scope
✓ AC-014.4  SolutionUseServiceTest.java, SolutionUseIT.java
✓ AC-014.5  TicketDetailVisibilityTest.java, SolutionUseIT.java (+ ReviewTicketDetail.test.tsx)
✓ AC-014.6  SolutionUseServiceTest.java, SolutionUseIT.java
✓ AC-014.7  SolutionUseIT.java
6/7 — every in-scope criterion has a test
```

## Issues
None blocking. Minor, for a later change:

1. **MINOR: an unknown Ticket id answers 409 instead of 404.** At `backend/src/main/java/vn/tsolve/ticket/service/impl/SolutionUseServiceImpl.java:44`, an unknown ticket id throws `SolutionNotUsableException`, which jira-app will map to 409 MSG06. The spec has no rule for a ticket that does not exist (see Assumptions). Suggested fix, if the user prefers: a 404 (MSG04).
2. **MINOR: the status check runs before the access check.** At `SolutionUseServiceImpl.java:45-50`, a caller who may not open a non-usable Ticket gets 409 instead of 403. That tells them the id exists and its status is unusable. The leak is small, because the caller already holds the id. The order follows AC-014.2's wording. Suggested fix: check `mayOpen` first.
3. **MINOR: no check on `issueKey`.** At `SolutionUseServiceImpl.java:42`, `issueKey` is not validated. A null or blank key, or one over 50 characters (the column is `VARCHAR(50)`), fails as a database error, which becomes a 500. jira-app supplies Jira keys, so this is unlikely. Suggested fix: reject a blank or over-long key with an `IllegalArgumentException` or a 400.
4. **MINOR: the count reads "Used 1 times" for one use.** At `frontend/src/features/review/components/ReviewTicketDetail.tsx:106`, the wording is fixed, so a count of 1 gives "Used 1 times". The tasks.md text is "Used N times". Suggested fix: singular for 1.

Also noted, not a defect of this task: ReviewQueueEventsIT failed once in CI on heartbeat timing and passed on rerun. It looks like a flaky test to log in `docs/bug-log.md`.

## Assumptions made
- **A1:** Recording a use for a Ticket id that does not exist answers 409 (`SolutionNotUsableException`) and not 404. AC-014.2 covers only "another status". I accepted 409 because the spec is silent. **This is an open judgment call for the user.**
- **A2:** `SolutionUses.forIssues` returns a use even when its Ticket is no longer Published (the IT unpublishes the Ticket and still expects the use). AC-014.4 puts no condition on status, and dashboard-audit DA13 needs the historical record.
- **A3:** `solution_use` has no `created_at`/`updated_at`, although its rows are updated by the upsert. AC-014.7 lists the columns exactly, and AC-001.20 makes timestamps a review rule rather than a guard rule, so I accepted it.
- **A4:** `ticket_id` stores the internal Ticket id (FK to `ticket.ticket_id`), so the uses of an old version are not counted on its new version. This follows D48 ("not … use count") and D55.

## Test Report
See `task-40-solution-uses-test-report.md`.

- **Local:** backend unit tests 60/60 for the feature classes, and spotless passes. Frontend: format, lint and typecheck pass, 109/109 tests pass, and `generate:api` shows no diff.
- **CI run 48618160238** (head `b49ad51e`, attempt 2): every job is green. SolutionUseIT 6/6, GapPortsBootIT 3/3, ReviewStorageIT 4/4, ConventionGuardIT 9/9, and the 4081 unit tests pass.
- **Coverage:** no coverage tool was run.
