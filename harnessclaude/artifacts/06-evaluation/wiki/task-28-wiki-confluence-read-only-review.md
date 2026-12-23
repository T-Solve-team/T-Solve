---
module: wiki
feature: wiki-confluence-read-only
task: 28
verdict: pass
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 28: Read-only Space, AI exclusion and document fields

## Summary
Commit range default `1279e774..281f9516`. Checked against STORY-009 AC-009.9 and AC-009.11 (ports and view rule), AC-009.12 and AC-009.18.
- Read-only rule: every write of STORY-003/-004/-005 refuses a linked Space with 409 MSG06. Folder writes check after the Space lock. Upload extract and publish check, and publish checks again under the lock. Trash, restore and permanent delete share `requireManagedDocument`. View permissions stay writable, as AC-009.12 allows.
- `AccessSql.VIEWABLE_DOCUMENT` shows an `access_unmapped` page only to the Space's Knowledge Managers.
- `AI_SOURCE` and `BEST_PASSAGES` drop `not_at_source` and `access_unmapped` pages from `WikiSources` (`nearest`, `nearestCompanyWide`, `unavailable`), `WikiSourceRetrieval` and `WikiDocumentAccess.available`. Wiki list, search and detail still show a `notAtSource` page (AC-009.9).
- DTOs carry `source`, `sourceUrl` and `notAtSource`, and `fileSize` can be null. The owner is `COALESCE(owner, source_author)` through a LEFT JOIN. A Confluence page always answers `canDelete` false. `/file` answers 404 MSG110 for a Confluence page.
- The OpenAPI contract and the generated client match the DTOs.
- No security leak found: an unmapped or restricted page reaches neither non-managers nor any AI source.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.9, -.11, -.12 and -.18 behave as the spec says (code read and tests). |
| Completeness | pass | Every write endpoint of STORY-003/-004/-005 is guarded. All ports named in AC-009.9 and AC-009.11 filter both flags. |
| Correctness | pass | ITs cover each guarded write (`WikiFolderIT`, `WikiUploadIT`, `WikiTrashIT`), the AI exclusion and the Knowledge-Manager-only view (`WikiAccessIT`), and the DTO fields (`WikiTrashIT`). The main session runs the full `mvn verify`. |
| Integration | pass | `WikiDocumentTitles` (the knowledge-gap link titles) now also hides `notAtSource` and unmapped pages. This is stricter than the spec but safe (see Assumptions). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009` gives 21/22. Results for this task's criteria:
- AC-009.9: WikiDocumentTitlesIT, WikiAccessIT, WikiConfluenceSyncIT
- AC-009.11: WikiIndexJobHandlerTest, WikiAccessIT, WikiConfluenceSyncIT
- AC-009.12: WikiTrashIT, WikiUploadIT, WikiFolderIT
- AC-009.18: WikiTrashIT, WikiConfluenceSchemaIT

AC-009.21 shows as missing, but Task 29 / KAN-499 owns it, not this task (see the Task 29 review).

## Issues
No blocking issues. Informational only:
1. INFO: `backend/src/test/java/vn/tsolve/wiki/WikiDocumentTitlesIT.java:94`. A stale comment still says STORY-009 is "not in the schema yet". Also, `findViewableTitle` no longer uses only `VIEWABLE_DOCUMENT`. Fix: update the comment.
2. INFO: `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiTrashServiceImpl.java:155`. The read-only check runs before the row lock and takes no Space lock. This is harmless today, because only an empty Space can be linked. Note it in case linking ever allows content.
3. INFO: the task list planned a separate `WikiSpaceWriteGuard`. The code calls `access.isConfluenceLinked` inline in 4 places instead. This is acceptable, but a single helper would stop a future write path from skipping the check.

## Assumptions made
- Hiding `notAtSource` and `access_unmapped` titles from `WikiDocumentTitles` (`AccessRepository.java:63`) is accepted. AC-009.9 names only three ports, but the task scope asked for this, and it hides more rather than less. Ask the user whether a knowledge gap that links to a page gone from Confluence should still show its title.
- Search keeps listing `notAtSource` pages. AC-009.9 says "keep it readable and listed", which overrides the task note "search excludes not_at_source".

## Test Report
See task-28-wiki-confluence-read-only-test-report.md (main session full run).
