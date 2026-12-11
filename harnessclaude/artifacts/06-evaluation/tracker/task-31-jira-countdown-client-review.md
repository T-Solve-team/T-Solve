---
module: tracker
feature: jira-countdown-client
task: 31
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 31: Jira reads and writes for the countdown (PR #499, 4ddb233a..HEAD, backend only)

## Summary
The six client methods plus the `customerVisible` overload match the design table "Jira client additions" (endpoint,
paging, limits, fields read). Comment reads map only `author.accountId` and `created`; the body is never read into an
object. Errors map through the existing `call()` (429/5xx/no answer -> `JiraUnavailableException`, other 4xx ->
`JiraRejectedException`, status only, no cause); a property 404 gives empty. Malformed answers become
`JiraUnavailableException(0)`. `JiraClientCountdownTest` covers every test line of Task 31 with AC ids in the names.
No blocking finding; four Low items.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `commentAuthorsSince` (`JiraClient.java:410-444`): `GET .../comment?orderBy=-created&startAt&maxResults=100`, stops at the first comment not after `since`, at most 10 pages. `assigneeChangesSince` (`:446-486`): `GET .../changelog?startAt&maxResults=100`, keeps entries after `since` having an item with `field = assignee`, author and time of the history entry, at most 10 pages. `issueProperty` 404 -> empty, `value: null` -> empty. `setIssueProperty` `PUT` with the value as body. `addComment(..., true)` adds `properties:[{key:"sd.public.comment",value:{internal:false}}]`, `false` sends the old body (TR9). `doneTransition` returns the first transition whose `to.statusCategory.key` is exactly `done`, else empty. `transition` posts `{transition:{id}}`. |
| Completeness | pass | Interface (`TicketTrackerClient`), implementation, two DTO records (`TrackerCommentMeta`, `TrackerAssigneeChange`), one test class. The property and visible-comment methods are included because KAN-543 had not added them (design row 100: same signatures). Nothing outside the task. |
| Correctness | pass | `JiraClientCountdownTest`: 24 tests, 0 failures (worktree surefire report, `Tests run: 24, Failures: 0, Errors: 0, Skipped: 0`, the developer's run). I could not re-run it: `mvn` is not on this shell's PATH (exit 127). SuggestionResultRepositoryIT and ConventionGuardIT not re-run (per the card). |
| Integration | pass | The old `addComment(account, key, paragraphs)` now delegates to the new overload with `false`, same request body as before, and gains null/blank argument checks; its only caller is `SuggestionCommentServiceImpl:45`, which passes real values. `JiraClient` is the only implementer. Authentication, timeouts and `call()` are reused. |

### Design / convention checks asked for
- Endpoint and query parameters: match design lines 396-400 (URLs pinned in tests via `requestTo`).
- Timestamps: `JIRA_TIMESTAMP` = `ISO_LOCAL_DATE_TIME` + `[XXX][XX][X]` parses `+0700`, `+07:00`, `Z`, `+00:00` and
  fractional seconds to `Instant`; the tests use all of them. A missing offset or an unparsable value ->
  `JiraUnavailableException(0)` (fails closed, the job retries).
- Missing author (deleted user or app): `optionalText` gives `authorAccountId = null`; the record allows it and a test
  pins it. The caller (Task 33) must treat null as "not the Reporter, not a Resolver".
- Logging: no logger is added; exceptions carry the status only; tests assert the secret marker, email and token reach
  no DTO, exception message or captured log output (E101, AC-021.7). Meets AGENTS.md section 9.
- No outbound call inside `@Transactional`: none added.
- Style: same shape as the existing methods (`call(...)`, `items(...)`, `requiredString`, `optionalText`); the repeated
  key/blank guards follow the file's existing style.

## Traceability
```
trace tracker (STORY-018): 1/8 acceptance criteria have a test   (tool output)
✗ AC-018.1, 018.2, 018.4, 018.5, 018.7  "ambiguous": JiraClientCountdownTest also matches the workspace module's spec ids
✓ AC-018.3  IssueAssistPortsTest, IssueAssistContextIT
✗ AC-018.6, 018.8  no test (Tasks 32 and 35, not this task)
```
The "ambiguous" rows are a harness mapping gap, not a missing test: `sdd.ts trace` cannot tell tracker from workspace
because both specs have AC-018.x and the `module.md` `paths` do not separate them. The test file does carry the ids.

| Task 31 test line | Test |
|---|---|
| AC-018.4/018.5 authors after `since`, stop when older, at most 10 pages (row 102) | `readsCommentAuthorsAfterSinceAndStopsAtCutoff_...`, `pagesCommentAuthorsNewestFirstUntilOlderThanSince_E102_...`, `capsCommentAuthorReadsAtTenPages_E102_...`, `readsAssigneeChangesAfterSinceSkippingOtherFieldsAndEarlierEntries_...`, `pagesAssigneeChangesAndCapsAtTenPages_E102_...` |
| AC-021.7 body secret reaches no DTO, log or exception (row 101) | `keepsCommentBodySecretsOutOfDtosLogsAndExceptions_E101_AC_021_7` (the changelog test also checks a marker) |
| AC-018.7 property 404 -> empty, PUT body | `readsIssuePropertyValueAndReturnsEmptyOn404OrNullValue_AC_018_7`, `putsIssuePropertyValueThroughTheGateway_AC_018_7` |
| TR9 `sd.public.comment` only when visible | `sendsCustomerVisiblePropertyOnlyWhenVisible_TR9_AC_016_4_AC_018_1` |
| AC-018.2 first `done` target, none -> empty | `picksFirstDoneTransitionAndReturnsEmptyWhenNoneExists_AC_018_2`, `postsTransitionIdThroughTheGateway_AC_018_2` |
| status mapping as AC-013.7 | `reportsClientErrorsAsRejected...` (400/401/403/404), `reportsServerErrorsAndRateLimitsAsUnavailable...` (500/503/429), timeout, malformed |

Extra coverage: bad cloud id (AC-012.9) and null/blank arguments, all without a Jira call.

## Issues
No Critical or High finding.

1. Low — `JiraClient.java:446-486` (`assigneeChangesSince`) — Jira's changelog endpoint returns oldest first, so on an
   Issue with more than 1000 history entries the 10-page cap drops the newest ones and a recent person assignment is
   missed (the countdown would go on). The design fixes "at most 10 pages", so this is as designed. Fix: none now;
   note it as a known limit, or read from the last page using `total` (a design change).
2. Low — `JiraClient.java:410-444` (`commentAuthorsSince`) — if all 10 pages hold only comments newer than `since`, the
   1000 newest come back and older ones are not seen. Reads are newest-first, so a stop check asking "any comment after
   `since`" is unaffected. Fix: none.
3. Low — `JiraClient.java` (`issueProperty`) — a 404 for a missing Issue and a 404 for a missing property both give
   empty (design: "404 -> empty"). A step on a deleted Issue would read "nothing reminded yet". Fix: none here; keep
   the Issue state read before the property read in Tasks 33/34, so a deleted Issue is found first.
4. Low (process) — `sdd.ts trace tracker STORY-018` reports five Task 31 criteria as "ambiguous" with the workspace
   module. Fix: add `paths` that separate the two modules in their `module.md`, so trace and `audit` show 018.1,
   018.2, 018.4, 018.5, 018.7 as covered.

## Assumptions made
- A comment or changelog entry with a timestamp equal to `since` is not "after" it (`!isAfter`); tested for both
  methods. The design says "after `since`"; consistent.
- `doneTransition` matches the category key `done` case-sensitively, as Jira returns it (the test pins `Done` as no match).

## Test Report
`harnessclaude/artifacts/06-evaluation/tracker/task-31-jira-countdown-client-test-report.md`
