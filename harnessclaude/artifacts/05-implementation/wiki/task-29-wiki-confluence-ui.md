# Session log: Task 29 wiki-confluence-ui

**Module:** wiki
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-19

### Working on: wiki-confluence-ui (STORY-009, KAN-509)
- Spec first (approved 19/12): AC-009.20 gains the provisional confirmation `MSG_NEW_WIKI_1` (parameter `space_name`); "holds nothing" = no folder, no top-level document and an empty trash as 11.5 reads them; a rejected request shows MSG50 with `tracker_name` "Confluence".
- `ConfluenceLinkPanel` in a new "Confluence" tab of 11.5: link form for an empty Space (space key, email, masked API token, "Manage API tokens" link in a new tab, the spec note); for a linked Space the link details, last sync result, "Sync now", "Replace API token" (modal) and "Unlink" (asks `MSG_NEW_WIKI_1` first). Rejected requests show their message.
- Linked Space (AC-009.20): 11.1 hides "Upload documents", "New folder" and the folder action menu; the 11.5 Trash tab hides its Actions column.
- `ConfluenceSource` (AC-009.19): "Confluence" tag, plus "No longer at the source" while `notAtSource`, in the 11.1 list, the 11.1 preview and 11.2; preview and 11.2 add "Open in Confluence" (`target="_blank"`, `rel="noopener noreferrer"`), show the text, no Download.
- `shared/`: `MSG_NEW_WIKI_1` in the message catalog (with test); status tags `CONFLUENCE`, `NOT_AT_SOURCE` (colours provisional until the Figma kit). Needs FE Lead review.
- MSW: stateful handlers for link, replace token, sync and unlink.
- Deviations: the panel sits in its own tab, loaded only when opened (on the page it fetched folders and documents at load and made the existing `TrashTable` AC-005.15 test flaky; 4/4 green after the move); the 11.1 list shows only the tag, no "Open in Confluence" link (each row is already a link; no nested links); "Sync now" shows no success toast (the spec names no message), the details refetch.
- Not checked: the screens in the running app (tests only).
- Frontend: format:check, lint, typecheck clean; test 2070/2070 (12 new); build OK; `generate:api` no diff. Backend unchanged, `mvn verify` not run.
- `sdd.ts trace wiki STORY-009`: 21/22 (left: AC-009.21, met by KAN-499 without an id-named test).
- Commit: default@0a921c75.

### Next up
Evaluate the STORY-009 features (wiki-confluence-*).
