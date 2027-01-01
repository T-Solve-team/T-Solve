# Test Report: platform-console — Task 29 and platform Task 42 (KAN-727)

**Attempt:** 1 · **Date:** 2027-01-01 · **Code:** `7dfacc362`, the head of PR #950; worktree clean

**Commands of this review**
- `gh pr checks 950` and the logs of its jobs (the full run)
- `sdd.ts trace` for platform-console STORY-013 and platform STORY-013

No test was run locally: the card forbids it.

## CI on the PR: 17 of 17 checks pass

| Job | Result |
|---|---|
| `backend-tests (unit)` | pass: 7766 tests, 0 failures, 0 skipped |
| `backend-tests (it-keycloak-a, it-keycloak-b, it-other-a, it-other-b)` | pass: 106, 192, 580 and 1286 tests, 0 failures, 0 skipped |
| `infra` | pass: all 6 checks of `provisioning-log.test.sh`, the live Viewer check included |
| `frontend-tests` (4 parts) | pass: `SignupsPage.test.tsx` 52 tests |
| `frontend-checks`, `backend`, `frontend` | pass |
| `gitleaks`, `pr-title`, `sonar`, `changes` | pass |

## Developer's verify (from the card, not run again)
- Backend `spotless:check verify` with 4 ITs: unit 7685, IT 70, 0 failures.
- Frontend checks pass, vitest 130/130. Five infra scripts pass.
- The card names no commit for this result. CI ran on the head commit, so the verdict rests on CI.

## Are the new tests real?
Read only; none was run against code without the change.
- The link tests compare whole addresses, with the id and both times.
- The retention test covers exactly 15 days and one second more.
- The live Grafana check pushes lines of another id, of no id and of another service, and expects only one line back. It
  puts the id into the query itself, so it does not prove that Grafana reads `var-ref` from the address.

## Coverage
Not measured: the spec sets no threshold.

## Acceptance Criteria → Tests
- Console AC-013.11: `SignupProgressIT`, `SignupsPage.test.tsx`
- Console AC-013.12: `SignupProgressIT`, `AttemptRecordingIT`, `ConsolePropertiesTest`, `SignupsPage.test.tsx`
- Platform AC-013.37: `infra/tests/provisioning-log.test.sh`
- Totals: platform-console STORY-013 13/13, platform STORY-013 37/37.

## Failures
None.
