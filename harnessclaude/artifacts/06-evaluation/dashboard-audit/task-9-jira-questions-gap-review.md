---
module: dashboard-audit
feature: jira-questions-gap
task: 9
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer (independent subagent)
iteration: 1
currentIteration: 1
---

# Review: dashboard-audit — Task 9: jira-questions-gap

## Summary

Located through squash `ed3ea2d3` (PR #274, a jira-app PR; only `DashboardRepository.java` and `DashboardReuseGapsIT.java`
belong to this task). Judged against the current code on `main` (`e320f057`).

`DashboardRepository.findGaps` (lines 253-294) counts `NO_SOURCE` chatbot answers of the period. It left-joins
`app_user` on `a.user_id` and `project` on `p.public_id = a.project_id`. A Department scope filters on
`coalesce(u.department_id, p.department_id)`; the Workspace scope has no Department filter. Rows with neither an asker
nor a known Project are dropped (`u.id is not null or p.project_id is not null`), as the old inner join did.
`project.public_id` is unique (`uq_project_public_id`, changeset 008), so the left join cannot duplicate rows.
Changeset 045 makes `source = 'JIRA_APP'` rows carry `project_id` and no `user_id` (CHECK), so `coalesce` never
mixes the two sources; the "first Department found" rule is satisfied by `coalesce`. All values are named parameters;
the only concatenated SQL is constant. `projectId` is still not applied to gaps (AC-004.11), the grouping, top 10 and
`no_source` window sum before `LIMIT` are unchanged.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-004.11: a Jira Ask T-Solve question (no user) counts in the Department of its Project; web questions still count by the asker's Department; Workspace scope counts both. `DashboardReuseGapsIT.countsAJiraQuestionInTheDepartmentOfItsProject_AC_004_11` asserts all three scopes (2 / own-Department list order / 3). |
| Completeness | pass | The only criterion the task covers, AC-004.11, has a test (below). |
| Correctness | pass | PR #274 CI green (all `backend-tests` shards, unit, frontend, gitleaks, pr-title). No tenant or scope leak: a Department scope sees only its own Projects' Jira questions; `projectId` is ignored as specified. Error path: no Project row (deleted) is excluded, never counted in a wrong Department. |
| Integration | pass | The response shape (`Gaps(noResultSearches, chatbotNoSource, chatbotQuestions)`) is unchanged; `chatbot_answer.source/project_id` match changeset 045 written by chatbot `askForProject`. |

## Traceability

```
✓ AC-004.1   DashboardControllerTest, DashboardServiceImplTest
✓ AC-004.2   DashboardServiceImplTest
✓ AC-004.3   DashboardControllerTest, DashboardServiceImplTest
✓ AC-004.4   DashboardServiceImplTest
✓ AC-004.5   DashboardControllerTest, DashboardServiceImplTest
✓ AC-004.6   DashboardServiceImplTest
✓ AC-004.7   DashboardControllerTest, DashboardServiceImplTest, DashboardIT
✓ AC-004.8   DashboardOutcomesIT
✓ AC-004.9   DashboardOutcomesIT
✓ AC-004.10  DashboardReuseGapsIT
✓ AC-004.11  DashboardReuseGapsIT
✓ AC-004.12  DashboardReuseGapsIT
✓ AC-004.13  DashboardIT
✓ AC-004.14  DashboardControllerTest
✓ AC-004.15  DashboardIT, DashboardReuseGapsIT
trace dashboard-audit (STORY-004): 15/15 acceptance criteria have a test
```

Covered by this task: AC-004.11 (traced to `DashboardReuseGapsIT`, five tests, one of them this task's).

## Issues

None blocking. Observations (not failures):

1. `DashboardReuseGapsIT.java:424-433` — the new test has no Jira answer with `NO_SOURCE` outside the period or an
   answer whose Project has been deleted, so the "dropped when no asker and no Project" branch (`DashboardRepository.java:275`)
   is not exercised. The branch is defensive (the CHECK of changeset 045 plus the Project FK-less `project_id`
   make it reachable only after a Project delete). Low; add one row if the file is touched again.
2. `AC-004.11` is marked "replaced 2026-12-06 by AC-006.15" in the spec, yet `findGaps` and the `gaps` response field
   are still served and still carry the Jira rule. See Assumptions.

## Assumptions made

- The spec still contains the full text of AC-004.11, including the Jira rule, and the replacement
  (`knowledgeGaps.openTopics`, AC-006.15, waiting for the `knowledge-gap` module) is not implemented in the backend
  yet (`DashboardServiceImpl:58` still calls `findGaps`). I judged the code against the AC-004.11 text, which is the
  behavior the dashboard serves today. When AC-006.15 lands, `findGaps` and this task's test are removed with it;
  that is a later task, not a defect of this one.

## Test Report

Tests not run locally (user rule). Verified on CI: PR #274 checks all pass; `main` CI (`e320f057`, `35c1ae83`) is green.
See `task-9-jira-questions-gap-test-report.md`.
