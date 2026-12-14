---
module: notification
feature: notification-sender-ports
task: 6
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Test Report: notification — Task 6: notification-sender-ports

**Date:** 2026-12-13
**Commands:** `mvn verify -Dit.test=NotificationSenderPortsIT` (run by the launcher) · `mvn -q verify -Dtest='ProjectSyncListener*Test,SolutionNotifier*Test,ReviewDeadlineNearNotifierTest,NotificationEmailRendererTest' -Dit.test='NotificationEmailOutboxIT' -Dsurefire.failIfNoSpecifiedTests=false` (reviewer) · `bun harnessclaude/hooks/sdd.ts trace notification STORY-001 STORY-005 STORY-007`

## Results
| Class | Tests | Failed | Skipped | Time |
|---|---|---|---|---|
| NotificationSenderPortsIT | 29 | 0 | 0 | 37.4 s |
| NotificationEmailOutboxIT | 7 | 0 | 0 | 33.6 s |
| ProjectSyncListenerTest | 12 | 0 | 0 | 0.7 s |
| SolutionNotifierTest | 10 | 0 | 0 | 0.2 s |
| ReviewDeadlineNearNotifierTest | 2 | 0 | 0 | 1.1 s |
| NotificationEmailRendererTest | 13 | 0 | 0 | 0.2 s |
| **Total** | **73** | **0** | **0** | |

- Maven exit 0 for the reviewer run. Typecheck/compile ok (the build compiled). Spotless and the full `mvn verify` were not re-run: only a test file changed in `17477547`, and the card gives the developer's verify result.
- No flaky test seen; no re-run needed. Slow (>5 s): the two ITs, which start Spring and containers (expected).
- Log: `C:/Users/anime/AppData/Local/Temp/claude/s/943146933467/scratchpad/targeted.log`.

## Coverage
Not measured; the spec sets no coverage target for this task (ask the user if one is wanted).

## Acceptance Criteria → Tests
`sdd.ts trace notification STORY-001 STORY-005 STORY-007`: 24/24 acceptance criteria have a test, no UNCOVERED criterion.

| AC | Test files |
|---|---|
| AC-001.1 | NotificationPersistenceIT, NotificationSenderPortsIT |
| AC-001.2 | NotificationPersistenceIT, NotificationSenderPortsIT |
| AC-001.3 | NotificationEmailOutboxIT, NotificationPersistenceIT, NotificationSenderPortsIT |
| AC-001.4 | NotificationPersistenceIT |
| AC-001.5 | NotificationTextsTest, NotificationServiceImplTest, NotificationSenderPortsIT |
| AC-001.6 to .8 | NotificationServiceImplTest |
| AC-005.1 | NotificationEmailOutboxIT, NotificationSenderPortsIT |
| AC-005.2, 005.4, 005.5 | NotificationEmailRendererTest |
| AC-005.3, 005.9, 005.10 | NotificationEmailRendererTest, NotificationSenderPortsIT |
| AC-005.6 | NotificationEmailEnqueuerBugTest, NotificationEmailEnqueuerTest, NotificationOutboxOutageBatchBugTest, NotificationEmailOutboxIT |
| AC-005.7, 005.8 | NotificationEmailOutboxIT |
| AC-007.1 | NotificationReadApiIT, NotificationReadMutationIT, NotificationStreamIT |
| AC-007.2 | NotificationEmailEnqueuerBugTest, NotificationEmailOutboxIT, NotificationPersistenceIT |
| AC-007.3 | NotificationPersistenceIT, NotificationSenderPortsIT |
| AC-007.4 | NotificationEmailOutboxIT, NotificationPersistenceIT |
| AC-007.5 | NotificationReadMutationIT |
| AC-007.6 | NotificationSignalServiceImplTest, NotificationStreamIT |

Ids in tests but not in the spec: AC-016.2, AC-016.4, AC-018.2, AC-020.4, AC-020.5 (owner-module criteria cited by the sender tests; expected).

## Failures
None.

## Notes
- The test names `AC_001_3_replayed...` and `AC_005_1_...StaysInApp` are split per sender (Knowledge gap, default Resolver) relative to the plan; both halves exist.
- `AC_001_3_repeatedDeadlineDoesNotDuplicate` is covered by `AC_020_4_job02TellsTheProjectManagersOncePerDueDateAcrossRuns`; the trace still shows AC-001.3 covered through other tests.
- Open judgment call (review Issue 1): the blank-key Issue case is skipped, not emailed without "Open in Jira" as AC-005.9 reads.
- No real bug found, so `docs/bug-log.md` was not changed.
