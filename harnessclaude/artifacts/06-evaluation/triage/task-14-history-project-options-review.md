---
module: triage
feature: history-project-options
task: 14
verdict: pass
attempt: 1
date: 2026-12-22
reviewer: "Claude Opus 5.6 (inline review)"
iteration: 1
---

# Review: triage — Task 14: Project filter options of the Suggestion History (KAN-580, BUG-321)

## Summary

Squash commit `9457e389` (PR #616) does what AC-001.3 and AC-003.7 ask for. `GET /api/v1/suggestion-results/projects` answers `ManagedProjects.of(user)`, the same source the history itself uses, so a Removed Project or one in an inactive Department is no longer offered (BUG-321). The filter reads that API instead of the session. No critical or major issue. One medium issue is logged as BUG-545: the page still checks the chosen Project against the cached session.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-003.7: `SuggestionResultServiceImpl.projects` and `history` both read `ManagedProjects.of(user)`, whose query keeps ACTIVE Projects in ACTIVE Departments of an ACTIVE account holding PROJECT_MANAGER; the answer is sorted by key. 401/MSG07 and 403/MSG08 are tested through the real `SecurityConfig`. The literal path `/projects` wins over `/{issueKey}`, which a test proves. AC-001.3: All managed Projects first, then the API's keys. |
| Completeness | pass | AC-001.3 and AC-003.7 have tests that name them, and BUG-321 has its own test. |
| Correctness | pass | CI run 50331367844 of PR #616 is green; see the test report. |
| Integration | pass | The OpenAPI contract, the generated client and the MSW handler match the controller (`projectId`, `key`). The Suggestion History list and detail are unchanged. |

## Traceability

```
  ✓ AC-001.1  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-001.2  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx, frontend/src/features/triage/mocks/handlers.test.ts, frontend/src/features/triage/hooks/history-filters.test.ts
  ✓ AC-001.3  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx, frontend/src/features/triage/mocks/handlers.test.ts, frontend/src/features/triage/hooks/history-filters.test.ts
  ✓ AC-001.4  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-001.5  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx, frontend/src/features/triage/mocks/handlers.test.ts, frontend/src/features/triage/hooks/history-filters.test.ts
  ✓ AC-001.6  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-001.7  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-001.8  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-001.9  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-001.10  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx, frontend/src/features/triage/mocks/handlers.test.ts
  ✓ AC-001.11  frontend/src/features/triage/mocks/handlers.test.ts
  ✓ AC-001.12  frontend/src/features/triage/pages/TriageHistoryPage.test.tsx
  ✓ AC-003.1  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/SuggestionResultControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/ManagedProjectRepositoryIT.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionResultRecordRepositoryIT.java
  ✓ AC-003.2  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionResultRecordRepositoryIT.java
  ✓ AC-003.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/SuggestionResultControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/ManagedProjectRepositoryIT.java
  ✓ AC-003.4  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/SuggestionResultControllerTest.java
  ✓ AC-003.5  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/service/impl/WorkspaceJiraSiteIT.java
  ✓ AC-003.6  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/service/impl/WorkspaceJiraSiteIT.java
  ✓ AC-003.7  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/SuggestionResultControllerTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-001, STORY-003): 19/19 acceptance criteria have a test
```

## Issues

None blocks the verdict.

1. **Medium (BUG-545): a Project the filter offers can be cleared as soon as it is chosen.** `frontend/src/features/triage/pages/TriageHistoryPage.tsx:36` treats a `projectId` as stale unless `isProjectManagerOf` finds it in the session. The session query has `staleTime: Infinity` (`frontend/src/shared/auth/useSession.ts:44`), while the options come fresh from the API. A user made Project Manager of a Project after the page loaded sees that Project in the filter; choosing it redirects and removes the filter. Reloading the page works around it. The reverse case also remains: a link holding a Removed Project's id still passes the session check, and the history answers 403/MSG08. Suggested fix: check `projectId` against the filter's own options once they are loaded. Found by reading the code, not reproduced.
2. **Low: a failed options request is silent.** `HistoryFilters.tsx` keeps only All managed Projects when the request fails, with no message or retry. A test fixes this behaviour, and the spec does not say otherwise.

## Assumptions made

- CI is the test evidence (project rule); nothing was run locally.
- The review was written inline, not by the separate reviewer subagent. It judges from the spec, the code and the CI logs.
- `artifacts/05-implementation/triage/` has no session log for this task; the commit and PR #616 were used instead.

## Test Report

See `task-14-history-project-options-test-report.md`.
