---
module: ticket-review
feature: review-update-version, review-whole-company
task: 25, 26
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-review — Tasks 25 and 26: review new versions, "Use for the whole company" (PR #455, KAN-547)

## Summary
Range `origin/main...HEAD` (fae3c1d2). STORY-016 AC-016.1-016.7 are implemented and each has a test. No blocking
finding. Verdict: MERGE, with one spec amendment owed (AC-002.3, see Issues N1). The reviewer could not run the backend
(`mvn` is not on PATH in this session); frontend was run here. Backend relies on the developer's run and PR CI.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Changeset 073 widens both triggers to `source IN ('SOLUTION_FORM','UPDATE')`; queue, Expired, detail `canDecide`, AI-check text, send-back, decide and Jira feedback (highest version first) all use `TicketSource.isReviewed()` or an `IN` list. Reject of an UPDATE calls `onVersionRejected` inside the same `@Transactional`; an illegal move throws MSG06 and rolls back (REJECTED cannot move, `TicketStatus.ALLOWED`). `useForWholeCompany` widens DEPARTMENT only (guard before `widenScope()`, which itself throws on PROJECT); widening happens before commit and the embedding listener is AFTER_COMMIT, so it sees COMPANY. |
| Completeness | pass | AC-016.1-016.7 and E1-E6, E24 mapped to tests. Contract (`ReviewQueueItem` version/replacesTicketId/solutionScope, `ApproveTicketsRequest`) is in the OpenAPI and regenerated. |
| Correctness | pass (backend not re-run) | Frontend `src/features/review` + `src/features/tickets`: 30 files, 272 tests pass (run here). Backend 3,797 unit + 1,288 IT per developer; PR CI was still pending at review time. Changed Java was read in full. |
| Integration | pass | 5-arg `decide` is now overridden with `@Transactional` in the impl (the interface default ran on the target and skipped the proxy); the interface default stays for callers. One `@Service`, one `@Autowired` constructor; the 7-arg one delegates to the 8-arg with `Optional.empty()`, so no double bean. Authorization is unchanged (`validateScope` against managed Projects before any change). |

### Changeset 073
- Order: included after 072 in `db.changelog-master.xml`.
- Bodies: the new functions equal 009/019 with `= 'SOLUTION_FORM'` replaced by `IN (...)`; nothing else changed.
- Rollback: the single-line rollback strings match the 009/019 bodies token for token (both functions checked), so
  rollback restores the previous behaviour. The text layout differs from the original `$$` block, which is harmless.
- Existing data: `CREATE OR REPLACE` only; no row is rewritten. UPDATE versions already in PENDING_REVIEW keep a null
  `review_queue_entered_at` (009's rule for historical rows).

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-016.1 | PASS | `ReviewUpdateVersionIT` `..._AC_016_1_E6` (x3); `TicketRepository` queries; `TicketReviewReadServiceImpl:432,501` |
| 2 | AC-016.2 | PASS | `ReviewUpdateVersionIT.rejectingMixedBatch..._AC_016_2_E2`; `TicketDecisionServiceImpl:131-139` |
| 3 | AC-016.3 | PASS | `ReviewWholeCompanyIT.widensOnlyDepartment..._E3` |
| 4 | AC-016.4 | PASS | `ReviewWholeCompanyIT` false/null/absent (parameterized) |
| 5 | AC-016.5 | PASS | `ApproveDialog.test.tsx` (unchecked on reopen E24; disabled with "Restricted in Jira: this Project only") |
| 6 | AC-016.6 | PASS | `VersionTag.test.tsx`; used in `ReviewQueueTable` and `ReviewTicketContent` |
| 7 | AC-016.7 | PASS | `StrictBooleanDeserializerTest`; `ReviewWholeCompanyIT` `"true"`/`"false"`/`1`/`0` -> 400; `ReviewUpdateVersionIT..._E1` rollback |

## Traceability
```
  ✓ AC-016.1  backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java
  ✓ AC-016.2  backend/src/test/java/vn/tsolve/review/ReviewUpdateVersionIT.java
  ✓ AC-016.3  backend/src/test/java/vn/tsolve/review/ReviewWholeCompanyIT.java
  ✓ AC-016.4  .../controller/StrictBooleanDeserializerTest.java, .../review/ReviewWholeCompanyIT.java
  ✓ AC-016.5  frontend/src/features/review/components/ApproveDialog.test.tsx
  ✓ AC-016.6  frontend/src/features/review/components/VersionTag.test.tsx
  ✓ AC-016.7  StrictBooleanDeserializerTest, ReviewUpdateVersionIT, ReviewWholeCompanyIT
trace ticket-review (STORY-016): 7/7 acceptance criteria have a test
```

## Issues

Blocking: none.

Decision under review (every Approve opens the dialog). AC-002.3 says a single Ticket is approved without the bulk
confirmation; AC-016.5/D-R2 need the box reachable for a single Ticket, otherwise a one-Ticket Approve could never widen
the scope. AC-016.5 is the later, more specific criterion and Task 26 says the dialog replaces the confirm in both
places, so the decision is right. The "approve a ticket they authored" half of AC-002.3 is kept
(`ReviewTicketDetail.test.tsx:166`).

Non-blocking:
- N1. `harnessclaude/artifacts/03-modules/ticket-review/spec.md:87` (AC-002.3) still reads "submit without the bulk
  confirmation"; tests named AC-002.3 now click OK in a dialog. Fix: amend AC-002.3 ("...through the Approve dialog,
  D-R2") per the spec-first rule (needs the user's re-approval of the spec; not a code change).
- N2. `ApproveDialog.tsx` hard-codes "Use for the whole company", "Restricted in Jira: this Project only", the title and
  "OK"; frontend/AGENTS.md prefers the MSG catalog. The spec quotes the strings literally and they have no MSG id, so
  acceptable; add catalog entries if the team wants one place.
- N3. `ReviewWholeCompanyIT` E5 puts a REJECTED ticket in the batch, which fails in `validateBatch` before any scope
  change, so it proves "no partial write" but not a rollback after the widen. Fix: add a case where a later step throws
  after widening (e.g. a failing `audit.record`; `AuditService` is already a `@MockBean`).
- N4. `TicketDecisionServiceImpl:124-130`: widening is not visible in the audit trail (one APPROVE entry per Ticket, no
  detail). The spec is silent; consider adding `useForWholeCompany` or the scope before/after to the audit details.
- N5. `TicketRepository.java:181,209` (`findResubmittableSections`, `resubmitSolutionFormTicket`) stay SOLUTION_FORM only,
  so an UPDATE version in Changes requested shows in Jira feedback but cannot be resubmitted from Jira. This belongs to
  jira-app, outside AC-016.1 (STORY-009..015); confirm it is intended, otherwise such a version can only expire.
- N6. Versions already in PENDING_REVIEW before 073 have a null queue-entry time; no backfill. Fine for dev data;
  mention in the PR if production holds any.

## Test Report
- Frontend: `npx vitest run src/features/review src/features/tickets` -> Test Files 30 passed, Tests 272 passed (this
  session). `tsc --noEmit` ran clean (no output).
- Backend: not run by the reviewer (`mvn` unavailable here). Developer: 3,797 unit + 1,288 IT green after the main merge.
  PR #455 CI (backend unit, 4 IT shards, frontend checks and tests) was pending at review time; merge when it is green.
