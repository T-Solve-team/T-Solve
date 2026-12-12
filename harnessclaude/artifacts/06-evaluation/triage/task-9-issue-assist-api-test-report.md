---
module: triage
feature: issue-assist-api
task: 9
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Test Report: triage — Task 9: Issue Assist list, detail and duplicate action (backend)

## Scope
- Code: squash commit `cc1ef3c4` (PR #511) on `main`, backend part: `backend/src/{main,test}/java/vn/tsolve/triage/**`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`.
- No triage backend file has changed on `main` since `cc1ef3c4`: `git diff --stat cc1ef3c4 HEAD -- backend/src/{main,test}/java/vn/tsolve/triage` is empty.

## How the tests were run
Following the team rule (verify through GitHub CI, not local Maven/npm), the reviewer ran no local `mvn verify` or `npm` scripts. The evidence is the CI run of PR #511, which the reviewer read with `gh pr checks 511`.

| Check | Result | Duration |
|-------|--------|----------|
| backend | pass | 2s |
| backend-tests (unit) | pass | 3m55s |
| backend-tests (it-keycloak-a) | pass | 3m34s |
| backend-tests (it-keycloak-b) | pass | 2m44s |
| backend-tests (it-other-a) | pass | 3m28s |
| backend-tests (it-other-b) | pass | 6m34s |
| changes | pass | 6s |
| frontend | pass | 5s |
| frontend-checks | pass | 1m25s |
| frontend-tests (1/4 … 4/4) | pass | 2m23s / 3m52s / 2m34s / 2m54s |
| gitleaks | pass | 14s |
| pr-title | pass | 23s |
| infra | skipped | — (no infra change) |

Total: 15 passing, 1 skipped, 0 failing. Run: `actions/runs/48760892400` (plus `48760892308` for gitleaks and pr-title).

## Task tests

| Class | Kind | Tests | Covers |
|-------|------|-------|--------|
| `triage/service/impl/IssueAssistServiceImplTest` | unit + `ApplicationContextRunner` | 16 (CONFIRM/DISMISS parameterized) | AC-009.1, 009.2, 009.4–009.8; E18, E19, E20, E21 |
| `triage/repository/IssueAssistQueryIT` | IT, real schema | 5 | AC-009.1 (union of visibility rules, no duplicates), 009.2, 009.3 (AND filters, Vietnam day bounds), 009.4 (one wrong mark per Resolver), 009.5; E18, E22 |
| `triage/controller/IssueAssistControllerTest` | WebMvc slice | 5 new (plus 5 existing wrong-mark tests) | AC-009.1, 009.4 (summary fields at the top level), 009.6 (401), 009.7 (204); E21 (502 MSG06) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace triage STORY-009`: **11/11 acceptance criteria have a test**. AC-009.1–009.8 are traced to the backend tests above; AC-009.9–009.11 belong to the frontend feature `issue-assist-screen`. Warning: `AC-004.5` appears in a test but not in the spec. It comes from an earlier test and is outside this task.

## Edge cases (design E18–E22)

| # | Scenario | Test | Result |
|---|----------|------|--------|
| E18 | Employee opens another reporter's issue | `otherReportersIssueAndMissingResultHaveTheSame404_AC_009_5_E18`, `limitsAnEmployeeToTheirReportedIssues_AC_009_1_AC_009_5_E18` | 404 MSG04, same as a missing row |
| E19 | `projectId` the user cannot see | `rejectsProjectFilterOutsideManagedAndResolverMemberships_AC_009_6_E19` | 403 MSG08 |
| E20 | No `SourceTicketAccess` bean | `noSourceTicketAccessBeanRestrictsAllTicketsEvenWithAStoredTitle_AC_009_4_E20` | Tickets not listed; `restrictedSourceCount` counts them |
| E21 | Jira refuses the Duplicate link | `mapsTheTrackerRefusalTo502AndPreservesItsFailureTimeline_E21`, `answersJiraRefusalWith502Msg06_E21` | 502 MSG06; reason on the timeline |
| E22 | Legacy row with null new fields | `legacyRowsKeepNullsUntilAnOutcomeOrClassificationFilterIsApplied_E22` | Listed with nulls; dropped by the outcome/classification filters |

## Coverage
CI publishes no per-feature coverage figure. Every branch of `decideDuplicate`, every filter-validation branch of `list`, and every port-default path has at least one test. Two paths have no test: 401 on the detail and duplicate endpoints (they use the same `@PreAuthorize` as the list), and `readSources` skipping an unreadable `sources_used` value.

## Result
All checks pass. No test fails.
