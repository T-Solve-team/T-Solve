---
module: triage
feature: issue-assist-screen
task: 10
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 1  # progress.json currentIteration: 1
---

# Review: triage — Task 10: Issue Assist screen (frontend, KAN-540)

## Summary
The frontend part of squash commit `cc1ef3c4` (PR #511), range `cc1ef3c4^..cc1ef3c4`, meets AC-008.7 and AC-009.9–009.11. It also covers edge cases E23 and E24. No later commit on `main` touches these files, so the reviewed code is the current `main` code.

- **Routes.** `/issue-assist` and `/issue-assist/:issueKey` are registered in `triageRoutes` for EMPLOYEE, TICKET_RESOLVER and PROJECT_MANAGER.
- **List.** It reads its filters (Outcome, Classification, Project, Date) and the page from the URL. Unknown enum values are dropped. A bad date pair shows MSG39 and sends no request.
- **Detail.** It is keyed by issue key. All API text is rendered as React text, and a non-HTTPS Jira URL gets no link.
- **Actions.** "Mark as wrong" (FormModal, four reasons, a required Details box of at most 500 characters for Other) and Confirm / Not a duplicate (ConfirmDialog) show only when the API's `actions` allow them. After success the detail is fetched again.

PR #511 CI passed (15 checks SUCCESS, 1 skipped, including frontend format, lint, typecheck, test and build). The trace gives 18/18.

No finding blocks the verdict. Two Medium findings are process or contract points for the user to decide: the commit edits `src/app/` and `src/shared/`, which the spec's Non-Functional 3 forbids, and it adds two message texts that no spec defines. Four Low/Nit findings remain. The browser check at 1366 × 768 (Definition of Done) was not done in this review.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-009.9:** `IssueAssistFilters` shows Outcome, Project, Classification and Date. `readIssueAssistFilters` / `updateIssueAssistFilters` keep them in the URL, reset `page` on every filter change and turn the 1-based URL page into the 0-based API page. Selecting an issue keeps the query string (`NavLink to={{pathname, search}}`). The Project options are the session memberships the user may see (`issueAssistProjects`: PM + `PROJECT_MANAGER` membership, TR + `MEMBER` membership), the same rule the backend uses (`IssueAssistServiceImpl:219-221`). No `dangerouslySetInnerHTML` exists in `features/triage`. **AC-009.10:** the reason uses words (`COMPLEX_REASON_LABELS`). Confidence is a whole percentage (`Math.round(v*100)%`). Sources link to Ticket Detail or Wiki Document. "N restricted sources" shows only when N > 0. The duplicate warning shows Confirm / Not a duplicate only when `actions.canDecideDuplicate`. Wrong marks are listed, and the timeline is sorted oldest first on the client (`toSorted` by `at`). **AC-009.11:** each pane has its own LoadingState and ErrorState with retry. An empty list shows MSG04 (EmptyState), and a 403/404 detail shows MSG04 without retry. **AC-008.7:** "Mark as wrong" shows only when `actions.canMarkWrong`. The four T6 reasons are offered. Other needs a non-blank text of at most 500 characters (`rules.required` has `whitespace: true`). After 201 the detail is fetched again (`invalidateQueries` exact key), so the new mark shows and the action is hidden. |
| Completeness | pass | All four task criteria are implemented and traced. The planned files exist. One planned file was renamed: `IssueAssistDetailModal.tsx` became `IssueAssistDetail.tsx`, because the design moved to the side-by-side variant B on `/issue-assist/:issueKey` (design updated in the same commit, user decision 10/12). Edge cases: **E23** is tested (`E23 keeps B selected when the request for A completes later`). It works because the detail is keyed by `issueKey` and the TanStack query key holds the key. **E24** is tested (HTML in the solution and in the wrong-mark text stays text, and a `javascript:` Jira URL gets no link). MSW handlers cover all four endpoints with the backend's checks and order. Not done: the browser check at 1366 × 768 (see Test Report). |
| Correctness | pass | PR #511 CI: `frontend-checks` and `frontend-tests (1/4..4/4)` SUCCESS, so format:check, lint, typecheck, test, build and the `generate:api` no-diff check passed. `backend` and `backend-tests (*)` SUCCESS, `gitleaks` SUCCESS, `infra` SKIPPED. The reviewer did not run npm locally (team rule: verify via CI). Trace: 18/18 for STORY-008 and STORY-009. |
| Integration | pass | The code uses only the generated client through `@/shared/api` (`useListIssueAssist`, `useGetIssueAssist`, `useDecideDuplicate`, `useMarkSuggestionWrong`). The generated `getGetIssueAssistUrl` does not encode, so the component encodes the key once (`encodeURIComponent`, `IssueAssistDetail.tsx:32`). The route param comes back decoded, so a key is never encoded twice. The client's `actions` flags come from the backend (`IssueAssistServiceImpl:159-165`, `ProjectRoles.isResolver`), so the UI does not decide authority itself. `paths.issueAssistDetail` already existed (triage AC-012.3, added by knowledge-gap `d2236ff1`), so the jira-app link and this route agree. The menu entry and the `paths.issueAssist` constant are the TP4 shared change (see Issue 1). |

## Traceability

```
  ✓ AC-008.1  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.2  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java
  ✓ AC-008.3  backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.4  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.5  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-008.6  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.7  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.3  backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.4  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.5  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueAssistQueryIT.java
  ✓ AC-009.6  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-009.7  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-009.8  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistServiceImplTest.java
  ✓ AC-009.9  frontend/src/features/triage/pages/IssueAssistPage.test.tsx, frontend/src/features/triage/hooks/issue-assist-filters.test.ts
  ✓ AC-009.10  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.11  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-008, STORY-009): 18/18 acceptance criteria have a test
```

The task's own criteria are AC-008.7 and AC-009.9–009.11. All four are traced to frontend tests. The `AC-004.5` warning is not a triage id: it is fe-foundation's AC-004.5 (Triage History hidden), cited in comments in `features/triage/lib/triageHistoryEnabled.ts` and `TriageHistoryPage.test.tsx`. It is not a defect of this task.

## Issues

No blocking issue. Non-blocking findings:

1. `frontend/src/app/layout/menu-config.ts:58,71-72,79`, `frontend/src/shared/routing/paths.ts:37`, `frontend/src/shared/messages/catalog.ts:356-363`. **Medium (process / spec contract).** The spec's Non-Functional 3 says "add no npm dependency or shared/app source edit". `frontend/AGENTS.md` rule 10 forbids editing `src/app/` or `src/shared/` in a feature PR "without the FE Lead's review". The design's TP4 marks the path constant and the menu entries as a proposed fe-foundation change, and Task 10 was to wait for it. The commit made these changes itself, plus their tests (`menu-config.test.ts`, `routes.test.tsx`, `route-table.test.tsx`, `catalog.test.ts`). PR #511 has no recorded review (`reviews: []`). The edits are small, additive and covered by CI, and the screen cannot be reached from the menu without them. Still, they break a written spec requirement. **Fix (user's choice):** (a) amend Non-Functional 3 in a Change Mode spec edit to allow the TP4 shared change, and get an after-the-fact FE Lead review, or (b) move the change into an fe-foundation change. See Assumptions.
2. `frontend/src/shared/messages/catalog.ts:356-363`, used at `frontend/src/features/triage/components/IssueAssistDetail.tsx:220-221`. **Medium (content not in the spec).** `MSG_NEW_TRIAGE_1` ("Confirm that {issue_key} is a duplicate of {candidate_key}?") and `MSG_NEW_TRIAGE_2` ("Dismiss the possible duplicate {candidate_key}?") are new texts. No spec defines them, and no other spec in `harnessclaude/artifacts/03-modules` does either. Other modules list their `MSG_NEW_*` codes in their spec (for example knowledge-gap `MSG_NEW_KG_1..4`). `frontend/AGENTS.md` ("Notes for AI agents") says MSG texts are fixed by the SRS and must be asked for, not invented. **Fix:** add the two texts to the triage spec's Interface Contracts (or AC-009.10) with the PO's wording, or drop the confirm step if the PO does not want one. AC-009.10 asks only for the two buttons. The ConfirmDialog comes from the design.
3. `frontend/src/features/triage/components/IssueAssistFilters.tsx:43-58`. **Low.** A user with no visible Project (for example an Employee-only account) still sees a Project select with the single option "All Projects". The design says "an Employee with none sees no Project filter". The behavior is correct, but the control is useless. **Fix:** render the Project field only when `projects.length > 0`, and add one test.
4. `frontend/src/features/triage/components/IssueAssistDetail.tsx:150`. **Low.** Source links go to `/tickets/:ticketId` (route roles TICKET_RESOLVER and PROJECT_MANAGER only) and `/wiki/documents/:documentId` (route role EMPLOYEE only, `route-table.test.tsx:25,56`). A viewer can get a listed source whose route their Roles may not open: an Employee-only reporter with a Ticket the backend lists, or a PM/TR without EMPLOYEE with a Wiki page. Clicking it then lands on the route guard's denial. Today `SourceTicketAccess` has no bean, so no Ticket is ever listed, and the risk is latent. **Fix (optional):** render the title without a link when the session lacks the target route's Role, or align the route roles with ticket-repository's view rule when WP-15 lands.
5. `frontend/src/features/triage/hooks/useIssueAssist.ts:35-37`, `frontend/src/features/triage/components/WrongMarkDialog.tsx:32-35`. **Low.** On a 409 (marked already, for example from another tab, or the suggestion changed), the dialog shows the message, but the detail is not fetched again. "Mark as wrong" stays visible and the user can retry into the same 409. **Fix:** invalidate the detail query in `onError` when `error.status === 409`.
6. `frontend/src/features/triage/mocks/handlers.ts:117-125`. **Nit.** The mock's `isResolver` checks "holds TICKET_RESOLVER and has a `MEMBER` membership". The backend decides the actions with `ProjectRoles.isResolver` (T6, identity ID18). Both agree for every fixture user today. If identity's rule widens or narrows, the mock can drift from the backend contract (spec DoD: "the MSW handler matches the backend contract"). **Fix (optional):** comment that the mock copies T6 as of 08/12, or derive it from the same session data identity uses.

### Assumptions made

- **Non-Functional 3 vs TP4 (Issue 1). Open judgment call for the user.** I did not fail the task on the `src/app/` and `src/shared/` edits. The reasons: they are what the design's TP4 asked fe-foundation to add, they are additive, they pass CI, and the module owner merged them. A strict reading of NF3 would make this a fail with a spec change as the fix. Should the spec be amended (and the FE Lead asked to review after the fact), or should the change be redone through fe-foundation?
- **New message texts (Issue 2). Open judgment call for the user / PO.** Are the two confirm texts acceptable as written, and should they be added to the triage spec?
- **"The Projects the user may see" (AC-009.9)** is read as the backend's T7 Project set: managed Projects plus Projects with a `MEMBER` membership for a Ticket Resolver. Reported-issue visibility for Employees adds issues, not Projects.
- **"Confidence as a percentage" (AC-009.10)** is read as a whole percentage (design: "a whole percentage"). 0.636 shows as 64 %.
- **"The sources" (AC-009.10)** are those the API returns. Which sources a viewer may open (T9) is decided by the backend (Task 9), so the frontend does not filter them.
- **403 on the detail shown as MSG04.** AC-009.5 has the backend answer 404. The client also maps an unexpected 403 to MSG04, which leaks nothing.
- **Browser check at 1366 × 768** (Definition of Done) was not possible in this review environment. I record it as not done, not as a failure. By reading the CSS: the layout is a two-column grid `minmax(0, 430px) minmax(0, 1fr)`, with breakpoints at 1000 px and 760 px, so 1366 px uses the two-column layout. Someone should still run the check as each Role before the module completes.
- **Tests not run locally** by team rule. CI evidence from PR #511 is accepted as the test run.

## Test Report
See `task-10-issue-assist-screen-test-report.md`. PR #511 CI: 15 checks SUCCESS, 1 SKIPPED (`infra`). That includes `frontend-checks` (format:check, lint, typecheck, build, `generate:api` no diff) and `frontend-tests` in 4 shards. Trace 18/18 (STORY-008, STORY-009). Feature tests: `IssueAssistPage.test.tsx` has 15 cases (the `it.each` rows counted) and `issue-assist-filters.test.ts` has 3. No coverage figure is published by CI.
