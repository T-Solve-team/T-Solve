# Session log: Task 28 wiki-confluence-read-only

**Module:** wiki
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-19

### Working on: wiki-confluence-read-only (STORY-009, KAN-509)
- Contract first: `source`, `sourceUrl`, `notAtSource` (required) on `WikiDocumentSummary` (and so `WikiDocumentDetail`); `fileName`, `fileSize` nullable; 409 MSG06 documented on every folder, upload, publish and trash write; `/file` 404 also for a Confluence document. `npm run generate:api` run.
- Read-only Space (AC-009.12): `AccessRepository.isConfluenceLinked` checked after the 404/403 checks in `WikiFolderServiceImpl.requireManager` (create, update, delete), `WikiUploadServiceImpl.requireManager` (extract, publish) and again after the Space lock in publish, and `WikiTrashServiceImpl.requireManagedDocument` (trash, restore, permanent delete) → 409 MSG06.
- View rule (AC-009.11): `AccessSql.VIEWABLE_DOCUMENT` grants an `access_unmapped` document only to the Space's Knowledge Managers.
- AI exclusion (AC-009.9, AC-009.11): `AccessSql.AI_SOURCE` and the passage query leave out `not_at_source` and `access_unmapped`; `WikiSources.unavailable` and `WikiDocumentAccess.available` use the new `findAvailableSources`; `findViewableTitle` excludes them too. `findAvailableDocuments` (Wiki reads, trash 403 vs 404, download) is unchanged, so a page gone from Confluence stays readable.
- Document fields (AC-009.18): `WikiSearchRepository` LEFT JOINs the owner with `COALESCE(o.full_name, w.source_author)`; `canDelete` needs `source = 'UPLOAD'`; download filters on `source = UPLOAD` → 404 MSG110.
- Frontend (compile only; the Confluence UI is Task 29): `WikiPreview` and `WikiDocumentPage` show the text when `fileName` is null; fixtures in wiki and `CloseKnowledgeGapModal.test.tsx` gain the three fields.
- Deviations: no `WikiSpaceWriteGuard` class (one repository query plus a one-line check per service; no constructor or mock change); tests went into the existing `WikiFolderIT`, `WikiUploadIT`, `WikiTrashIT`, `WikiAccessIT` instead of new `WikiConfluenceReadOnlyIT` / `WikiConfluenceAccessIT`; the in-app Wiki search still lists `notAtSource` documents (AC-009.9 "listed", AC-002.7/AC-002.10) — the plan's "search" read as the AI retrieval ports.
- Not tested: the publish re-check after the Space lock (needs a link/publish race).
- Tests: wiki ITs 154/154 (new: `WikiAccessIT` 2, `WikiFolderIT` 1, `WikiUploadIT` 1, `WikiTrashIT` 2); `WikiPortsTest` 9/9.
- Backend `mvn verify`: unit 5085/5085; IT 1635/1636 — only `HttpMetricsLabelIT` (BUG-514), 5/5 rerun alone; `spotless:check` clean.
- Frontend: format:check, lint, typecheck clean; test 2058/2058; build OK; `generate:api` matches the contract.
- `sdd.ts trace wiki STORY-009`: 19/22 (left: AC-009.19, .20 Task 29; .21 met by KAN-499 without an id-named test).
- Commit: default@281f9516.

### Next up
Task 29 wiki-confluence-ui
