---
module: wiki
feature: wiki-confluence-sync
task: 27
verdict: fail
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 27: Synchronisation job and Sync now

## Summary
Reviewed `default@04201ca4..9429280d` against STORY-009. The task owns AC-009.5 to AC-009.11, AC-009.14, AC-009.15 (a running sync stores nothing) and AC-009.16 (`SYNC`).

Most of the design is sound:
- **Reservation:** an atomic `IDLE`-or-stale UPDATE to `QUEUED`, and a `QUEUED` to `RUNNING` claim, so a repeated delivery does nothing. AC-009.6 answers 202 without queuing a second run.
- **Read and write phases:** the read phase has no transaction open. The write phase runs in one transaction under the link-row lock.
- **Page handling:** create and update go by page id, and the partial unique index blocks a duplicate. Updates and re-indexing happen only when `source_modified_at` changed. The `notAtSource` mark is set and cleared.
- **Restrictions:** `accessUnmapped` deletes the passages, and `WikiIndexJobHandler` refuses unmapped documents.
- **Failures and audit:** a failure is recorded with its error code and logged at WARN with only the Space id, key, status and class. `SYNC` is audited as the system actor `T-Solve` only when a count is above 0. Indexing is queued after commit.
- **Configuration:** `WIKI_CONFLUENCE_SYNC_INTERVAL` defaults to 60, and a value below 15 stops startup.

One CRITICAL race breaks AC-009.15, so the verdict is fail.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-009.15: an unlink during the write phase leaves the sync's new pages in an unlinked Space (issue 1) |
| Completeness | pass | Every owned AC has a named test (trace below) |
| Correctness | fail | CRITICAL issue 1. The test run is delegated to the main session (see Test Report) |
| Integration | pass | Recurring registration follows the `JiraSyncRegistration` pattern. Index jobs are queued for `wiki-index` |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009`: 21/22. Task 27's ACs are all covered:
- AC-009.5: WikiConfluenceControllerTest, WikiConfluenceSyncPropertiesTest, WikiConfluenceServiceImplTest, WikiConfluenceSyncIT
- AC-009.6: WikiConfluenceServiceImplTest, WikiConfluenceSyncIT
- AC-009.7: ConfluenceStorageTextTest, ConfluenceClientTest, WikiConfluenceSchemaIT, WikiConfluenceSyncIT
- AC-009.8: WikiConfluenceSchemaIT, WikiConfluenceSyncIT
- AC-009.9: WikiDocumentTitlesIT, WikiAccessIT, WikiConfluenceSyncIT
- AC-009.10: ConfluenceClientTest, WikiConfluenceSyncIT
- AC-009.11: WikiIndexJobHandlerTest, WikiAccessIT, WikiConfluenceSyncIT
- AC-009.14: ConfluenceClientTest, WikiConfluenceSyncIT
- AC-009.15: WikiConfluenceControllerTest, WikiConfluenceServiceImplTest, WikiConfluenceSyncIT (covers only an unlink during the read phase)
- AC-009.16: WikiConfluenceServiceImplTest, WikiConfluenceSyncIT
- (AC-009.21 is missing a test, but this task does not own it.)

## Issues
CRITICAL (blocks pass):
1. `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiConfluenceServiceImpl.java:133-138` with `WikiConfluenceSyncJobHandler.java:137-139`: AC-009.15 is broken when unlink overlaps the write phase. The sequence:
   1. The sync locks the link row and inserts new pages.
   2. Unlink locks only the Space row, then runs `DELETE FROM wiki_document`. READ COMMITTED does not see the uncommitted inserts.
   3. Unlink waits on the link row. It deletes the row once the sync commits.

   Result: Confluence documents stay in an unlinked Space, and their index jobs are already queued. The Space can never be linked again (AC-009.4), and it holds pages that should not be there. The IT `storesNothingWhenTheSpaceIsUnlinkedDuringTheRun_AC_009_15` covers only an unlink during the read phase.
   Fix: in `unlink`, lock the link row (`links.lockById(link.getId())`, `PESSIMISTIC_WRITE`) before `deleteDocumentsOfSpace`. A running write then either commits first, so its pages are deleted, or finds no link and stores nothing. Add an IT that holds the write phase with a latch while unlink runs.

Informational (does not block):
2. `WikiConfluenceSyncJobHandler.java:108`: an exception in the write transaction (a DB error, a duplicate page id in the Confluence answer, a JSON error) leaves the link `RUNNING` with no failure recorded. JobRunr retries find it not `QUEUED`, so the Space is stuck until the 2 × interval takeover, and AC-009.13 shows the previous result. Fix: catch around the write and call `fail(link, "INTERNAL", 0, e)`.
3. `WikiConfluenceServiceImpl.java:122-126`: `replaceCredential` writes the whole entity without a lock. It can overwrite `sync_state`, either bringing back `RUNNING` or resetting to `IDLE`, which allows a second concurrent run (AC-009.5). Details are in the Task 26 review, issue 2.
4. `WikiConfluenceSyncJobHandler.java:182-187`: a page whose restrictions were lifted (no other change) loses the mark and is re-indexed, but no count moves. A run that only lifts restrictions writes no audit entry. Fix: count it as `updated`, or confirm with the PO that this is intended.
5. `WikiConfluenceSyncJobHandler.java:121-135`: the read phase keeps every page body of the space in memory. A large Confluence space could exhaust the worker heap. Consider a page cap, or reading only the pages whose `modifiedAt` changed.
6. `backend/src/main/java/vn/tsolve/wiki/config/WikiConfluenceSyncProperties.java:8-13`: a non-integer value (`abc`, `20.5`) fails in Spring binding with the property name `tsolve.wiki.confluence.sync-interval-minutes`, not `WIKI_CONFLUENCE_SYNC_INTERVAL` as AC-009.5 asks. Only the below-15 case is tested.
7. `WikiConfluenceSyncJobHandler.java:93-97`: the job does not check again that the Space and Department are still Active. A run queued before the Space was hidden still writes. This is minor.

## Assumptions made
- "A running sync stores nothing" (AC-009.15) is read as covering the whole run, including the write phase, not only the read phase.
- Lifting `accessUnmapped` alone is not counted in any audit field (issue 4). AC-009.16 lists only the four counts. Judgment call for the PO.
- Issue 3 is rated informational (narrow window, heals itself). The user may decide it should block.

## Test Report
See task-27-wiki-confluence-sync-test-report.md (main session full run)
