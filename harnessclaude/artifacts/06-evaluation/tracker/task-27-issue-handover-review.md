---
module: tracker
feature: issue-handover
task: 27
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 27: Hand an Issue to a Resolver (PR #488, a362a6d4)

## Summary
The hand-over matches the design flow and OD2/OD3/OD4 (all decided a). No Jira call sits inside a transaction
(`IssueHandoverImpl` is not `@Transactional`; `IssueAssistRecorderImpl.record` is the only transaction and runs after
the Jira work). A `JiraUnavailableException` on the read or on `assign` is rethrown before any record or notification,
so a retry is safe; every timeline event and notification carries a dedupe/event key. No blocking finding; one medium
and two low findings below.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-021.1 (keep assignee / assign default / OD3 unlinked kept, nobody told), AC-021.2 (OD2: one `ISSUE_HANDED_OVER` to every Resolver with fixed text, none -> PMs `NO_RESOLVER`), AC-021.5 (Resolver kept, reason on the timeline, PMs told), AC-021.7 (logs hold keys, reason codes, status only) |
| Completeness | pass | AC-021.3/021.4 are Task 28, not in this task. Edge rows 69-73 each have a test |
| Correctness | pass | 167 unit + 2 IT per the card; I re-ran the changed test classes (exit 0) and `spotless:check` (exit 0) |
| Integration | pass | Ports go through `IssueAssistPorts`; OD4 inline default (empty Jira id) gives `RESOLVER_NOT_LINKED`; the bridge is accepted by the real NotificationService (IT) |

Checks asked for:
- Order of operations: read, then optional assign, then one `recorder.record`, then notifiers. PASS.
- Unavailable on read or assign: rethrown, nothing recorded or told; tested (E72). A retry after a crash between assign
  and record sees the new assignee and takes the KEPT_ASSIGNEE path; keys `handover:<cause>` / `handover-failed:<cause>`
  (timeline) and `handover:` / `failed:<suggestionId>:...` (notification) make it idempotent. PASS.
- Follow-ups: the `assign` blank guard is correct (the caller already filters blanks); the bridge null/blank issue key
  check moved out of the `try`, so it logs a warn instead of throwing and catching; the removed 3-arg override is the
  interface default method, no behaviour change; the five countdown texts removed from `IssueAssistReasons` have no user
  in main code (grep) and return with Tasks 31/33. PASS.
- Lenient stubs: `getJiraIssueKey`/`getIssueSummary` are read in every path that reaches `notice(...)`; leniency only
  matters in the argument-validation and unknown-key tests, where no row is used. `getId`/`getProjectId` stay strict.
  It hides no gap.
- Test names end with the AC id (an `E<row>` marker may precede it). PASS.
- backend/AGENTS.md: constructor injection, no Lombok, SLF4J without personal data, interface + impl, spotless. PASS.
- Privacy: the notice title is the Issue summary (the existing IssueNotice design); it is never logged or written to
  the timeline; `text` is never set on HANDED_OVER/ACTION_FAILED. PASS.

## Traceability
```
✓ AC-021.1  IssueHandoverImplTest, IssueAssistPortsTest, JiraClientIssueStateTest, IssueAssistNotificationBridgeTest, IssueAssistContextIT
✓ AC-021.2  IssueHandoverImplTest, IssueAssistPortsTest, IssueAssistNotificationBridgeTest, IssueAssistContextIT
✗ AC-021.3  Task 28 (out of scope)
✗ AC-021.4  Task 28 (out of scope)
✓ AC-021.5  IssueHandoverImplTest, IssueAssistPortsTest, JiraClientIssueStateTest, IssueAssistNotificationBridgeTest, IssueAssistContextIT
✓ AC-021.6  IssueAssistRecorderImplTest, IssueOutcomesImplTest, SuggestionResultRepositoryIT
✓ AC-021.7  IssueHandoverImplTest, IssueAssistRecorderImplTest, bridge and client tests
```

## Issues (none blocks)
1. MEDIUM — `IssueHandoverImpl.java:99-102`: `cause` is only checked for blank. The timeline `dedupe_key` is
   `VARCHAR(100)` (changeset 075) and the key is `"handover-failed:" + cause`; a cause over 84 characters makes
   `record` fail with a DB error after Jira was already assigned (a retry recovers through the KEPT_ASSIGNEE path, but
   this call fails). Fix: reject a cause longer than 80 characters or not matching `[A-Z_]+` with
   `IllegalArgumentException`, and add a test.
2. LOW — `IssueHandoverImpl.java:110-115, 120-122`: with no Jira account or a refused read, the Resolver is recorded as
   null and a HANDED_OVER event with no Resolver is written. AC-021.5 says keep the Resolver in T-Solve; the default
   Resolver is not consulted here. Defensible (the Issue may have an assignee we could not read), but design.md does
   not say so: decide, and document it or pass `ports.defaultResolver` as the kept Resolver.
3. LOW — `IssueAssistNotificationBridge.java:66-72`: a notifier failure after `record` is swallowed, and the caller
   never retries, so that notification is lost. Accepted as designed (best effort); noted so Task 28 does not assume
   otherwise.

## Assumptions made
- The 167/2 test counts are the developer's; I re-ran only the changed classes (IssueHandoverImplTest,
  IssueAssistNotificationBridgeTest, JiraClientIssueStateTest, IssueAssistPortsTest, IssueAssistRecorderImplTest) and
  spotless, since the card gives a verify result and the code is unchanged since (HEAD a362a6d4, clean tree).
- `issue-handover` is `in-progress` in progress.json; proposed status after merge: `passing` (the card did not ask me
  to change it).

## Test Report
See `task-27-issue-handover-test-report.md`.
