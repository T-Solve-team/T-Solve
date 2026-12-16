---
module: tracker
feature: answer-open
task: 44
verdict: fail
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 44: Answer API: open a link

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `POST /api/v1/issue-answers/{token}` is in the OpenAPI first, with the generated client. `SecurityConfig` permits only these two POST paths without a session or CSRF. The Workspace comes from the Host through `TenantResolverFilter`, so another Workspace's token is not found (AC-017.5). The flow: the token is found by hash. A used or expired token, or an Issue no longer waiting, gets the earlier answer (AC-017.4). Jira is read first: Done → tokens expired; unreadable → 503 (E110, E111). Then one transaction claims the token, expires its sibling, and stores the answer and ANSWERED. SOLVED: Done transition → SOLVED_AUTOMATICALLY, CLOSED, `IssueClosedEvent(bestTicketId)` after commit (AC-017.1). A failed close → ACTION_FAILED, hand-over and the PMs told (AC-017.6). NOT_SOLVED → hand-over (AC-017.2). Jira unavailable after the claim → `AnswerFollowUpJob`. Verdict: **fail**. The countdown is stopped only by a hand-over that succeeds, so when Jira is unavailable after the answer is recorded, the Issue can still be reminded or closed for no response (AC-017.2, TR5).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | fail: AC-017.2 "stop the countdown" is not met on the deferred hand-over path (Issue 1). AC-017.1, 017.4, 017.5 and 017.6 hold |
| Completeness | pass | Trace 6/6, but the AC-017.2 test checks only the `handOver` call (mocked), never the countdown. The planned `IssueAnswerSecurityIT` (tasks.md) does not exist; the public, Host-bound chain is tested with `@WebMvcTest` + `SecurityConfig` only |
| Correctness | fail | CI green, but there is one CRITICAL finding |
| Integration | pass | OpenAPI `answerIssue` matches the controller. `IssueClosedEvent` shape as in Interface Contracts. A fix touches the countdown seam (iteration 2) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-017`:
```
trace tracker (STORY-017): 6/6 acceptance criteria have a test
  ✓ AC-017.1  IssueAnswerServiceImplTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.2  IssueAnswerServiceImplTest
  ✓ AC-017.3  IssueAnswerReasonTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.4  IssueAnswerServiceImplTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.5  AnswerTokensTest, IssueAnswerServiceImplTest, IssueAnswerControllerTest, IssueAnswerTokenRepositoryIT
  ✓ AC-017.6  IssueAnswerServiceImplTest
```
Ids in tests but not in the spec (outside these tasks): AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-010.13, AC-022.5, AC-022.7.

## Issues
1. **CRITICAL**: AC-017.2 "stop the countdown" is not met when the hand-over is deferred. This also breaks TR5 ("the Reporter has answered" stops the countdown).
   - Where: `backend/src/main/java/vn/tsolve/tracker/service/impl/IssueAnswerServiceImpl.java:261-282` (`claim`) and `:149-154` (`answer`); `IssueHandoverImpl.java:134-139` and `:175-181`; `SuggestionResultRepository.java:282` (`claimCountdown`); `CountdownServiceImpl.java:329`.
   - Expected: when a valid NOT_SOLVED token is opened, the countdown stops (AC-017.2, TR5). The edge row 112 path ("answer kept; Jira down → follow-up job") also keeps the Issue from being reminded or closed for no response.
   - Actual: `claim` stores `reporter_answer`/`answered_at` and the ANSWERED event with `outcome = null`. `IssueAssistRecorderImpl` stops a countdown only for an outcome other than WAITING_FOR_REPORTER, so only the hand-over stops it. `IssueHandoverImpl.handOver` throws `JiraUnavailableException` (issue read or assign 5xx/429/timeout) before it records any outcome. The row then stays WAITING_FOR_REPORTER with a PENDING/RUNNING countdown until `AnswerFollowUpJob` succeeds. `claimCountdown` and the tick check only `outcome = WAITING_FOR_REPORTER`; nothing in the countdown reads `reporter_answer`.
   - Consequence: when Jira comes back, the 15-minute countdown tick can run before the JobRunr retry. It can post the reminder to a Reporter who already answered, or close the Issue as CLOSED_NO_RESPONSE. After that, `finish()` returns early (outcome ≠ WAITING) and the Not solved Issue is never handed to a Resolver. The same happens to a SOLVED answer whose close met Jira unavailable: it is closed as CLOSED_NO_RESPONSE, and `IssueClosedEvent` carries the wrong outcome. If no job queue is present, `AnswerFollowUpQueue.java:77` only logs, and this becomes permanent.
   - Test gap: `notSolvedHandsTheIssueToAResolver_AC_017_2` verifies only that `handOver` is called (with a mock). No test shows the countdown stopped, and none covers a deferred hand-over.
   - Suggested fix: stop the countdown inside the claim transaction. Call `suggestionResultRepository.stopRunningCountdown(row.getId())` after `recordAnswer`, for both kinds, since the Reporter answered (TR5). Or add `and r.reporterAnswer is null` to `claimCountdown` (and `findDueCountdowns`). Add a test: NOT_SOLVED, `handOver` throws `JiraUnavailableException`, so the countdown is STOPPED and the follow-up is queued. Also add an IT showing that `claimCountdown` skips a row that has a reporter answer.

2. **Informational**: two tabs at the same moment can deadlock, and the losing request gets a 500, not "the earlier answer" (edge row 109).
   - Where: `backend/src/main/java/vn/tsolve/tracker/service/impl/AnswerTokens.java:88-94`.
   - What happens: tab A claims SOLVED (row lock on SOLVED) while tab B claims NOT_SOLVED (row lock on NOT_SOLVED). Each then runs `expireSiblings` on the row the other has locked, so PostgreSQL aborts one transaction (40P01). Data stays correct (one answer, nothing recorded by the loser), but the loser's `answer()` propagates a lock exception, so the page shows an error, not the earlier answer. `claimsATokenOnceAndExpiresItsSibling_E109` and `theSecondTabGetsTheEarlierAnswer_E109` are sequential or mocked.
   - Suggested fix: serialize on the suggestion row first. For example, run the conditional `recordAnswer` (where `reporter_answer is null`) before the token claim and treat 0 as "already answered". Or lock both tokens in a fixed order (`select … for update order by id`). Optionally map a lock failure to the earlier-answer view.

3. **Informational**: `backend/src/main/java/vn/tsolve/tracker/controller/IssueAnswerController.java:38,49` has no `@PreAuthorize`. Backend AGENTS rule 7 says every endpoint declares its roles. Expected `@PreAuthorize("permitAll()")`, as `SignInStartController.java:52` has. It is functionally harmless because `SecurityConfig` permits the paths.

4. **Informational**: `backend/src/main/java/vn/tsolve/tracker/service/impl/AnswerFollowUpQueue.java:77`. With neither the worker nor web jobs present, a follow-up is only logged, and the recorded answer is never closed or handed over. Consider an in-process fallback, like AC-011.9 for the suggestion job, or at least a timeline ACTION_FAILED event.

5. **Informational**: the planned `test/tracker/IssueAnswerSecurityIT.java` is missing. No test runs the real filter chain (Host → Workspace, no session, cross-Workspace 404, E114). E114 is covered only by a mocked `notFound()`. Suggested fix: add the IT.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-44-answer-open-test-report.md`.
