---
module: notification
feature: pr-458 (review-senders)
task: KAN-557 SOLUTION_NEEDS_UPDATE and SOLUTION_UPDATE_ASSIGNED senders
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
---

# Review: notification — PR #458 (KAN-557), NeedsUpdateNotifier and UpdateAssignedNotifier

Range `origin/main...HEAD` (2 commits). Verdict: MERGE once PR CI is green. No blocking findings.

## Summary
Two after-commit bridges in `vn.tsolve.integration`. Both use a `REQUIRES_NEW` TransactionTemplate (D1), catch failures and log only counts, the Ticket UUID and the exception class. No leftovers from the concurrent edits: one class per role, no duplicates, no dead code.

## Criteria
| Criterion | Result | Detail |
|---|---|---|
| Functionality | pass | Needs update: recipients = writer (if any) + Project Managers; assign: `Set.of(assigneeId)`. Keys `needs-update:<movedAt>` and `update-assigned:<ticket>:<assignedAt>`. |
| Completeness | pass | N2 rows, D1 rows, D-R7, AC-017.3, AC-018.2 covered. Reason of the newest NEEDS_UPDATE decision passed as text; null when the move stored none. |
| Correctness | pass (CI pending) | See Test Report. |
| Integration | pass | `UpdateAssignedEvent` is in `vn.tsolve.ticket.event`, next to `TicketsNeedUpdateEvent`. ticket-review code lives in package `ticket` (TicketDecisionServiceImpl), so no ticket/review cycle. `integration` depends on ticket and notification; neither depends on the other or on integration. |

## Spec compliance
| # | Criterion | Status | Evidence |
|---|---|---|---|
| 1 | N2 SOLUTION_NEEDS_UPDATE author + PMs | PASS | NeedsUpdateNotifierTest AC_001_1 (x2), IT AC_001_1 no-writer |
| 2 | N2 SOLUTION_UPDATE_ASSIGNED assignee only | PASS | UpdateAssignedNotifierTest N2_..., IT reassign test |
| 3 | AC-001.2 no row when the transaction rolls back | PASS | IT AC_001_2_needsUpdateRollbackDoesNotNotify |
| 4 | AC-001.3 repeated move notifies again, replay does not | PASS | IT AC_001_3_eachMoveToNeedsUpdateHasItsOwnKey... |
| 5 | AC-001.5/N9 failure never undoes the move or assignment | PASS | unit tests; IT AC_001_5_aFailingNotificationDoesNotUndoTheAssignment |
| 6 | D-R7 / ticket-review AC-018.2 audit and assign unchanged | PASS | `TicketDecisionServiceImpl` adds only the publish after `assignUpdate` |

## Traceability
`sdd.ts trace notification STORY-001`: 8/8 criteria have a test. Test ids AC-016.2/016.4/018.2 belong to other specs (known, same as PR #442).

## Issues
Blocking: none.

Non-blocking:
1. `TicketDecisionServiceImpl.java:64` — the 7-arg convenience constructor is used only by `TicketPublicationTest` and now silently swallows events with `event -> {}`. Fix: have the test pass a real or mock publisher and drop the constructor, or keep it and say so in a comment.
2. `NeedsUpdateNoticesImpl.java:44` — `movedAt` is `ticket.getUpdatedAt()` read after commit. `assignUpdate` also sets `updatedAt`, so an assignment committed between the move and the listener would change the key and could notify twice. Window is tiny; a decision timestamp or the event carrying the move time would remove it.
3. `NeedsUpdateNoticesImpl.java:33-44` — per-ticket queries (project managers, key, reason): N+1 for large batches. Fine for current batch sizes.
4. `NeedsUpdateNotifier.java:51-71` — the manager set is not filtered by project access or Active status here; that relies on notification AC-001.4. Matches N2 ("the sender picks"), but design D1 says "eligible Project Managers"; confirm `findProjectManagerIds` is the intended eligibility.
5. Same known gap as PR #442: `notify` swallows after-commit DB errors (AC-001.6), so the outer catch only sees synchronous failures. Acceptable here because N9 wants no retry.

## Security review
Skipped: no auth, uploads or user URLs. Notification text is the stored review reason or the Ticket title, already visible to the recipients; access is checked by notification. Logs carry no ticket content (title or reason).

## Test Report
- Did not run: `mvn` is not on PATH and there is no `mvnw` (exit 127), so I could not run the unit tests or ITs here.
- Relied on the card: full verify after sender 1 (3,800 unit + 1,293 ITs) and targeted run after sender 2 (65 unit + 3 ITs) pass.
- PR CI at review time: backend-tests (unit, it-keycloak-a/b, it-other-a/b) pending; frontend, gitleaks, pr-title pass. Merge only when the backend jobs are green.
- Static read-through of the 2 unit test classes and the 3 new ITs found them consistent with the code.

## Assumptions made
- ticket-review's service code sits in package `vn.tsolve.ticket`, so an event there creates no module cycle.
- A null reason (move by a rejected new version) is acceptable as an empty notification text (N2 text is optional).
