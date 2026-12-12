---
module: tracker
feature: countdown-reminder
task: 34
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 34: Post the reminder

## Summary
Reviewed only the Task 34 diff (`feat/KAN-544-tracker-countdown-stop...HEAD -- backend`, 7 files). The step matches design "Reminder": property read, then comment lookup by prefix, then post, then property merge, then one short DB transaction with a conditional update. No blocking finding. The ReminderText text is identical to OD11 (compared with design.md and asserted verbatim in ReminderTextTest). Verdict: APPROVE.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.1 post once, name the close time, write `reminded`, CLOSE_DUE with due = `plus(reminded_at, Y)`. AC-018.7 `reminded` present means no post and its time adopted. AC-018.3 off means nothing posted (CountdownReminderStep, `!autoClose.enabled()` guard). TR9 customer-visible when project type is `service_desk`. |
| Completeness | pass | Rows 87, 88, 100 each have a test. Property read/write failure propagates to the service's JiraUnavailable/Rejected catch (CountdownServiceImpl:354-373), so the attempt is recorded and nothing is written. |
| Correctness | pass | `mvn -q test -Dtest='Countdown*Test,ReminderTextTest'` exit 0 (log C:/Users/anime/AppData/Local/Temp/t34-unit.log). Developer-reported full run: unit 4555, ITs 34 pass. |
| Integration | pass | Uses existing `TicketTrackerClient.findComment/addComment(customerVisible)/issueProperty/setIssueProperty` and `IssueAssistRecorder.record(key,null,null,events)`. |

## Focus checks
- Never a second reminder: property `reminded` skips both lookup and post. Crash after post and before the property write: the next tick's `findComment(PREFIX)` finds it, posts nothing, writes the property. markReminded is conditional on `countdown_state='REMINDER_DUE'` and `outcome=WAITING_FOR_REPORTER`, and the event is recorded only if it returns > 0.
- Property merge: `mergeReminded` deep-copies the existing object and puts `reminded`, so `commented` is kept. A non-object or missing property gives a new object.
- Close time: `workingHours.plus(...)` (now+Y when posting, reminded+Y when adopted), formatted in `workingHours.current().timeZone()`.
- No Jira call in a transaction: the step is not `@Transactional`; only `markReminded` and `recorder.record` run inside `CountdownTransactions.run` (CountdownReminderTest:639 asserts it).
- Logging: only issue key and state; a test captures output (AC-021.7, CountdownReminderTest:613).

## Traceability
`sdd.ts trace tracker STORY-018`: AC-018.1, AC-018.3, AC-018.7 each have tests (CountdownReminderTest, ReminderTextTest, SuggestionResultRepositoryIT, CountdownServiceImplTest). AC-021.7 covered by CountdownReminderTest:613.

## Issues
No blocking issues. Informational:
1. LOW — CountdownReminderStep (comment-adopted branch) — when a comment is adopted by prefix (row 87), `reminded_at` and `due` are set from `now`, so the close time named in that older comment can precede the real due time by the retry delay. Design says "adopt it" without a time source, so acceptable. Fix if wanted: use the comment's created time.
2. LOW — AssistIssueProperty:33-40 — read-modify-write of `tsolve.assist` could overwrite a `commented` written between read and write. The window is tiny (the Automatic comment is posted long before the reminder). Fix if wanted: re-read just before the write.
3. INFO — JiraClient.findComment:137 reads one page of comments. Existing Task 31 code, not in this diff.

## Test Report
Ran `D:/apache-maven-3.9.9/bin/mvn.cmd -q test -Dtest='Countdown*Test,ReminderTextTest'` in backend/: exit 0. I did not re-run the full verify; the working tree is clean at 204231f0 and the developer's full result is given.
