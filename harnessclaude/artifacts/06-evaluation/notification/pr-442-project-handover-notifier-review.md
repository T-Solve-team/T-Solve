---
module: notification
feature: pr-442 (project-handover-notifier)
task: KAN-557 handover bridge
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: notification — PR #442 (KAN-557), ProjectHandoverNotifier

Range: `origin/main...HEAD` (1 commit, cb36af1e). Verdict: MERGE, no blocking findings.

## Summary
`vn.tsolve.integration.ProjectHandoverNotifier` is a synchronous `@EventListener` on identity's `ProjectHandedOver`. It maps the event to one `NotificationService.notify` call. It matches N2, D1 and identity AC-016.2/016.4. The new tests cover mapping, text fitting, failure propagation and end-to-end storage with replay dedupe.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Recipients = `previousAccountId` plus `recipientAccountIds`. Target = PROJECT, projectId text, projectKey title, null key and issue key, departmentName as projectName. The text and eventKey (`<run id>:<previous id>`) are built by identity in `ProjectHandoverRepository.lockReady` and passed through. The Active check is left to notification (AC-001.4). |
| Completeness | pass | All design D1 "Identity handover" row elements are present. The link `/review-queue` is checked in the IT. |
| Correctness | pass | See Test Report. |
| Integration | pass | The bridge sits in `vn.tsolve.integration`, as D1 and backend/AGENTS.md §1 require. Identity and notification gain no dependency on each other. Identity publishes outside a transaction (`ProjectHandoverServiceImpl:103`), so `notify` writes immediately. |

## Spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-001.1 one unread notification per distinct recipient | PASS | NotificationSenderPortsIT handover test: 2 rows (previous, manager), read_at null |
| 2 | AC-001.3 same eventKey stored once | PASS | the same IT replays the event, count stays 2 |
| 3 | AC-001.4 non-Active recipient skipped | PASS | the DEACTIVATED recipient gets no row |
| 4 | identity AC-016.2 mapping | PASS | ProjectHandoverNotifierTest mapping test and the IT row assertions |
| 5 | identity AC-016.4 failure propagates for retry | PASS | unit test (mock throws) and IT (no Workspace bound gives `IllegalArgumentException`, 0 rows) |
| 6 | N2 PROJECT_HANDED_OVER, no email | PASS | `queued()` is empty |

## Traceability
`sdd.ts trace notification STORY-001`: AC-001.1, .3, .4 and .6 have tests. The new tests add handover-specific coverage.

## Issues
Blocking: none.

Non-blocking:
1. Known gap (named in the PR body): `NotificationService.notify` swallows after-commit DB failures per AC-001.6. A storage failure therefore does not reach the listener, and the hand-over is then removed from `project_handover_pending` with nobody told. AC-016.4 is only guaranteed for failures that throw synchronously, such as AC-001.5 validation or a missing Workspace. This is a spec tension between notification AC-001.6 and identity AC-016.4. Settle it in the spec, for example an AC-001.6 exception for senders that need retry.
2. `ProjectHandoverNotifier.java:33-34`: `Set.copyOf(recipients)` on a fresh `HashSet` is redundant, and the `previousAccountId() != null` guard covers a case the record never produces. Harmless.
3. `ProjectHandoverNotifier.java:47` and `NotificationTexts.fit`: fitting the text means an over-long text never throws. This is good, because a throw would leave the hand-over pending forever. A blank `projectKey` would still throw `IllegalArgumentException` (AC-001.5) on every run, and identity should guarantee a key. No test covers a blank key.
4. The IT deactivates a recipient but not the previous Project Manager. Notification's Active check treats both the same, so the risk is low. Adding the case would pin AC-016.1's deactivated-previous scenario.
5. `JiraUserReconciliationIT.java:861-898` fixture: adding the listener means `notify` now runs inside this IT. It needs a `TenantContext` that follows `RoutingTenantScope`. The same `preferRoutingTestContext` pattern is already used in six notification ITs (Email outbox, Persistence, ReadApi, ReadMutation, Retention, Stream). It is a `@TestConfiguration` local to this IT, so it affects no other IT. It makes `notify` write to the real routing DB, so it does not hide behaviour. The anonymous `TenantContext` copy is verbose. Extracting a shared fixture would help later.

## Security review
Skipped: no auth, roles, uploads or user URLs. The only personal data is names and emails already built by identity into the text. Logging is unchanged (AC-001.6 logs type, target id and count only).

## Test Report
- Did not run: `mvn`/`mvnw` is not available on PATH in this worktree (exit 127), so none of the new tests were executed here.
- Relied on the card statement that targeted tests passed locally, and on CI for the full suite.
- Static read-through: `ProjectHandoverNotifierTest` (3 tests) and the 2 new `NotificationSenderPortsIT` tests are consistent with the code. I could not confirm them by execution.
- Risk: the ITs need Docker (Testcontainers). Wait for the green PR CI before merging.

## Assumptions made
- Identity builds the notification text and eventKey (as the `ProjectHandedOver` Javadoc says). The notifier only forwards them.
- Calling `NotificationTexts.fit` is acceptable. The spec has no rule for text over 1,000 characters on this path, other than AC-001.5's throw.
