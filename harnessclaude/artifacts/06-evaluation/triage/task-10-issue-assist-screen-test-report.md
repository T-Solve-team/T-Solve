# Test Report: triage — Task 10: issue-assist-screen (attempt 1)

**Date:** 2026-12-11
**Range:** repo `default` (monorepo root), `cc1ef3c4^..cc1ef3c4`. This is the squash-merge of PR #511 on `main`. Only the `frontend/src/features/triage/**` part is this task's code. The shared files it touched (`src/app/layout/menu-config.ts`, `src/shared/routing/paths.ts`, `src/shared/messages/catalog.ts`) and their tests were reviewed too. `git log cc1ef3c4..HEAD` shows no later commit on these paths, so the code on `main` is the code reviewed.

**Evidence source:** CI on PR #511, not a local run. The team rule says to verify through GitHub CI on the PR, so the reviewer did not run npm locally. The reviewer did run the traceability command.

**Commands:**
- `gh pr view 511 --json statusCheckRollup,reviews,state,mergedAt` (read-only)
- `bun harnessclaude/hooks/sdd.ts trace triage STORY-008 STORY-009` (exit 0)

## Results (PR #511 CI, merged 2026-12-11T10:56:43Z)

| Check | Conclusion |
|-------|------------|
| changes | SUCCESS |
| pr-title | SUCCESS |
| gitleaks | SUCCESS |
| frontend-checks (format:check, lint, typecheck, build, `generate:api` no diff) | SUCCESS |
| frontend-tests (1/4) | SUCCESS |
| frontend-tests (2/4) | SUCCESS |
| frontend-tests (3/4) | SUCCESS |
| frontend-tests (4/4) | SUCCESS |
| frontend | SUCCESS |
| backend-tests (unit) | SUCCESS |
| backend-tests (it-keycloak-a) | SUCCESS |
| backend-tests (it-keycloak-b) | SUCCESS |
| backend-tests (it-other-a) | SUCCESS |
| backend-tests (it-other-b) | SUCCESS |
| backend | SUCCESS |
| infra | SKIPPED (no infra change) |

In total, 15 checks passed and 1 was skipped. The CI summary does not give the number of passed tests per shard. No test failed.

### Feature tests in the range
- `frontend/src/features/triage/pages/IssueAssistPage.test.tsx`: 15 cases (`it.each` rows counted). They cover AC-009.9 (roles and menu; URL filters, paging and Back; a result recorded before Issue Assist), AC-009.10 (detail, sources, restricted count, wrong marks, timeline order; Confirm and Not a duplicate through a dialog; cancel posts nothing; actions hidden when the API disallows them), AC-008.7 (Other validation, 201 then reload and action hidden; an earlier mark keeps the action hidden), AC-009.11 (separate loading and retry per pane, MSG04 when empty, MSG04 for a 403/404 detail), E23 (open A then B while A loads: only B) and E24 (HTML in the solution and the wrong-mark text shown as text; `javascript:` Jira URL not linked).
- `frontend/src/features/triage/hooks/issue-assist-filters.test.ts`: 3 cases for AC-009.9 (URL to API params, unknown enums and a bad date pair, a filter change resets the page).
- Shared tests updated in the same commit: `app/layout/menu-config.test.ts`, `app/router/routes.test.tsx`, `app/router/route-table.test.tsx`, `shared/messages/catalog.test.ts`.

## Traceability

```
  ✓ AC-008.7  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.9  frontend/src/features/triage/pages/IssueAssistPage.test.tsx, frontend/src/features/triage/hooks/issue-assist-filters.test.ts
  ✓ AC-009.10  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ✓ AC-009.11  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-008, STORY-009): 18/18 acceptance criteria have a test
```

The block above shows only the task's four frontend criteria. The other 14 criteria (AC-008.1–008.6, AC-009.1–009.8) are backend criteria, all traced; the review lists them in full. `AC-004.5` is fe-foundation's id, cited in comments in triage's Triage History files. It is not a triage criterion.

## Coverage

CI publishes no coverage figure for this feature. By reading the code against the tests:
- **Exercised:** every filter and the URL round trip; the page reset; Back navigation; the legacy row; every detail section; both duplicate decisions and cancel; the wrong-mark validation and success path; actions hidden for an Employee and for a Resolver who already marked; loading, error and retry for each pane; an empty list; a 403/404 detail; E23; E24.
- **Not exercised:**
  - a wrong-mark 409 or 400 coming back from the server (the dialog's `applyApiErrors` / `showMessage` branch);
  - a duplicate-decision failure (502 MSG06);
  - the "Clear date range" button with an invalid URL range;
  - an Employee with no Project memberships (the Project filter with only "All Projects", review Issue 3).

## Browser check

The browser check at 1366 × 768 for each Role (spec Definition of Done, Task 10 Verification) was **not done**: this review environment has no browser. It is recorded as not done, not as a failure. It remains open before the module completes.

## Defects

None logged in `docs/bug-log.md`. The review's findings are process/contract points (Medium) and Low/Nit hardening items. None is a bug against an acceptance criterion.
