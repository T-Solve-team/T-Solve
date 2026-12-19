# Session log: Task 27 wiki-confluence-sync

**Module:** wiki
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-18

### Working on: wiki-confluence-sync (STORY-009, KAN-509)
- Spec first: AC-009.16 changelog row 2026-12-18 — the actor of a `SYNC` audit entry is the system (no user, actor name `T-Solve`), for a recurring run and for "Sync now"; `LINK`, `UNLINK` and `CREDENTIAL` keep the calling Knowledge Manager. Approved by the user.
- Contract: `POST /api/v1/wiki/spaces/{spaceId}/confluence-sync` (202; 404 MSG04 when the Space is not linked). `npm run generate:api` run (`useSyncWikiSpaceFromConfluence`).
- `WikiConfluenceSyncProperties` (`WIKI_CONFLUENCE_SYNC_INTERVAL`, `@Min(15)`, default 60) in `vn.tsolve.wiki.config`; `.env.example` and `application.yml` updated.
- `WikiConfluenceSyncRegistration` (recurring, like `JiraSyncRegistration`) reserves every linked Space whose Space and Department are Active; linking a Space (AC-009.2) and "Sync now" reserve one run.
- `WikiConfluenceSyncJobHandler`: read phase, then one write transaction (link row locked, create/update by page id when `source_modified_at` changed, `notAtSource`, `accessUnmapped` with passage delete, SUCCEEDED/FAILED with error code, WARN log of AC-009.14, audit only when counts > 0 through `WikiSystemAuditRepository`), then `WikiIndexJobHandler` enqueued after commit. A stale `RUNNING` is taken over after 2 × interval.
- Deviations from the plan's file list: the link repository is `SpaceConfluenceLinkRepository` (renamed in Task 26), document queries went into `WikiDocumentRepository` (no `WikiChunkRepository` change); the job handler is covered by `WikiConfluenceSyncIT` (WireMock Confluence) instead of a separate `WikiConfluenceSyncJobHandlerTest`.
- Tests: `WikiConfluenceSyncIT` 11/11, `WikiConfluenceSyncPropertiesTest` 2/2, `WikiConfluenceServiceImplTest` 21/21, `WikiConfluenceControllerTest` 10/10, `WikiIndexJobHandlerTest` 24/24.
- Backend `mvn verify`: unit 5366/5366; IT 1628/1630 — `HttpMetricsLabelIT` (BUG-514) and `WorkspaceProvisioningIT` tearDown `PSQL The connection attempt failed.` (BUG-515, logged); both pass rerun alone (5/5, 20/20); `spotless:check` clean.
- Frontend: format:check, lint, typecheck clean; test 2058/2058; build OK; `generate:api` matches the contract.
- `sdd.ts trace wiki STORY-009`: 18/22 (left: AC-009.12 Task 28; .19, .20 Task 29; .21 met by KAN-499 without an id-named test).
- Commit: default@9429280d.

### Next up
Task 28 wiki-confluence-read-only
