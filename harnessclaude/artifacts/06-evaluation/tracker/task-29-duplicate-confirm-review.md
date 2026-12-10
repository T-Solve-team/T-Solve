---
module: tracker
feature: duplicate-confirm
task: 29
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 29: Confirm a Possible duplicate (PR #492, 77dc9da9..HEAD)

## Summary
Meets AC-020.1 and AC-020.3 (STORY-020). `confirmDuplicate` validates both keys, looks up the row, returns when the
decision is already CONFIRMED, then reads the link type, links, and records DUPLICATE_LINKED through the recorder,
which sets `duplicate_decision = CONFIRMED` in the same transaction as the event insert. Every failure records
ACTION_FAILED with a reason code and throws a typed `IssueAssistActionException`. No Automatic comment, no Jira call
inside a transaction. No blocking finding; one Medium process item (direction check not noted in the PR) and four
Low items.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-020.1: `IssueAssistActionsImpl.confirmDuplicate` links, then `recorder.record(... DUPLICATE_LINKED, dedupe "duplicate-linked")`; `IssueAssistRecorderImpl` calls `markDuplicateConfirmed` only when the event was newly inserted. AC-020.3: missing type -> `DUPLICATE_LINK_TYPE_MISSING` + `LINK_TYPE_MISSING` (E79); 4xx -> `JIRA_REFUSED_<status>` + `JIRA_REFUSED` (E80); 5xx/429/timeout/no account -> `JIRA_UNAVAILABLE` / `JIRA_NOT_CONNECTED`. |
| Completeness | pass | Client methods, service, repository update, recorder hook, two new `Failure` values. Matches the design "STORY-020" block and OD1 (a). Only extra: reason `JIRA_NOT_CONNECTED` (no Jira App account), not in the design; reasonable, see Assumptions. |
| Correctness | pass | I re-ran `JiraClientIssueLinkTest`, `IssueAssistDuplicateConfirmTest`, `IssueAssistRecorderImplTest`: exit 0, no failure. CI at review time: changes, pr-title, gitleaks, frontend green; backend jobs still running. |
| Integration | pass | `TicketTrackerClient` gains two methods; `JiraClient` is the only implementer in main. `IssueAssistActions.confirmDuplicate(String, String)` is the spec signature. `JiraClient.call` maps 429/5xx to `JiraUnavailableException` and other 4xx to `JiraRejectedException` (`JiraClient.java:442-446`), so the service's two catch branches cover every outcome. |

### Link direction (asked item)
`JiraClient.linkIssues` sends `inwardIssue = issueKey` (the Issue being confirmed) and `outwardIssue = otherKey`
(the original). In Jira's data model the `inwardIssue` of a link as read from issue A is the issue A relates to with
the inward verb. Creating with inwardIssue = X and outwardIssue = Y therefore stores "X duplicates Y" (X shows the
outward verb "duplicates", Y shows "is duplicated by"). This matches the spec ("from the Issue to the other one")
and the code comment at `JiraClient.java:352-353`. I could not call the development site, so this is reasoned from
the documented model, not observed. The plan (tasks.md Task 29) requires a live check on the development site and a
note in the PR; the PR body has neither. See Issue 1.

### Idempotency, transactions, logging
- Already CONFIRMED: returns before any Jira call (test `linksOnceAndSkipsJiraOnSecondConfirm..._E81_AC_020_1`).
- Recorder replay: `insertIfAbsent` on dedupe key `duplicate-linked` returns 0, `duplicateConfirmed` stays false, and
  the `insertedCount == 0` early return skips all updates (IT `repeatedDuplicateLinkedEventSkipsDuplicateDecisionUpdate_E81_AC_020_1`).
- `markDuplicateConfirmed` is a conditional update (`<> 'CONFIRMED'`) inside the recorder's `@Transactional` method,
  with the event insert, so event and decision cannot diverge.
- `IssueAssistActionsImpl` has no `@Transactional` (a test asserts it); both Jira calls run before the recorder
  opens its transaction.
- Logs carry the key, a reason code and the status only. A captured-output test checks that no summary or token
  appears. The exception carries no cause or Jira body.

## Traceability
```
✓ AC-020.1  IssueAssistDuplicateConfirmTest, IssueAssistRecorderImplTest, JiraClientIssueLinkTest, SuggestionResultRepositoryIT
✓ AC-020.2  IssueAssistPortsTest (Task 30, not this task)
✓ AC-020.3  IssueAssistDuplicateConfirmTest, JiraClientIssueLinkTest
trace tracker (STORY-020): 3/3 acceptance criteria have a test
```
Test names carry the AC id and the edge-case id (`..._E79_AC_020_3`, `..._E81_AC_020_1`, `..._E82_AC_020_1`). One
exception: `logsOnlyIssueKeysReasonCodesAndStatusNeverSummaryOrToken_AC_021_7` cites AC-021.7, the log rule of
another story; acceptable, though edge row 76 would be more exact.

## Issues
No Critical or High finding.

1. Medium (process) — PR #492 body / session log — Task 29 says to check the inward/outward direction on the
   development site and "note the result in the PR"; nothing is noted. The unit test
   (`JiraClientIssueLinkTest.java:88-108`) pins only the request body, not Jira's reading of it. Fix: create one
   Duplicate link on the development site with two keys, confirm the Issue shows "duplicates <other>", and add the
   result to the PR body before merge. If it reads the other way round, swap the two keys in `linkIssues` and the test.
2. Low — `IssueAssistActionsImpl.java` (`confirmDuplicate`, the two try/catch blocks) — the refused/unavailable
   mapping and logging are written twice. Fix: extract one helper taking the Jira exception; behaviour unchanged.
3. Low — `IssueAssistActionsImpl.confirmDuplicate` — two simultaneous confirms of one Issue both pass the CONFIRMED
   check and both call Jira. Timeline and decision stay single (dedupe key), but Jira may hold two links. The design
   accepts "Jira outside a transaction". Fix: none now; note it as a known limit.
4. Low — `IssueAssistActionsImpl.confirmDuplicate` — if the Jira link succeeds and the recorder then fails, the
   decision stays unset and a retry posts the link again. Inherent to the design; a retry converges on CONFIRMED.
   No change required.
5. Low — `IssueAssistActionException.Failure` — `LINK_TYPE_MISSING` and `JIRA_REFUSED` both map to 409 MSG06, and a
   Jira 401 (lost credential) is reported as `JIRA_REFUSED_401`, not as unavailable. Consistent with OD1; OD7 handles
   401 for the countdown only. Fix: none; the timeline reason tells the PM.

## Assumptions made
- `JIRA_NOT_CONNECTED` (no Jira App account) is recorded as ACTION_FAILED and thrown as `JIRA_UNAVAILABLE` (503).
  Spec and design are silent; it follows the "unavailable" family. The reason fits `VARCHAR(40)`.
- Confirming a DISMISSED decision is allowed and overrides it (`markDuplicateConfirmed` updates any non-CONFIRMED
  value). The design protects only CONFIRMED against dismiss. Task 30 should keep the same rule.
- Link direction is accepted from the documented Jira model; see Issue 1.

## Test Report
Command: `mvn -q -B test -Dtest=JiraClientIssueLinkTest,IssueAssistDuplicateConfirmTest,IssueAssistRecorderImplTest`
(`mvn.cmd` from `D:\apache-maven-3.9.9`, in `backend/`): exit 0. The developer's results (247 unit,
SuggestionResultRepositoryIT 19, ConventionGuardIT 9) are on the card; the worktree is clean at HEAD `4a252cd4`, whose
last code commit is `c7225681`. The full verify and the ITs were not re-run. See
`task-29-duplicate-confirm-test-report.md`.
