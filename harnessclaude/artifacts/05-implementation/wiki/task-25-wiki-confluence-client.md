# Session log: Task 25 wiki-confluence-client

**Module:** wiki
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-17

### Working on: wiki-confluence-client (STORY-009, KAN-509)
- `ConfluenceStorageText` (jsoup 1.24.1, XML parser): headings, paragraphs and list items one per line; table rows as `header: cell` pairs joined by `; ` (empty header `Column <n>`, empty cell skipped); macro bodies kept (CDATA of code macros, line by line), macro parameters dropped; HTML entities decoded; then `TextCleaner`.
- `ConfluenceClient`: Basic auth on `{site}/wiki/rest/api`, GET only, 10 s connect / 30 s read; `readSpace`, `pages` (follows `_links.next`), `isViewRestricted` (user or group restriction size > 0). `Account.toString` leaves the token out.
- `ConfluenceException`: 502 MSG50 with `error_message` = error code; carries the HTTP status, never a cause, account or content.
- Decisions / deviations from the design:
  - A `next` link is followed only when it starts with `/rest/api/`, on the bound site (`_links.base` of the answer is ignored), so the token never goes to another host.
  - Above 5,000 pages the sync fails with `TOO_MANY_PAGES` (design said "reads at most 5,000"): truncating would mark the pages left out as `notAtSource`.
  - A malformed `version.when` maps to `UNREACHABLE`.
  - `author` = `history.createdBy.displayName`, else `version.by.displayName`, else null.
  - Tests use `MockRestServiceServer` (pattern of `JiraRestIssueCreatorTest`) instead of WireMock: unit speed, no Docker.
- Tests: `ConfluenceClientTest` 13/13, `ConfluenceStorageTextTest` 6/6.
- `mvn verify`: unit 5051/5051; IT 1616/1617 — the failure is `HttpMetricsLabelIT` (BUG-514), again; it fails in every full run and passes alone. `spotless:check` clean.
- `sdd.ts trace wiki STORY-009`: 8/22.
- Commit: default@7fc3c9d7.

### Next up
Task 26 wiki-confluence-link-api
