---
module: notification
feature: notification-sender-ports
task: 6
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: tsolve-reviewer
---

# Review: notification — Task 6: notification-sender-ports (PR 519, knowledge-gap and Issue Assist senders)

## Summary
Test-only change: 5 new tests in `NotificationSenderPortsIT` and a `KnowledgeGapAssignees` stand-in bean in `NotificationEmailOutboxIT.Fixtures`. Verdict: APPROVE. There is no High finding and no test that passes while the behaviour is broken. The ITs were not re-run (the card gives 26/26 and 7/7 locally). The review is by reading the tests against the spec, the design and the producers.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The assignee recipient, type `KNOWLEDGE_GAP_ASSIGNED` or `KNOWLEDGE_GAP_REOPENED`, target `KNOWLEDGE_GAP`, title, Department name as project name, "Due <date>" and "Reopened after 3 new signals" texts and the `assign:`, `handover:<prev>:<time>` and `reopen:` event keys match AC-004.2, AC-006.2 and AC-008.2. The tests go through the real services (`gapCommands.assign`, `gapHandover.handOver`, `gapGrouping.group`). |
| Completeness | pass (with notes) | The 5 new tests cover the knowledge-gap and Issue planned tests. The three DEFAULT_RESOLVER_CLEARED planned tests are absent (Issues 1 and 2). |
| Correctness | pass | Mutating the producer (wrong recipient, type, key or email flag) would fail the exact `containsEntry` and `queued()` assertions. Rows are cleaned, see below. |
| Integration | pass | The stand-in bean is imported only by the two ITs that import `NotificationEmailOutboxIT.Fixtures`. |

## Traceability
`sdd.ts trace notification STORY-001 STORY-005 STORY-007`: AC-001.1, AC-001.3, AC-005.1, AC-005.9 and AC-007.3 are all covered (checkmark) and name `NotificationSenderPortsIT`.

## Issues

| # | Severity | file:line | Finding | Fix |
|---|----------|-----------|---------|-----|
| 1 | Medium | NotificationSenderPortsIT (whole PR) | The planned tests `AC_001_1_defaultResolverClearingStoresNotificationsForProjectManagers`, `AC_001_3_replayedKnowledgeGapAndDefaultResolverEventsDoNotDuplicate` (default-resolver half) and the default-resolver half of `AC_005_1_...StayInApp` are not in this PR. `main` has only the enum value `DEFAULT_RESOLVER_CLEARED`, no AC-020.3 call site. The two renamed tests (`AC_001_3_replayedKnowledgeGapEventsDoNotDuplicate`, `AC_005_1_knowledgeGapReopeningStaysInApp`) drop the "and DefaultResolver" part. | State in the PR body that AC-020.3 tests wait for the project-integration call site, and keep Task 6 open in tracking until they land. |
| 2 | Medium | NotificationSenderPortsIT.java:861-880 (blank-key case in AC_005_9) | AC-005.9 says a blank issue key still composes the email without "Open in Jira". The test asserts that the Issue sender sends nothing (`queued()` empty) for a blank or null key. It also does not assert that no notification row is stored, so it passes whether the skip happens in the bridge or anywhere else. The blank-key rendering is covered only by `NotificationEmailRendererTest`. | Add `assertThat(db.queryForObject("SELECT count(*) FROM notification WHERE target_title='VPN drops'...")).isZero()`, or drop the blank-key claim from the test name. |
| 3 | Low | NotificationSenderPortsIT.java:834-870 | AC-005.9's "no usable Jira service account" condition is untested. Only the site URL (null, empty, blank, http) is varied, because `MutableJira` has no active flag. | Add an unusable-account variant if the fixture can model one. |
| 4 | Low | NotificationEmailOutboxIT.java:540-557 | `notificationSenderKnowledgeGapAssignees` is not `@Primary` or conditional. When a production `KnowledgeGapAssignees` bean arrives, `GapPorts` `getIfAvailable()` throws `NoUniqueBeanDefinitionException` in both ITs. The stand-in lives in the Email IT file although only the Ports IT needs it. | Add `@ConditionalOnMissingBean`, or `@Primary`, and a comment. |
| 5 | Low | NotificationSenderPortsIT.java:891-940 (AC_007_3) | The ticket row's `type` (SOLUTION_REJECTED) is not asserted. The `containsOnlyKeys` check is good (a new copied column would fail). | Add a `containsEntry("type", "SOLUTION_REJECTED")`. |
| 6 | Low | NotificationSenderPortsIT.java:758-795 | The replay test publishes events directly, so it checks dedupe at the port and not the real hand-over replay (`handover:<prev>:<time>` twice). | Optionally call `gapHandover.handOver(handoverEvent)` twice. |

## Checks requested

- **Weak assertions:** none that let a broken producer pass. The notification rows use full exact-entry checks (recipient, type, target type, id, title, key, jira key, project name, text, `read_at`). `row()` uses `queryForMap`, so the test fails on 0 or 2 rows. The event-key timestamps are tied to `assigned_at` and `reopened_at` within 1 ms. Email suppression is `queued().isEmpty()` for the in-app types. The Issue email asserts positive links and negative "Open in Jira", "Update in Jira" and "/browse/" for every unusable site.
- **Recipients and types:** assign gives the assignee `writer`. Hand-over gives the new PM `manager`, as in AC-008.2. Reopen gives the retained active assignee `writer`. The test inputs make the 3-signal count real: one signal before close, two after, and the trigger signal grouped by `group()`.
- **Cleanup:** `@AfterEach` removes signals and topics per Department public id, and notifications per recipient. Per-test `finally` blocks remove notification rows by `target_id`, the previous-PM `app_user`, and the Issue rows by key. The `user_role` row added for `manager` is removed in `clean()`. The Department is unique per test (`"Senders " + UUID`), so tests are independent of each other. The `email_outbox` table is emptied in `@BeforeEach` and `@AfterEach`. `jira.site` is reset in `@BeforeEach`.
- **Order-dependence:** none seen. The tests use fixed instants and dates only for the replay and hand-over keys. Due dates are relative to now.
- **Fixture leak:** limited to the two ITs that import `NotificationEmailOutboxIT.Fixtures` (grep). It adds one bean that nothing else in those contexts queries, apart from `GapPorts`. See Issue 4.

## Test Report
Not re-run (card: `NotificationSenderPortsIT` 26/26 and the Email IT 7/7 pass locally). No code changed after that run according to the card (clean worktree).
