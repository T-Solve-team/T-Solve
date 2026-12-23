# Task 44: Save and submit a new version in Changes requested

**Module:** ticket-repository
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

---

## Session 2026-12-18

### Working on: update-resubmit-api (KAN-585)
- `Ticket.isEditableNewVersion()`: source Update, replaces a Ticket, status Draft or Changes requested (D58).
  `editDraft` and `UpdateSolutionServiceImpl.writableDraft` use it, so save and submit take a version in Changes
  requested; Expired, Rejected, Pending review and a Solution Form ticket still answer 409 MSG06 (AC-013.11).
- Submit moves Changes requested to Pending review through `TicketTransitions` (allowed by AC-005.1), renews the due
  date as before, and clears the change request comment with `recordReviewFeedback(PENDING_REVIEW, null)`. The queue
  entry time is renewed by the trigger of changeset 073, which covers source Update (AC-013.6).
- Save of a version in Changes requested checks Root cause and Resolution steps (400 MSG01, nothing stored). The check
  of changeset 071 requires both outside Draft: the first run of the test hit it as a 500. The user chose to keep the
  constraint and change AC-013.5 (spec re-approved 18/12, version e9ababcc). The MSG01 check is shared with submit
  (`missingRequiredSections`).
- Deviation from the task: no atomic UPDATE. The existing pessimistic row lock (`lockForReview`) already orders a save
  or submit against `ReviewExpiryRepository.expireOverdue`, whose UPDATE is guarded by status, so an expiry either waits
  and re-checks or wins and the save answers 409.
- Files: `backend/src/main/java/vn/tsolve/ticket/entity/Ticket.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/UpdateSolutionServiceImpl.java`,
  `backend/src/test/java/vn/tsolve/ticket/assist/UpdateSolutionApiIT.java` (5 new tests: AC-013.5 ×2, AC-013.6,
  AC-013.10, AC-013.11).
- Commit: default@375fc26e.
- `FILE_STORAGE_ENDPOINT= mvn -Dapi.version=1.44 verify`: unit 5032 passed; IT 1617 run, 1 failure — `HttpMetricsLabelIT` (platform, AC-016.1), which passes alone (`-Dit.test=HttpMetricsLabelIT`) and touches no ticket code: logged as BUG-514. `mvn spotless:check` passed.
- `sdd.ts trace ticket-repository STORY-013`: 17/19 — AC-013.5, 013.6, 013.10, 013.11 covered; AC-013.18 and
  AC-013.19 are Task 45 (web).

### Blockers
none

### Next up
Task 45 (update-resubmit-web)
