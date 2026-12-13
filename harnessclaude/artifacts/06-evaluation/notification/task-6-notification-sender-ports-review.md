---
module: notification
feature: notification-sender-ports
task: 6
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: notification — Task 6: notification-sender-ports (default Resolver clearing tests, KAN-557)

## Summary
Range `f6fcd12c..929facc3`: one test commit (`17477547`, +127 lines in `NotificationSenderPortsIT`) and a harness record commit. The production senders are already on `main` (#464, #514, #519, #544 and earlier KAN-557 work); the new tests close the last open planned tests (the DEFAULT_RESOLVER_CLEARED ones). Every planned test of Task 6 exists or maps to a renamed one (table below). The senders match the master mappings (N2), D1-D2, the N4 due-date key, the review email cutover (AC-005.1, 005.3, 005.9, 005.10) and AC-007.3. No Critical, High or failing test. Verdict: pass. Task 6 can move to `passing`; no status was changed here.

## Planned tests to existing tests

| Planned (tasks.md) | Test in `NotificationSenderPortsIT` (or other) |
|---|---|
| AC_001_1_senderPortsStoreMappedTargets | same name (l.203) |
| AC_001_1_knowledgeGapAssignmentAndHandoverStoreAssigneeNotifications | same (l.659) |
| AC_001_1_knowledgeGapReopeningStoresNotificationForRetainedActiveAssignee | same (l.736) |
| AC_001_1_defaultResolverClearingStoresNotificationsForProjectManagers | same (l.828) — new |
| AC_001_3_replayedKnowledgeGapAndDefaultResolverEventsDoNotDuplicate | split: `AC_001_3_replayedKnowledgeGapEventsDoNotDuplicate` (l.771) + `AC_001_3_replayedDefaultResolverEventsDoNotDuplicate` (l.867, new) |
| AC_005_1_knowledgeGapReopeningAndDefaultResolverClearingStayInApp | split: `AC_005_1_knowledgeGapReopeningStaysInApp` (l.810) + `AC_005_1_defaultResolverClearingStaysInApp` (l.902, new) |
| AC_001_2_senderRollbackDoesNotNotify | same (l.254); also `AC_001_2_needsUpdateRollbackDoesNotNotify` (l.527) |
| AC_001_3_repeatedDeadlineDoesNotDuplicate | `AC_020_4_job02TellsTheProjectManagersOncePerDueDateAcrossRuns` (l.618), plus `ReviewDeadlineNearNotifierTest` (2) |
| AC_005_1_reviewCutoverQueuesExactlyOneEmail | same (l.267) |
| AC_005_3_reviewCutoverUsesSharedLayoutWithBothAvailableButtons | same (l.288) |
| AC_005_9_issueSenderOmitsOpenInJiraWithoutUsableSiteOrKey | same (l.922) |
| AC_005_10_reviewCutoverPassesSolutionJiraIssueKeyAndKeepsButtonOrderAndFallback | same (l.310) |
| AC_007_3_senderPassesOnlyNotificationSnapshot | same (l.998) |

Extra tests (needs-update, hand-over, update-assigned, BUG-213) are covered by earlier reviews (#435, #442, #458, #520, #524).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `ProjectSyncListener.notifyClearedDefaultResolver` (l.204-223) matches AC-020.3 and N2: type DEFAULT_RESOLVER_CLEARED, every Project Manager of the Project, target PROJECT with the Project UUID and the Jira key as title, event key `<run id>:<project id>`, no email (`NotificationType` l.17 `false`). Review senders (`SolutionNotifier`): REJECTED / CHANGES_REQUESTED / APPROVED keyed by the decision id (D1), WAITING_REVIEW without a key (D2, comment l.61). `ReviewDeadlineNearNotifier` keys `deadline-near:<ticket>:<due date>` (N4). The legacy decision listener no longer exists in `backend/src/main/java` (grep), so the cutover leaves one producer. |
| Completeness | pass | All 13 planned tests exist or map (table). Both halves of the split planned tests exist. `sdd.ts trace`: 24/24 criteria covered, AC-001.1/.2/.3, 005.1/.3/.9/.10 and 007.3 name `NotificationSenderPortsIT`. |
| Correctness | pass | `NotificationSenderPortsIT` 29/29 (card), the targeted re-run below is green. New tests use exact `containsEntry` checks (type, target type/id/title, null key/jira key/project name, text, event key, `read_at`) on two PM rows, plus the read API item and link `/jira-integration/projects/<uuid>`. `queued()` empty proves no email. Fixture cleanup is in `finally` (`cleanStaleDefaultResolver`). |
| Integration | pass | The project module reaches notification only through `NotificationService` and `dto/`. The sender is called after `writeTransaction` (REQUIRES_NEW) commits, and a notify failure is caught and logged without the Project id or personal data leaking beyond the id (AC-001.5 spirit). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace notification STORY-001 STORY-005 STORY-007`:
trace notification (STORY-001, STORY-005, STORY-007): 24/24 acceptance criteria have a test. Ids in tests but not in the spec (other modules' ACs): AC-016.2, AC-016.4, AC-018.2, AC-020.4, AC-020.5. Full output is in the test report.

## Issues
No Critical or High. Ranked:

| # | Severity | file:line | Finding | Fix |
|---|----------|-----------|---------|-----|
| 1 | Medium | backend/src/main/java/vn/tsolve/integration/IssueAssistNotificationBridge.java:46-52 and NotificationSenderPortsIT.java:974-989 | AC-005.9 says a blank issue key still composes the email without "Open in Jira". The bridge skips the notification (and so the email) for a blank or null key, because an Issue target id is the key. The test asserts only `queued()` empty, not that no notification row is stored. Carried from the #519 review (Issue 2), unchanged. | Decide with the notification owner: change AC-005.9 to "no notification is sent for a blank key" (spec change first), or send with a fallback target. Either way assert the notification count is 0. |
| 2 | Low | NotificationSenderPortsIT.java:922-995 | AC-005.9's "no usable Jira service account" condition is untested; only the site URL varies. Carried from #519 (Issue 3). | Add a variant if `MutableJira` can model an unusable account. |
| 3 | Low | NotificationSenderPortsIT.java:867-899 | The replay test shows event_key dedupe on a stale-Resolver reset, but not that the second clearing writes a second `TRACKER_CONFIGURATION_CHANGE` audit entry (AC-020.3 asks one entry per clearing). | Optionally assert the audit count after the reset-and-replay step. |
| 4 | Low | NotificationSenderPortsIT.java:828-864 | Both PMs get `DEFAULT_RESOLVER_CLEARED`, but no test has a non-PM project member (a Resolver or writer) to prove they are not notified. The exact two-recipient assertion would catch a leak only if the fixture had such a member. | Add one Resolver membership to `seedStaleDefaultResolver`. |
| 5 | Low | ProjectSyncListener.java:186-188 | The notice title falls back to the Project UUID when the Jira key is missing, so the bell shows a UUID. Not covered by a test. | Cover it, or confirm the fallback with project-integration. |

## Test Report
Fresh evidence from this session, run in `backend/` with a log outside the repo:
`mvn -q verify -Dtest='ProjectSyncListener*Test,SolutionNotifier*Test,ReviewDeadlineNearNotifier*Test,NotificationEmailRendererTest' -Dit.test='NotificationEmailOutboxIT'` exit 0. `NotificationSenderPortsIT` 29/29 was run by the launcher just before this review; HEAD has no code change since (clean worktree). See `task-6-notification-sender-ports-test-report.md`. The full `mvn verify` and the spotless check were not re-run (card's gate; only test files changed).
