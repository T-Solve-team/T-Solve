---
module: ticket-repository
feature: solution-versions-detail
task: 37
verdict: pass
attempt: 2
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 37: Versions and replaced-by on Ticket Detail

## Summary
Attempt 2. Attempt 1 was the combined review of PR #453 (`task-37-38-versions-pr453-review.md`, pass). This attempt checks the code as it is on main now (dbcbe841; no code change after #458) against the current approved spec, which commit 9a4c0194 changed after attempt 1. AC-013.12, AC-013.15 and AC-013.16 are met and each has a test that checks it. The earlier findings that belong to this task are fixed: N2 (Re-publish is now also hidden when a newer version is open), N5 (`uq_ticket_ticket_id_version` covers the chain lookup). One new non-blocking risk: the version filter repeats the Ticket Detail read rule, and that rule does not yet follow the reworded AC-008.1 (Solution scope). Task 39 already plans this fix. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.12: `detail()` returns `version`, `replacesTicketId`, `replacedByTicketId` and `versions` (id, version, status, writer, createdAt) from `findVersions` (ordered by version, createdAt, id), filtered by `visibleVersions` (TicketReviewReadServiceImpl.java:401-414, 439-464). A Published or Needs update version needs Department access, which is checked lazily once. Any other status needs its writer or a PM of the Project, so another user's Draft is hidden. `replacedByTicketId` comes from the already-filtered chain and only counts lineage statuses (Published, Needs update, Unpublished), so a Rejected or Draft successor never counts (:466-489). AC-013.15: `VersionList` lists the versions oldest first when more than one is visible. `VersionCompare` lets the user pick two and shows the five sections side by side, with `<del>`/`<ins>` from a whitespace-preserving word LCS (`wordDiff.ts`; cap 4M cells, then remove-all/add-all), rendered as text nodes. AC-013.16: `ReplacedByNotice` shows "Replaced by version N" linking to the replacement. `TicketPublicationActions.tsx:403-404` hides Re-publish when `replacedByTicketId` is set or an open newer version is visible. |
| Completeness | pass | All three ACs are implemented. No EXTRA behaviour beyond the "Replaced by a newer version" fallback label when the replacement is not in the visible chain (ReplacedByNotice.tsx:20-22). This is harmless. |
| Correctness | pass | CI is green on PR #453 (backend unit + 4 IT shards incl. `TicketVersionsDetailIT`, frontend checks + 4 test shards) and on later code PRs #457 (frontend) and #458 (backend). Main has had no code change since #458. Not re-run locally (no mvn/java/node on this machine); see the test report. |
| Integration | pass | OpenAPI `ReviewTicketDetail.version/replacesTicketId/replacedByTicketId/versions` and `TicketVersionSummary` match `TicketReviewView.Detail`/`VersionSummary`. The generated client is committed, and frontend-checks in CI verify that `generate:api` leaves no diff. ticket-review reuses the same detail (VersionTag, ApproveDialog in #455-#457) without changing the contract. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-013` (task's criteria):
```
  ✓ AC-013.12  backend/src/test/java/vn/tsolve/ticket/assist/TicketVersionsDetailIT.java
  ✓ AC-013.15  frontend/src/features/tickets/components/VersionCompare.test.tsx
  ✓ AC-013.16  frontend/src/features/tickets/components/ReplacedByNotice.test.tsx
trace ticket-repository (STORY-013): 17/17 acceptance criteria have a test
```
Tests checked: `TicketVersionsDetailIT`: chain oldest first with replace ids for a PM, chain filtered for a Resolver, own Unpublished shown but another user's Draft hidden, a Rejected version is not a replacement. `VersionCompare.test.tsx`: list and diff with marked text, and no section for one visible version. `ReplacedByNotice.test.tsx`: notice with link and no Re-publish, and no notice with Re-publish kept. `TicketPublicationActions.test.tsx:137-150`: Re-publish hidden behind an open version and kept for a closed one.

## Issues
No blocking issues.

Non-blocking:
1. `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketReviewReadServiceImpl.java:386-390, 439-464`: `visibleVersions` repeats the Ticket Detail read rule instead of calling one shared predicate. Both still use the old Department-only rule for Published/Needs update, not the reworded AC-008.1 (scope COMPANY/PROJECT, D52). So AC-013.12's "versions the caller may open" follows the old rule. Iteration-1 Task 39 (`scope-aware-ticket-detail`, pending) names `visibleVersions` as a caller of the new rule. Fix: in Task 39, extract one `canOpen(ticket, caller)` and use it in both places, and add a chain case with mixed scopes to `TicketVersionsDetailIT`.
2. `TicketReviewReadServiceImpl.java:476-483`: when the direct successor is hidden from the caller, the fallback links the newest later Published/Needs update version. This is reasonable, but no test covers it. Fix (optional): one IT case.
3. Earlier findings: N2 is fixed (TicketPublicationActions.tsx:357-363, 403-404, with tests). N5 is resolved by `uq_ticket_ticket_id_version UNIQUE (source_ticket_id, version)` (071-ticket-issue-assist.sql:29), which indexes the `findVersions` lookup.

## Assumptions made
- "Versions the caller may open" (AC-013.12) is judged against the read rule Ticket Detail uses on main today. The scope-aware AC-008.1 counts as the pending Task 39, not a defect of this task, because Task 39 explicitly covers `visibleVersions`. The user may decide otherwise.
- The suites were not re-run locally. The CI results of PRs #453, #457 and #458 are accepted as test evidence, since main has had no code change after #458.

## Test Report
See `task-37-solution-versions-detail-test-report.md`. CI green on PR #453 (run 48106341594), PR #457 (run 48126099588) and PR #458 (run 48132171286). Trace: 17/17 STORY-013 criteria have a test.

## User decision (2026-12-09)
Accepted as pass: `visibleVersions` moves to the scope-aware AC-008.1 rule in Task 39 (`scope-aware-ticket-detail`).
