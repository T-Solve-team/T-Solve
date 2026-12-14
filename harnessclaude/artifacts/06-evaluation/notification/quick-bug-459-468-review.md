---
module: notification
feature: quick-bug-459-468
task: quick change (KAN-557, BUG-459, BUG-468)
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
---

# Review: notification, BUG-459 and BUG-468 (KAN-557)

Range `origin/main..HEAD` (spec change, approvals, fix), reviewed in the worktree `kan-557-fix`.

## Summary

The fix matches the spec change of 2026-12-14. No Critical, High or Medium finding. Three Low items, none blocking.

## Criteria

| Criterion | Result | Evidence |
|-----------|--------|----------|
| Functionality | PASS | See Stage 1 table |
| Completeness | PASS | AC-003.2, AC-004.1, AC-004.4, AC-005.2, AC-005.5, AC-005.9, AC-005.11 all have named tests |
| Correctness | PASS | Re-run: `IssueAssistNotificationBridgeTest` 12/12, `NotificationEmailRendererTest` 14/14 (0 failures). The main session reports 228 backend tests and 127 frontend tests green; I did not repeat them |
| Integration | PASS | Callers of `NotificationLinks.path` and `Notification.link` handle null (below); OpenAPI, generated client and DTO agree |

## Stage 1: spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-005.11 keyless notice stored, event key as target id, title fallback "Jira issue", null key, null link | PASS | `IssueAssistNotificationBridge.java:70-90`; `blankIssueKeyStillNotifiesWithEventKeyTarget_...`, `blankIssueKeyAndTitleUsesJiraIssueTitle_...` (also null notice); `NotificationSenderPortsIT.blankIssueKeyStoresLinklessNotificationsAndEmailsWithoutButtons_...` asserts the stored rows (`target_key` null, `event_key`) and `link()` null through the read service |
| 2 | AC-005.11 blank event key stores nothing, logs type and count only | PASS | `blankIssueKeyAndEventKeyStoresNothing_...` (`verifyNoInteractions`, log has no title); `blankIssueKeyFailureLogsNoKeyAndNoTitle_...` (failure log has no title, text or event key) |
| 3 | AC-005.11 / AC-005.9 / AC-005.5 email without both buttons | PASS | `NotificationEmailRenderer.java:176-187`; `keylessIssueHasNoLink_...` (buttons empty, no event key in html or text, subject `[title] sentence`); IT checks the queued mail body and html |
| 4 | Keyed Issue unchanged | PASS | Same test asserts `/issue-assist/OPS-251` and `/browse/OPS-251`; bridge keyed branch (`:57`) sets target id, key and Jira key to the issue key |
| 5 | AC-003.2 null link in the API | PASS | `NotificationLinks.java:13`, mapper, `NotificationSenderPortsIT` (`item.link()` null) |
| 6 | AC-004.1 Knowledge gap navigates and marks read | PASS | `notification-text.ts:29-33` (the `TARGETS_WITHOUT_SCREEN` list is gone); test opens `/knowledge-gaps/<GAP>` and asserts the read POST |
| 7 | AC-004.4 null link: no link, not marked read | PASS | `NotificationLinks.test.tsx` asserts no button or link, no navigation and no POST after a click |

## Stage 2: quality

Impact scout:
- The only production `NotificationTargetType.ISSUE` sender is `IssueAssistNotificationBridge` (grep: lines 57 and 87). The keyed path sets `key = issueKey`. The keyless path passes null on purpose.
- `NotificationLinks.path` callers: `NotificationMapper.link` (null goes into the nullable DTO field) and `NotificationEmailRenderer` (null skips "Open in T-Solve"). There are no others. `NotificationReadServiceImpl` goes through the mapper. The SSE stream carries only the unread count, not `link`.
- Frontend: `hasInAppScreen` is now a type guard on `link`. Its callers, `NotificationItem` (bell and list) and `useOpenNotification`, treat null as no link and no mark-read. No other code reads `notification.link`. The mock builder `mockLink` always returns a path, and tests override `link: null`.
- `target_id` is `TEXT`, so an event key fits. The dedupe index `(recipient, type, target_id, event_key)` still holds, since the event key is the target id.
- Contract: `tsolve-api.yaml` has `link` as `nullable: true`, and the generated model is `link: string | null`. `NotificationResponse` has `@Schema(nullable = true)`. Not re-run: `npm run generate:api`; the main session reports it consistent.
- Fixture changes in `NotificationEmailOutboxIT`, `NotificationReadApiIT` and `NotificationEmailRendererTest` only add the Issue key (`target_key` or the key argument). No assertion is weakened or removed. The old IT block that asserted "no email is queued without a key" was replaced by a stricter test that asserts stored rows, a null link and emails without buttons.
- Bug log: BUG-459 and BUG-468 rows have the same 14 columns as the neighbours. Status is `Fixed`, with Jira key, Fixed in (branch), tests named with the ids, and notes. This follows steps 4 and 5 at the top of the log. The branch name is a valid "Fixed in" value while no PR exists. Update it to the PR number when one is opened.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace notification`: `51/51 acceptance criteria have a test`. AC-003.2, 004.1, 004.4, 005.2, 005.5, 005.9 and 005.11 are all marked covered. The trace also lists ids that are in tests but not in this spec (AC-016.2, 016.4, 018.2, 020.4, 020.5). These are other modules' ids, not new.

## Issues

CRITICAL: none. High: none. Medium: none.

Low (do not block):
- L1 `IssueAssistNotificationBridgeTest.java:~285` — the log assertion for the blank-key-and-event-key case uses `.contains("ISSUE_").contains("1")`. This is loose, and "1" matches almost anything. Fix: assert the exact messages, as in the failure test (`"ISSUE_ACTION_FAILED", "no key", "1"`).
- L2 `NotificationLinks.java:13` — the null-link rule depends on `target.key()` being blank, not on the target id being an event key. A future Issue sender that sets only `targetId` would silently get no link. This is documented in the Javadoc and AC-005.11. Fix: nothing now; keep the "only the bridge sends ISSUE" fact in mind when a second sender is added.
- L3 `frontend/src/features/notifications/mocks/data.ts:11-14` — `mockLink` always returns `/issue-assist/<id>` for an Issue, so a mock keyless Issue needs an explicit `link: null` override. Fix: optional; seed one keyless Issue notification so dev mocks show the case.

## Assumptions made

- "Fixed in" holding the branch name (no PR yet) is acceptable, as for BUG-467 on the neighbouring row.
- The spec table still says PROJECT_HANDED_OVER leads to `/review-queue`, while the code and mock use `/review?tab=queue`. This was not changed by this fix and is out of scope. It is worth a separate look.

## Test Report

| Command | Result |
|---------|--------|
| `sdd.ts trace notification` | 51/51 covered |
| `mvn -o test -Dtest=IssueAssistNotificationBridgeTest,NotificationEmailRendererTest` | 12 + 14 tests, 0 failures, 0 errors |
| Full `mvn verify` for notification (228 tests), frontend format, lint, typecheck, vitest (127), `generate:api` | Run by the main session; not repeated. The code has not changed since their run according to `git status` (clean) |
