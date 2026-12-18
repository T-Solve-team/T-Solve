---
module: ticket-repository
feature: solution-uses-tracker
task: 41
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 41: Automatic use from the tracker's "issue closed"

## Summary
Range c628d9f9..edae9ffb (backend only). AC-014.3 is met: a SOLVED_AUTOMATICALLY `IssueClosedEvent` with a
`bestTicketId` stores one use with `account_id` null, after commit, in a new transaction, `ON CONFLICT (issue_key) DO
NOTHING`; other outcomes, null id, blank key or a vanished Ticket store nothing; a failure is caught and logged
without breaking the tracker's close. No Critical finding. Three informational notes.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Listener filters outcome / bestTicketId / key (SolutionUseTrackerListener.java:27-32); service resolves the Ticket (id or public id, TicketRepository.java:152) and inserts the stored `ticket_id` (SolutionUseServiceImpl.java:69-80). |
| Completeness | pass | All AC-014.3 clauses covered: "one use", "no Account", "unless the issue key already has a use" (existing Resolver use kept; second event ignored). No EXTRA behaviour. |
| Correctness | pass | Narrow re-run: SolutionUseServiceTest 38 tests, SolutionUseTrackerListenerTest 8 tests, 0 failures. The IT was not re-run; the developer's 220-test targeted verify (0 failures) is accepted, and the code has not changed since. |
| Integration | pass | The event is `tracker.event.IssueClosedEvent`; its Javadoc and the spec's "Interfaces consumed" (spec.md:434) name this listener. Dependency ticket -> tracker.event only; tracker imports nothing from ticket, so there is no cycle. |

## Stage 1 — Spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-014.3 | PASS | SolutionUseTrackerListener.java:26-41; SolutionUseRepository.java:40-48. IT cases: stored once after commit (count 0 inside the tx, 1 after), second event for the same key ignored, existing Resolver use kept, other outcomes ignored, null / unknown / deleted Ticket stores nothing, rollback stores nothing. |

## Judgment points asked
1. **Concrete SolutionUseServiceImpl dependency** — allowed. AGENTS.md:77 forbids `service/impl` use by other modules and controllers; this listener is in the same module and package. Keeping `recordAutomaticUse` off `SolutionUseRecorder` is the better choice, since adding it would expose an event-only method to other callers. The proxy is CGLIB (Spring Boot default), so concrete injection and `REQUIRES_NEW` work; the IT proves it.
2. **Logging** — `issueKey` + `bestTicketId` (SolutionUseServiceImpl.java:76) and `issueKey` + exception class name (SolutionUseTrackerListener.java:39). No ticket content and no exception message (a test asserts "private SQL detail" is absent). Ids and Jira keys are not secrets or personal data under AGENTS.md:231; same pattern as `IssueStatusListener`. Pass.
3. **REQUIRES_NEW + AFTER_COMMIT + fallbackExecution** — correct. In AFTER_COMMIT the finished transaction's resources are still bound, so a plain REQUIRED write would never commit; REQUIRES_NEW avoids that (comment at SolutionUseServiceImpl.java:68). `fallbackExecution = true` matches `IssueStatusListener` and records a publish made outside a transaction. The IT checks rollback -> nothing stored and the bound Workspace after commit.
4. **Module boundary** — AGENTS.md:78 names only `service/` and `dto/` for cross-module use; `tracker.event` is a third package. Triage already depends on it the same way and the event's Javadoc designates it as the published contract. Acceptable.

## Issues (all informational, none block)
1. SolutionUseServiceImpl.java:68 — `recordAutomaticUse` is public, off every interface, so a future caller can bypass the listener's outcome filter. Fix (optional): say in the comment that it is for the listener only.
2. SolutionUseTrackerListener.java:34-40 — a persistent failure leaves one WARN line and a missed use goes unnoticed. Consistent with `IssueStatusListener`; no change needed for this task.
3. SolutionUseServiceImpl.java:76 — a vanished `bestTicketId` is logged at INFO; WARN would stand out more. The spec only says "nothing stored", so the level is a taste call.

## Assumptions made
- `bestTicketId` may be an internal id or a public id (the repository query accepts both); the stored `ticket_id` is always the internal id. The spec does not say which one the tracker holds.
- A Ticket in any status gets the automatic use: AC-014.3 has no status condition (AC-014.2 covers only the Resolver path).

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-014`:
```
✓ AC-014.3  backend/src/test/java/vn/tsolve/ticket/assist/SolutionUseServiceTest.java, backend/src/test/java/vn/tsolve/ticket/assist/SolutionUseTrackerListenerTest.java, backend/src/test/java/vn/tsolve/ticket/assist/SolutionUseTrackerListenerIT.java
```

## Test Report
Reviewer run: `mvn -o test -Dtest='SolutionUseServiceTest,SolutionUseTrackerListenerTest'` — 38 + 8 tests, 0 failures, 0 errors, 0 skipped (surefire XML). Developer's targeted verify (220 tests, 0 failures) accepted and not repeated. No separate test-report file was written for this narrow run.
