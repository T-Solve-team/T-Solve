# Test Report: platform-console — Task 18: signup-review-fixes

**Attempt:** 1 · **Date:** 2026-12-23 · **Code:** uncommitted tree over `e905adbb`, the same before and after the runs

**Commands of this review**
- Backend: `mvn -B verify -Dtest=SignupReviewServiceImplTest -Dit.test=ProvisioningTimeoutJobIT,SignupApproveIT,SignupApproveRaceIT`
- Frontend: `npx vitest run` on `SignupsPage.test.tsx` and `catalog.test.ts`; `prettier --check` on the changed folders and the contract

## Results

| Check | Result |
|---|---|
| `SignupReviewServiceImplTest` | 2/2 |
| `ProvisioningTimeoutJobIT` | 6/6 |
| `SignupApproveIT` | 20/20 |
| `SignupApproveRaceIT` | 10/10 |
| Backend build, with `spotless:check` | BUILD SUCCESS, 47 s |
| `SignupsPage.test.tsx` and `catalog.test.ts` | 260/260, 45 s |
| `prettier --check` | pass |

Failed: 0 · Skipped: 0 in the backend runs, none reported in the frontend run.

## Developer's verify
Not run again. The saved logs agree with the card, and every source file is older than its log, except the generated client file, which `generate:api` writes itself.

| Check | Result |
|---|---|
| `mvn spotless:check test` | 5498, 0 failures, BUILD SUCCESS |
| Area ITs | 36, 0 failures |
| `format:check`, `lint`, `typecheck`, `build` | pass |
| vitest, changed area | 306/306 |
| `generate:api` | no further diff |

Full suites: not run yet; CI runs them on the PR.

## Failing first
The logs from before the code show 10 of 36 ITs and 9 of 260 web tests failing, all on the new behaviour. The AC-004.10 test passed at once, because that behaviour already existed (Task 18 says so).

## Coverage
Not measured. The task sets no threshold.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace platform-console STORY-004` → exit 0, `10/10 acceptance criteria have a test`.

## Failures
None.

## Notes
- The ITs use a mocked `WorkspaceProvisioning`. The refusals they throw were compared by reading with `WorkspaceRules`, and they match.
- Not tested: the Workspace row disappearing between the two catalog reads of `reconcile`. By reading, the run logs the ERROR and the next run restores the Sign-up.
