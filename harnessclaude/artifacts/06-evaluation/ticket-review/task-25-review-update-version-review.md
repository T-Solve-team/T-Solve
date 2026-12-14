---
module: ticket-review
feature: review-update-version
task: 25
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 25: review-update-version

## Summary
Independent review of AC-016.1, AC-016.2, AC-016.6 and the rollback half of AC-016.7 at `main` `f6fcd12c` (PR #455, KAN-547; the code was not changed after its merge). `TicketSource.isReviewed()` replaces the SOLUTION_FORM checks in the review queue, eligible ids, detail, decisions, send-back, Expired, JOB-02, the review email query, Jira feedback and Review History. Changeset 073 widens the two trigger functions. Reject of an UPDATE Ticket calls `onVersionRejected` in the same transaction. `VersionTag` shows "v2" and a link to the replaced version. Every criterion is implemented and has a test that checks it. Targeted tests: 5 backend integration tests and 2 frontend tests, 0 failures. No Critical or High finding. Two Medium findings (one logged as BUG-460) and two Low findings do not block. **Verdict: pass.** An earlier combined review of Tasks 25 and 26 (`task-25-26-review-update-version-whole-company-review.md`, written at merge time) was read after the code and agrees on the verdict; its notes N5 and N6 are repeated below.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.1: `TicketSource.isReviewed()` (`TicketSource.java:11-13`) is used by `validateBatch` and `sendBack` (`TicketDecisionServiceImpl.java:174,331`); the JPQL and native queries use `source in ('SOLUTION_FORM','UPDATE')` (`TicketRepository.java:297-336`, `TicketDecisionRepository.java:22`); changeset 073 records `review_queue_entered_at` and `pg_notify` for both sources (`073-review-update-source.sql:4-30`). AC-016.2: `decide` collects the UPDATE ids of a rejected batch and calls `updateSolutions.onVersionRejected` inside the same `@Transactional` (`TicketDecisionServiceImpl.java:136-145`). AC-016.6: `VersionTag.tsx` renders `v{version}` and a link to `paths.ticketDetail(replacesTicketId)`. AC-016.7 (rollback): `onVersionRejected` throws MSG06 for a replaced Ticket that cannot move to Needs update, which rolls back the Reject. |
| Completeness | pass | AC-016.1, .2, .6 and the rollback part of .7 are covered. E1, E2 and E6 map to tests. The contract gains `version` and `replacesTicketId` on `ReviewQueueItem` and `ReviewTicketDetail`, and the generated client has no diff after `npm run generate:api`. |
| Correctness | pass | `ReviewUpdateVersionIT` 5/5, `VersionTag.test.tsx` 2/2. Spotless passed as part of `mvn verify`. Frontend typecheck, eslint and prettier pass. |
| Integration | pass | The 5-argument `decide` is overridden with its own `@Transactional` (`TicketDecisionServiceImpl.java:94-101`), so the call through the proxy keeps its transaction. One `@Autowired` constructor. Authorization is unchanged: managed-Project check before any change. Not changed by this task but affected by AC-016.1: the dashboard outcome figures (see Medium 1). |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-016.1 | PASS | `ReviewUpdateVersionIT.updateVersionEntersQueueRecordsEntryTimeNotifiesAndWorksInDetailAndAiCheck_AC_016_1_E6`, `updateVersionWorksInJob02ExpiredSendBackHistoryAndNotifications_AC_016_1_E6`, `jiraFeedbackPicksHighestVersionForUpdateTicket_AC_016_1_E6` |
| 2 | AC-016.2 | PASS | `rejectingMixedBatchReturnsReplacedTicketToNeedsUpdate_AC_016_2_E2` checks v1 becomes NEEDS_UPDATE and the decisions are stored for both tickets |
| 3 | AC-016.6 | PASS | `VersionTag.test.tsx` (link and no-link cases); used in `ReviewQueueTable.tsx` and `ReviewTicketContent.tsx` |
| 4 | AC-016.7 (rollback) | PASS | `rejectRollsBackWhenReplacedTicketCannotReturnToNeedsUpdate_AC_016_7_E1` checks 409 MSG06, all statuses unchanged, no decision rows and no notification |

## Traceability
```
  ✓ AC-016.1  backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java
  ✓ AC-016.2  backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java
  ✓ AC-016.6  frontend/src/features/review/components/VersionTag.test.tsx
  ✓ AC-016.7  backend/src/test/java/vn/tsolve/review/controller/StrictBooleanDeserializerTest.java, backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java, backend/src/test/java/vn/tsolve/review/ReviewWholeCompanyIT.java
trace ticket-review (STORY-016): 7/7 acceptance criteria have a test
```

## Issues

No Critical or High finding.

1. **MEDIUM (cross-module, logged as BUG-460): dashboard outcome figures still treat source UPDATE as an import.** `backend/src/main/java/vn/tsolve/analytics/repository/DashboardRepository.java:133,141`. The decisions query keeps `t.source = 'SOLUTION_FORM'`, so Approve, Reject and Request Changes of a new version are not counted; the imports query uses `t.source <> 'SOLUTION_FORM'`, so the same version is counted as APPROVED on its creation day, even when it is later rejected. The approval rate is wrong. Dashboard-audit AC-004.8 still says "source other than the Solution Form", so the spec is out of date after STORY-016. Fix: amend AC-004.8, then use `source in ('SOLUTION_FORM','UPDATE')` for decisions and the opposite for imports, with a test.
2. **MEDIUM (test depth): the rollback test only covers a failure before the status move.** `ReviewUpdateVersionIT.java:374-397`. The REJECTED replaced Ticket makes `onVersionRejected` throw after `transitions.move` has already changed the batch rows in memory and before `decisions.saveAll`, so the test proves the transaction rolls back that path. It does not prove a rollback after the decisions or the audit entries are written (for example a failing `audit.record`). Fix: add a case with a `@MockBean AuditService` that throws on the second ticket, and assert no decision row.
3. **LOW (N5 of the earlier review): `findResubmittableSections` and `resubmitSolutionFormTicket` stay SOLUTION_FORM only** (`TicketRepository.java:238,266`). Jira-app AC-012.3 excludes "another source", so an UPDATE version in Changes requested is resubmitted through the Update Solution flow of ticket-repository, not from Jira. This looks intended; it is listed because Request Changes is allowed on an UPDATE version (`validateBatch`). Confirm with ticket-repository that the version can be edited and resubmitted after Request Changes.
4. **LOW (N6): UPDATE versions already Pending review before changeset 073 keep a null `review_queue_entered_at`** (no backfill). This matches the 009 rule for historical rows; mention it in the release notes if production holds any.

Assumptions made (no user available):
- Medium 1 does not fail this task because AC-016.1 names STORY-009 to STORY-015 only, and the dashboard figures belong to dashboard-audit. The user may decide it blocks.
- I did not run the full `mvn verify`; the task's own ITs and the shared unit tests named in the test report were run on `main` HEAD.

## Test Report
See `task-25-review-update-version-test-report.md`. Summary: backend `ReviewUpdateVersionIT` 5/5; frontend `VersionTag.test.tsx` 2/2; spotless, typecheck, eslint, prettier and `generate:api` (no diff) pass.
