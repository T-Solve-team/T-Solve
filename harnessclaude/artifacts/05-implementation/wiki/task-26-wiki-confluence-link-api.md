# Session log: Task 26 wiki-confluence-link-api

**Module:** wiki
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-17

### Working on: wiki-confluence-link-api (STORY-009, KAN-509)
- Contract first: `PUT/DELETE /api/v1/wiki/spaces/{spaceId}/confluence-link`, `PUT …/confluence-link/credential`, schemas `WikiConfluenceLink`, `LinkWikiConfluenceRequest`, `ReplaceWikiConfluenceCredentialRequest`; `WikiSpaceSettings.confluence` (nullable, required). `npm run generate:api` run.
- `WikiConfluenceController` + `WikiConfluenceService(Impl)`: Knowledge Manager check (403 MSG08, 404 MSG04); conflicts 409 MSG06 (already linked, key used by another Space, Space holds a folder or document, concurrent link through the unique indexes); Confluence read before any transaction (no site → `NO_SITE`, 502 MSG50); then under `lockActiveSpace` the checks again, the link saved with the token encrypted by `TokenCipher` (Workspace key), audit `KNOWLEDGE_SOURCE_CHANGE` with `operation`, `source`, `spaceKey`. Unlink deletes the Space's documents (passages by FK cascade) and the link in one transaction.
- `WikiPermissionRepository.findConfluenceLink` (JDBC, linker's full name); settings answer it.
- Renamed the T24 entity `WikiConfluenceLink` → `SpaceConfluenceLink` (and its repository) so the DTO keeps the contract's schema name.
- Request records leave the token out of `toString`.
- Frontend: `confluence: null` in the wiki MSW handler and `SpaceSettingsPage.test.tsx` (required field).
- Deviation: the first synchronisation queued by AC-009.2 moves to Task 27, which adds the reservation and the job.
- Tests: `WikiConfluenceServiceImplTest` 14/14, `WikiConfluenceControllerTest` 8/8, `WikiConfluenceLinkIT` 2/2; `WikiPermissionIT` 26/26, `WikiSpaceSettingsControllerTest` 19/19.
- Backend `mvn verify`: unit 5073/5073; IT 1618/1619 — only `HttpMetricsLabelIT` (BUG-514); `spotless:check` clean. A first run was stopped for low memory while the frontend tests ran in parallel; rerun alone.
- Frontend: format:check, lint, typecheck clean; test 2058/2058; build OK; `generate:api` matches the contract.
- `sdd.ts trace wiki STORY-009`: 15/22 (left: AC-009.5, .6, .11, .12 Tasks 27–28; .19, .20 Task 29; .21 met by KAN-499 without an id-named test).
- Commit: default@035ab076.

### Next up
Task 27 wiki-confluence-sync
