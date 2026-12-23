---
module: platform-console
feature: signup-review-fixes
task: 18
verdict: pass
attempt: 1
date: 2026-12-23
reviewer: Claude Code (tsolve-code-reviewer, for Hiếu)
iteration: 1
---

# Review: platform-console — Task 18: Sign-up review fixes (KAN-601, BUG-542)

## Summary
Judged on the uncommitted tree of `fix/KAN-601-platform-console-signup-review` over `e905adbb`. The code does what AC-004.4, .5, .6, .7 and .10 ask. No Critical finding, no security finding, no failing test. **Verdict pass.** Two non-blocking findings are under Issues.

An earlier review the same day stopped without a verdict because `SignupsPage.tsx` was written after the frontend checks. The developer re-ran them on the final tree, so this is attempt 1.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Each criterion of the task is met, see Traceability. Edges E1, E2, E19 and E20 have tests. |
| Completeness | pass | Everything in Task 18 is there: first-Admin check, field refusals, 409 texts, contract, mock, `MSG155`, BUG-542 row. Nothing outside the task or the card's decisions was added. |
| Correctness | pass | 38 backend and 260 frontend tests pass in this review. Saved logs show the new behaviour's tests failing before the code (10 backend, 9 frontend). |
| Integration | pass | `platform` is unchanged. The new `params` match the refusals that `WorkspaceRules` throws, and the contract lists them, the 404 and all five 409 statuses. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace platform-console STORY-004` → exit 0, `10/10 acceptance criteria have a test`. It warns about ids in tests that are not in this spec: AC-001.61, AC-013.13, AC-013.20, AC-013.6.

| AC | Evidence | Status |
|---|---|---|
| AC-004.4 | `signup-review.ts` `conflictText`, also used by the Reject dialog; web test "says what happened to a $status Sign-up and reloads the list (BUG-542)"; `staleOrUnknownNeverCreatesOrAudits` | PASS |
| AC-004.5 | A failed step sends `step` only and the screen keeps "Try again"; `failedCreateKeepsHoldAndLastActorWithoutEmail`, web tests with the step `migrate` | PASS |
| AC-004.6 | `SignupReviewServiceImpl.refused`: MSG155, MSG125, MSG138, MSG139, MSG126, or the sentence. Four `SignupApproveIT` tests. Web tests check the message, no "Try again", Reject offered, Approve enabled, and the prefilled reason for a taken name or domain | PASS |
| AC-004.7 | `approveFinished`: approves only with a first Admin, otherwise one ERROR per run with ids only; `ProvisioningTimeoutJobIT` (E2, E19, no such Workspace) | PASS |
| AC-004.10 | `approveClaim`: 409 and an ERROR with both ids, or 200 when the check approved the same Workspace; `lateSuccessAfterNewDecisionChangesNothingAndLogsIds` (four decisions) and the READY row of `lateSuccessKeepsWorkspaceWhetherJobFoundItOrRestoredPending` | PASS |
| AC-004.1, .2, .3, .8, .9 | Not changed by this task; their tests pass | PASS |

## Issues

CRITICAL: none.

Informational (does not block):
1. `harnessclaude/artifacts/05-implementation/platform-console/task-18-signup-review-fixes.md`, Hand-off lines 1 and 5: two statements are wrong.
   - Line 1 says the run "restores a missing Workspace row". It moves the *Sign-up* back to PENDING_APPROVAL.
   - Line 5 says any `create` that runs past the timeout and then fails leaves the Sign-up APPROVED, "as AC-004.7 says". This is possible only if `create` fails after it recorded the first Admin, and the spec does not name that case.
   - Fix: correct both lines.
2. `frontend/src/features/platform-console/pages/SignupsPage.tsx`, 502 branch: no test covers a refusal code that the web catalog lacks (the screen then shows the sentence or MSG06). Every code the backend sends today is in the catalog.
   - Fix: add one row to the "refused $field" test when that code is next changed.

## Assumptions made
- `WorkspaceProvisioningService.create` records the first Admin and then reads the row once more. If that read fails while the timeout check approves, `create` removes the Workspace and the Sign-up stays APPROVED. It needs a claim older than the timeout and a failure in that short window. The spec does not name it, so it is not counted as a defect. Open for the user: accept it, or add an edge to the design.
- The `MSG155` text matches the design. It was not compared with the SRS file.
- BUG-542 has no PR number yet; the card says this is not a finding.

## Security Review — platform-console Task 18 — 2026-12-23

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | not run | not run | not run | not run |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- No new endpoint, role rule or SQL. The Operator and CSRF checks are unchanged and `nonOperatorOrMissingCsrfCannotDecide` passes.
- The new log line holds the two ids only; a test checks that it holds no email, site, domain or company name.
- The refusal sentences in `WorkspaceRules` are fixed texts and never hold the refused value. The screen renders them as text, not HTML.
- No dependency audit: no `package.json` or `pom.xml` changed.

## Test Report
38/38 backend and 260/260 frontend tests of the changed files pass. Details: `task-18-signup-review-fixes-test-report.md`. The full suites have not run on this change; they run in CI on the PR.
