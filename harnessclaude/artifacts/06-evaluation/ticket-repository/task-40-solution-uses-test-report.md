# Test Report: ticket-repository — Task 40: Solution uses (solution-uses), attempt 1

Date: 2026-12-10 · Commit range: `9ea92ea7..b49ad51e` (code `0a57c441`, harness `8a29037a`, IT fixes `b49ad51e`)

## Local runs (reviewer)

No Docker locally, so no `*IT` ran here.

| Check | Command | Result |
|-------|---------|--------|
| Backend unit tests (feature) | `mvn -o test -Dtest=SolutionUseServiceTest,TicketDetailVisibilityTest,TicketReviewTextTest` | SolutionUseServiceTest 20/20, TicketDetailVisibilityTest 26/26, TicketReviewTextTest 14/14, 0 failures |
| Backend format | `mvn -o spotless:check` | pass |
| Frontend format | `npm run format:check` | pass |
| Frontend typecheck | `npm run typecheck` | pass |
| Frontend lint | `npm run lint` | pass |
| Frontend tests (changed areas) | `vitest run` on ReviewTicketDetail.test.tsx, `src/features/tickets`, GiveFeedbackButton.test.tsx | 11 files, 109/109 pass (includes `AC-014.5 shows the Solution use count of 0 / 3`) |
| Generated client | `npm run generate:api`, then `git status src/shared/api/generated` | no diff |

## CI (GitHub Actions run 48618160238, head `b49ad51e5cacb09e86069e66e93c903c0be5027a`, attempt 2, success)

| Job | Result | Relevant classes |
|-----|--------|------------------|
| backend-tests (unit) | 4081 run, 0 fail | SolutionUseServiceTest 20/20 |
| backend-tests (it-other-a) | 396 run, 0 fail | ReviewStorageIT 4/4, ReviewQueueEventsIT 18/18 |
| backend-tests (it-other-b) | 910 run, 0 fail | SolutionUseIT 6/6, GapPortsBootIT (WithoutPortBeans 2/2, WithComponentScannedSolutionLinks 1/1), ConventionGuardIT 9/9 |
| backend-tests (it-keycloak-a / -b) | 37 / 31 run, 0 fail | — |
| frontend-checks, frontend-tests 1–4/4 | pass | — |

Attempt 1 of the run failed only in it-other-a on ReviewQueueEventsIT heartbeat timing (reported by the dispatcher; it passed in run 48615905427 and on the rerun). It touches nothing in this change; I note it as a flaky test, not a defect of this task.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-014`: 6/7. AC-014.1, .2, .4, .5, .6, .7 have tests (SolutionUseServiceTest, SolutionUseIT, TicketDetailVisibilityTest; AC-014.5 also ReviewTicketDetail.test.tsx). AC-014.3 is reported "ambiguous" (ticket-review uses the same id). It belongs to Task 41 and is out of scope here.

## Coverage

No coverage tool was run. Every public method of `SolutionUseServiceImpl` has unit and IT tests: record, replace, refusal by status, refusal by access, Resolver-only read, both id forms, count, port, and the schema.
