# Test Report: platform-console — Tasks 26, 27, 28 and platform Task 41 (KAN-726)

**Attempt:** 2 · **Date:** 2027-01-01 · **Code:** `ecc4e56d7`, same commit as the head of PR #946, no code change after it

**Commands of this review**
- `gh pr checks 946` (the full run)
- `bash infra/tests/seed-reset.test.sh` and `bash infra/tests/service-env.test.sh`, in a scratch copy outside the repo
- `sdd.ts trace` for platform-console STORY-013 and platform STORY-013

The backend and frontend tests were not run again here: the card forbids it.

## CI on the PR: 17 of 17 checks pass

| Job | Result |
|---|---|
| `infra` (failed in attempt 1) | pass |
| `backend-tests` (unit, 4 integration groups), `backend` | pass |
| `frontend-checks`, `frontend-tests` (4 parts), `frontend` | pass |
| `gitleaks`, `pr-title`, `sonar`, `changes` | pass |

## Developer's verify (from the card, not run again)
- Backend `spotless:check test`: 7681, 0 failures. `ProvisioningRaceIT` and `ProvisioningUndoIT`: 7, 0 failures.
- Infra scripts pass. Frontend format, typecheck and build pass, lint 0 errors, vitest `platform-console` 128/128.

## Are the new tests real?

| Test | Check | Result |
|---|---|---|
| BUG-834 in `seed-reset.test.sh` | Run with the script of `b77dc918d` | Fails: "BUG-834 reset must truncate provisioning_attempt" |
| The same | Run with the fixed script | Passes |
| BUG-833, KAN-563 check in `service-env.test.sh` | CI failed on it at `b77dc918d` | Passes now |
| BUG-835 | The probe of attempt 1 gave `UNEXPECTED` for the same call | The test expects `KEYCLOAK_NO_ANSWER` |
| BUG-836 to BUG-840 | Read only, not run without the fix | The assertions contradict the old code |

## Coverage
Not measured: the spec sets no threshold.

## Acceptance Criteria → Tests
- platform-console STORY-013: 11/13. ✗ AC-013.11, ✗ AC-013.12 (KAN-727).
- platform STORY-013: 36/37. ✗ AC-013.37 (KAN-727).

## Failures
None in CI. In the scratch copy `service-env.test.sh` reported BUG-335, only because the copy had no `.env.example`.

## Notes
- The reset was not run against a real stack. Attempt 1 ran the same `TRUNCATE` list on PostgreSQL 16 and it succeeded.
