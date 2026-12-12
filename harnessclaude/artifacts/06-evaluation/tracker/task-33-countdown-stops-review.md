---
module: tracker
feature: countdown-stops
task: 33
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: tracker Task 33 — Stop the countdown (PR #531, stacked on #528)

Range: `git diff feat/KAN-544-tracker-countdown-schedule...HEAD`. Verdict: APPROVE (no CRITICAL; four non-blocking findings).

## Summary
`CountdownStopCheck.check` follows the design order: not open, Reporter comment, assignee changed by a person, Resolver
comment, urgent priority. Done is decided from the Issue state read once. Comments are read once and reused for steps 2
and 4. The Reporter path calls `IssueHandover.handOver` and never stops the row itself. The recorder sets STOPPED when the
outcome changes, and a test with the real recorder checks the order. `JiraUnavailableException` from the hand-over
propagates. `CountdownServiceImpl:336` releases the claim with no attempt and no record, and the row stays due
(row 105). A test runs two ticks through the real service. `CountdownStopCheck` is not `@Transactional`. Only DB writes
(`stopRunningCountdown` plus the timeline event) run in `CountdownTransactions.run`, so no Jira call sits inside a
transaction. Only author and time are read from comments, and the logs carry only the issue key and a reason code.

## Criteria
| Criterion | Result |
|---|---|
| Functionality | PASS: AC-018.4, AC-018.5, TR5 and rows 96-99, 105 behave as designed |
| Completeness | PASS: all five checks, all four reason codes and the hand-over cause `REPORTER_COMMENTED` |
| Correctness | PASS: `Countdown*Test` run here, 73 tests (24 + 29 + 20), 0 failures. Exit 0 |
| Integration | PASS: the existing catch in `CountdownServiceImpl` already routes the outage and the 401 case. `CountdownTestFactory` now passes a mock stop check |

## Stage 1: spec compliance
| # | Criterion | Status | Evidence |
|---|---|---|---|
| 1 | AC-018.4 Reporter comment after the Automatic comment leads to a hand-over, HANDED_TO_PERSON | PASS | `CountdownStopCheck.java:98-109`; tests lines 104, 121 |
| 2 | Reporter comment at or before the Automatic comment is ignored (row 99) | PASS | `commentsAfter` filter; test line 409 |
| 3 | AC-018.5 priority High / Highest, ignoring case (row 97) | PASS | `isUrgentPriority`; 4-value parameterised test |
| 4 | AC-018.5 assigned by a person (OD5); the Jira App's own account excluded (row 98) | PASS | `assignedByPerson`; tests lines 286, 395 |
| 5 | AC-018.5 Resolver comment, using the Project's Resolvers' linked Jira accounts | PASS | `hasResolverComment`; test line 317. A non-Resolver or unlinked author continues (line 424) |
| 6 | Row 96 Issue Done gives ISSUE_NOT_OPEN, outcome unchanged | PASS | test line 350 (`record(key, null, null, event)`) |
| 7 | Row 105 hand-over meets 503 | PASS | tests lines 178 and 194 |
| 8 | AC-021.7 nothing but author and time | PASS | the comment mapping has no body field; log test line 536 |

## Stage 2: findings
CRITICAL: none.

Informational (do not block):
1. MEDIUM `CountdownStopCheck.java:218-226` (`sinceTime`). It reads comments and assignee changes since `countdown_from`.
   The schedule task shifts `countdown_from` of PENDING rows after a pause (design "Pause and resume"), so a Reporter or
   Resolver comment, or a person's assignment, made between the Automatic comment and the shifted `countdown_from` is never
   seen for that row. The spec says "after the Automatic comment". Fix: use `row.getCommentedAt()` as `since` when it is
   non-null and fall back to `countdown_from`. This needs a design note, since the design says `countdown_from`. No test
   covers a shifted `countdown_from`.
2. LOW `CountdownStopCheck.java:147-162` (`assignedByPerson`). Any `assignee` changelog item by a non-App author stops the
   countdown, including an unassign or an assignment to a non-Resolver or to the Reporter. The reason code is
   `RESOLVER_ASSIGNED`. This matches OD5 (a) as decided, but TR5 says "a Resolver has been assigned". `TrackerAssigneeChange`
   carries no target. Record this under "Assumptions made", or add the target when KAN-543 stores it. Not a defect against
   the decided design. An automation rule that assigns after the comment also counts as a person (author is not the App).
3. LOW `CountdownServiceImpl.java:354-365`. A stop-check read answering a non-401 4xx (a deleted Issue, 403) goes to
   `recordAttemptAndRelease`, so these reads share the attempt counter that AC-018.8 reads for the close step. Verify that
   this is intended. The test at `CountdownStopCheckTest.java:524` covers only 401 propagating.
4. LOW tests. (a) The row 98 default-assignee test (line 379) feeds the mock a `BEFORE_COMMENT` change. It proves the
   code's own time filter, not that a creation-time default assignee leaves no changelog entry, which is the real
   reason it continues. (b) `isNotTransactional...` (line 557) is a reflection check on an annotation, which is a weak
   guard. (c) There is no test for a blank or null Reporter account id, or for a null `authorAccountId` on an assignee
   change, though the code handles both. (d) Both a Reporter comment and a Resolver comment in the same read is in the
   order test. The ordering test is otherwise genuine: each reorder of steps 2-5 would fail it.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-018`: AC-018.4 ✓ and AC-018.5 ✓, both covered by `CountdownServiceImplTest`
and `CountdownStopCheckTest`. Task 33 adds no new criterion. AC-021.7 is covered by the log test above.

## Test report
`D:/apache-maven-3.9.9/bin/mvn.cmd -q test -Dtest='Countdown*Test'` in `backend/` exited 0. The surefire reports list
JiraClientCountdownTest 24, CountdownServiceImplTest 29 and CountdownStopCheckTest 20, which is 73 tests, 0 failures
and 0 skipped. I did not re-run the full verify (the card gives the developer's result and the HEAD tree is clean).
Log: `C:/Users/anime/AppData/Local/Temp/claude/s/943146933467/scratchpad/t33.log`.

## Security
Roles and personal data are touched only as Jira account ids. They are not logged or stored (test line 536). Resolver
membership comes from `ProjectResolvers`, not from anything the Jira user supplies. No finding.

## Assumptions made
- OD5 (a) is read as "any assignee change by a non-App author", with no check of the target (finding 2).
- Reviewer: full verify not re-run.
