---
module: wiki
date: 2026-11-13
owner: BA
---

# Spec: wiki

Covers UC-38 to UC-50, Wiki Space and Wiki Document Management (Jira epic KAN-91, stories KAN-163 to KAN-177). Source: SRS v3460, folder `Sua_31-10` (UC-38 to UC-50; screens 11.1 to 11.5; GBR-12, GBR-17, GBR-29 to GBR-32, GBR-34 to GBR-36; MSG01, MSG02, MSG04, MSG05, MSG06, MSG07, MSG08, MSG28, MSG84 to MSG90, MSG95, MSG100 to MSG103, MSG106, MSG107, MSG110), `SRS_Delta.md` (CR-09: PDF and DOCX only). Decisions: `artifacts/04-plans/wiki/iteration-1/kan-91-decisions.md` (W1 to W30).

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-27 | STORY-001, STORY-006 | AC-001.2: the user's Departments include every own Department. AC-006.1 and AC-006.11: Space Settings shows all Departments of a person (`homeDepartments`) (KAN-676) | A person in two mapped Jira groups got no Department and lost their access. User decision 27/12 (KAN-676): several Departments, all equal |
| 2026-12-26 | STORY-002 | New AC-002.28: at most 20 original files are sent at the same time; one more is refused with 503 | BUG-588: the file is now written on the request thread, so two threads no longer write the headers; that removes the 30 s limit, and the cap keeps slow readers from holding every server thread. User decision 26/12 (KAN-613) |
| 2026-11-17 | STORY-006 | **Several Knowledge Managers per Space (KAN-362).** A Space has one to three Knowledge Managers (identity AC-005.13, AC-007.14). Requirement 4: "the Space's Knowledge Manager" means any of them, so every Knowledge Manager of the Space manages it. AC-006.11 reworded: the Space header lists all Active Knowledge Managers. Interface: `WikiSpaceSettings.knowledgeManager` (one nullable name) becomes `knowledgeManagers` (a list of names). No criterion added or removed | User (Dương), 2026-11-17: several Knowledge Managers per Space; Space Settings shows them as a list |
| 2026-11-13 | STORY-001 to STORY-006 | Initial spec: UC-38 to UC-50 | KAN-91 |
| 2026-11-13 | STORY-002 to STORY-004 | Builder check: AC-002.13 leaves the trash read to AC-005.4; `q` limits as received (AC-002.7, AC-002.9); AC-003.7 covers an unknown `folderId`; AC-004.10 names its code; AC-004.12 in the same transaction | Inline builder check |
| 2026-11-14 | STORY-005 | AC-005.2 excepts the Knowledge Manager's read of AC-005.4; new AC-005.17: a restore that loses its title to a concurrent request answers 409 MSG84; pull request numbers replaced by Jira keys | Review of #223 (findings 1, 4, 8) |
| 2026-11-14 | STORY-001 | AC-001.1: the Space's own Department grants View to every user whose Departments (AC-001.2) include it, so a Ticket Resolver in a Project of that Department views the Space; matches Functional 2 and identity AC-011.5 | Task 1 review (KAN-170), user decision |
| 2026-11-15 | STORY-002, STORY-005 | AC-002.11 and AC-005.4 add `inTrash` to `WikiDocumentDetail`; new AC-005.18: a trashed document on 11.2 shows the "In trash" tag and no Download (its file answers 404 by AC-002.13) or Delete | PR #255 review, finding 1 (user decision: StatusTag preset IN_TRASH) |
| 2026-11-17 | STORY-001 | New AC-001.12 (KAN-294): `WikiSources.nearestInProjectDepartment`, the Wiki passages the members of a Department may read, for the Jira App's Ask T-Solve page that has no T-Solve user | chatbot STORY-012, jira-app STORY-010 change (user, 17/11) |
| 2026-11-17 | STORY-001 | AC-001.12 reworded: `WikiSources.nearestCompanyWide` returns Company-wide documents only, not the Department's own | KAN-294 risk review (user, 17/11): the MSG80 rule for a page without a T-Solve user |
| 2026-11-21 | STORY-002, STORY-004, STORY-007 (new) | **Document type and document-type-aware chunking (KAN-374).** New STORY-007: every document has one of ten document types; the AI suggests it on the extract step and the Knowledge Manager confirms it before publishing; the indexing job converts the original file to Markdown with docling-serve and chunks it by type, each passage starting with `[type] Title > headings`; docling failing falls back to the plain splitter. Reworded: AC-002.10 (`documentType` on every document item), AC-002.14 and AC-002.24 (Type shown on 11.1), AC-002.19 (Type on 11.2), AC-004.1 (`documentType` suggestion), AC-004.6 and AC-004.10 (`documentType` per row, required), AC-004.12 (audit detail), AC-004.14 (the plain splitter now serves `OTHER` and the fallback, with the prefix), AC-004.20 (Type column on 11.3). Interface: `WikiDocumentSummary`, `WikiUploadPreview`, `WikiPublishMetadata`, new enum `WikiDocumentType`, error MSG06; Required from: ai `LlmClient.chat`, docling-serve. Existing documents get `OTHER` and keep their passages. Retrieval does not filter by type | User, 2026-11-21: type list and rules; AI suggests, Knowledge Manager confirms; docling-serve on the AI VPS; the type is written into the passage, no retrieval filter. Decisions: `artifacts/04-plans/wiki/doc-type-chunking-decisions.md` |
| 2026-11-18 | STORY-002 | **11.1 Wiki Home as a three-pane explorer (KAN-372).** AC-002.14 to AC-002.17 reworded: a navigator ("Company-wide", the Spaces, the selected Space's folder tree), a list pane (search box on top, document rows) and a preview pane; selecting in the navigator drops the search. New AC-002.22 (Company-wide entry), AC-002.23 (search results in the list pane, "Clear search"), AC-002.24 (preview of the selected document, `?doc=`), AC-002.25 (preview of a document no longer available). No backend change | User (Hải Anh), 2026-11-18: 11.1 must match the approved preview `wiki-variant-b.html`; preview fetches the document detail; a navigator selection clears the search |
| 2026-11-21 | STORY-007 | AC-007.2: the files of one extract request are classified one at a time, not in parallel. AC-007.3: the timeout counts per file from the start of its call and stops the LLM call | PR #303 review (BUG-355): `AI_MAX_CONCURRENT` is 2 with a 1 s permit wait, so parallel calls for 3 to 10 files fell to `OTHER` without asking the LLM, and a timed-out call kept its slot for up to 60 s, starving the chatbot and triage |
| 2026-11-22 | STORY-002 | **View images in Wiki documents.** AC-002.19 reworded: 11.2 shows the original file with its images and tables (PDF in the browser's PDF viewer, DOCX rendered with `docx-preview`) instead of the extracted plain text. New AC-002.26: plain text when the file cannot be loaded or rendered, or the document is in the trash. 11.1 preview pane unchanged. No backend change | User, 2026-11-22: "wiki can view the images in uploaded documents". Decisions: `artifacts/04-plans/wiki/view-images-decisions.md` |
| 2026-11-22 | STORY-007 | AC-007.3: one extract request spends at most `tsolve.wiki.classify.total-timeout` (60 s) on classification; rows still waiting after it get `OTHER` | PR #303 review (BUG-390, first logged as BUG-360): 10 files at 20 s each kept one extract request open for up to 200 s, past common proxy and browser timeouts (504) |
| 2026-11-23 | STORY-002 | **First page of the original file in the 11.1 preview pane (KAN-372).** AC-002.24 reworded: the preview pane shows the first page of the original file of AC-002.12 at the pane's width (a PDF in the browser's own PDF viewer opened at page 1, a DOCX rendered with `docx-preview`, its first page only) in place of the first 420 characters of its content. New AC-002.27: the first 420 characters as before when the file cannot be loaded or rendered. No backend change | User, 2026-11-23: the preview pane should look like the opened document; DOCX first page only, PDF in the native viewer at page 1 (it can still scroll on). Decisions: `artifacts/04-plans/wiki/view-images-decisions.md` row 5 |
| 2026-11-24 | STORY-007 | AC-007.3: the total budget defaults to 45 s and counts from the start of the request, file parsing included. AC-007.4: a POLICY article starts at a plain or bold `Điều <n>` / `Article <n>` line, not at a list item that cites one | PR #310 review: 60 s after parsing still passed a 60 s proxy timeout; the list form cut a bullet list of citations into one unit per bullet |
| 2026-11-23 | STORY-004, STORY-007, STORY-008 (new) | **Clean text before indexing.** New STORY-008: the extracted text is cleaned (Unicode NFC, invisible and control characters, whitespace, hyphenated line ends, table-of-contents lines, PDF page headers, footers and page numbers, DOCX without headers and footers) before it is stored, counted, classified, searched and split; Markdown from docling-serve gets the same text cleaning before chunking, and each passage loses its Markdown syntax after chunking; tables of every type are written as `header: cell` pairs; passages with fewer than 10 letters or digits and repeated passages are dropped before the 200 cap. Reworded: AC-004.14 and AC-007.6 (the cap counts the passages left after AC-008.8). Requirement 9 added. Out of Scope: legacy Vietnamese encodings, unwrapping PDF lines, cleaning existing documents before they are indexed again. No interface change | User, 2026-11-23: only `\0` was removed; Markdown and layout noise reached the passages. Decisions: `artifacts/04-plans/wiki/text-cleaning-decisions.md` |
| 2026-11-23 | STORY-008 | AC-008.2: the run-of-spaces collapse keeps the indentation at the start of a line, so an indented Markdown code line or a nested list item keeps its level and is not read as a heading | KAN-387 review, finding 7 (user, 23/11) |
| 2026-12-06 | STORY-009 (new), STORY-001, STORY-002 | **Confluence-linked read-only Spaces (Issue Assist redesign, WP-10, KAN-509).** New STORY-009 (AC-009.1 to AC-009.21): an empty Space can be linked to one Confluence space; its pages arrive by a periodic synchronisation and "Sync now", read with the Jira App's token (one way, ADR-0005), as top-level `DEPARTMENT` documents of type `OTHER` with a "Confluence" tag and a link to the original; the Space is read-only in T-Solve; a page with Confluence view restrictions is seen only by the Space's Knowledge Managers and never reaches AI; a page gone from the source is marked "No longer at the source" and leaves AI; unlinking deletes the pages. Requirement 10, Out of Scope, Interface Contracts (three endpoints, `WikiConfluenceLink`, new `AuditAction` `KNOWLEDGE_SOURCE_CHANGE`) and Required from other modules follow | Brief stories 79–82, ADR-0005; user decision 06/12: periodic synchronisation plus Sync now; decisions C1–C9 delegated by the user, listed in `artifacts/04-plans/wiki/confluence-source-decisions.md` for PO review |
| 2026-12-07 | STORY-009 | **Confluence is read with its own API token (decision C1 changed).** AC-009.1 to AC-009.3 reworded: the Knowledge Manager enters an Atlassian account email and a Confluence API token when linking; Basic authentication on the Workspace's Atlassian site; the token is stored encrypted with `TokenCipher` and never logged or returned. New AC-009.22: replace the email and token of a linked Space (`PUT …/confluence-link/credential`). AC-009.13 adds the account email, AC-009.16 the audit operation `CREDENTIAL`, AC-009.17 the new endpoint, AC-009.20 the form fields and "Replace API token". Required from: the Forge Confluence scopes of jira-app are dropped; workspace `TokenCipher` added | User decision 07/12 (C1 option b): a Forge app token for Confluence needs the app installed on Confluence too; decisions C1b and C1c in `artifacts/04-plans/wiki/confluence-source-decisions.md` |
| 2026-12-07 | STORY-009 | **Delegated decisions accepted; Confluence permissions left open.** C1b, C1c, C3 to C9 take their proposals as the answers (no criterion changes). C2 and C2b (Confluence page restrictions and space permissions) stay open: `[NEEDS CLARIFICATION]` added to AC-009.10; AC-009.10, AC-009.11 and AC-009.20 keep the proposal until the PO answers | User, 07/12: answer every question with its proposal except Confluence permissions; `artifacts/04-plans/wiki/confluence-source-decisions.md` (Status) |
| 2026-12-08 | STORY-009, STORY-001 | C2 and C2b answered with their proposals: a page with Confluence view restrictions is seen only by the Space's Knowledge Managers and kept out of AI (AC-009.10, AC-009.11 as written); Confluence space permissions are not mapped (AC-009.20). The `[NEEDS CLARIFICATION]` of AC-009.10 removed. New AC-001.13: `GapWikiLinks.wikiPage` for knowledge-gap | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` D6, B9): the open question blocked approval (handoff section 7); `GapLinks` had two implementers, so knowledge-gap splits it. User, 08/12: fix them all, choosing the recommended option |
| 2026-12-18 | STORY-009 | AC-009.16: the actor of a `SYNC` audit entry is the system (no user, actor name `T-Solve`), for a recurring run and for "Sync now"; `LINK`, `UNLINK` and `CREDENTIAL` keep the calling Knowledge Manager | KAN-509 Task 27: a synchronisation runs in the worker with no signed-in user, and the spec named no actor. User decision 18/12 (option: "T-Solve", as tracker and ticket-review label system actions) |
| 2026-12-19 | STORY-009 | AC-009.20: the Unlink confirmation is the provisional message `MSG_NEW_WIKI_1` "Unlink <Space name> from Confluence? Every page of this Space is removed from T-Solve." (parameter `space_name`) (fe-foundation catalog); "holds nothing" means 11.5 finds no folder, no top-level document and an empty trash; a rejected request shows MSG50 with `tracker_name` "Confluence" | KAN-509 Task 29: no MSG code held the confirmation text and the settings answer does not say whether the Space is empty; user decision 19/12 (new catalog message; check folders, documents and trash) |
| 2026-12-24 | STORY-008 | AC-008.7: a `*` after a letter, a digit or `/` is kept as text | BUG-517: globs and products lost characters. System audit, under the user's delegation of 23/12 |
| 2026-12-25 | STORY-001 | AC-001.5 and AC-001.12: the Chatbot gets up to three nearest passages of a document as one item, at most 3,000 characters, instead of the best passage only. AC-001.7 (AI Solution Suggestion) keeps one passage | BUG-614, BUG-615 (KAN-623): a page is indexed as one passage per heading (AC-007.4), so the section that answers ("Cách mượn", "Khi nào cần VPN") never reached the model when another section of the page was nearer. Decided by Trần Hải Anh, 25/12; the owner of the module reviews the pull request |

## Requirements

### Functional
1. Every Department has exactly one Space (workspace, GBR-29). Wiki adds folders (at most three levels), Wiki documents, their trash and the View permissions of the Space.
2. A user can view a Space when they are its Knowledge Manager, when one of their Departments has View on it, or when they have their own View permission on it (GBR-30). The Space's own Department always has View; it is shown, not stored, and cannot be removed.
3. A user can view a Wiki document when it is Published and either Company-wide or in a Space the user can view (GBR-31). The Spaces and documents of a Hidden Space or a Deleted Department are not shown to anyone (GBR-17).
4. Only a Knowledge Manager of a Space manages its folders, documents, trash and permissions (GBR-32). A Space has one to three Knowledge Managers (identity, KAN-362); "the Space's Knowledge Manager" in this spec means any of them.
5. Uploaded PDF and DOCX files are stored as the original file plus their extracted text. A document is Published at once and indexed in the background for meaning-based retrieval (GBR-12).
6. Wiki provides the Wiki sources of the Knowledge Chatbot (all documents the user can view) and of AI Solution Suggestion (Company-wide documents only, GBR-35), and answers whether a cited document is still available (MSG110).
7. Every change to a folder, document or permission is recorded in the audit log.
8. Every document has exactly one document type (`POLICY`, `RUNBOOK`, `GUIDE`, `FAQ`, `REFERENCE`, `SPEC`, `RECORD`, `ANNOUNCEMENT`, `FORM`, `OTHER`), chosen by the part that makes up most of its content. The AI suggests it on upload and the Knowledge Manager confirms it. The indexing job cuts the document into passages along the units of its type.
9. The text of a document is cleaned of layout noise (page headers, footers and numbers, tables of contents, invisible characters) before it is stored, and of Markdown syntax before a passage is embedded, so retrieval matches the document's words.
10. A Space can be linked to one Confluence space, a Knowledge source (glossary). Its pages are read into the Space one way (ADR-0005), shown with a "Confluence" label and a link to the original, and the Space is read-only in T-Solve. A page's access is the narrowest of the Space and Confluence: a page with Confluence view restrictions cannot be mapped, so only the Space's Knowledge Managers see it and it is kept out of AI.

### Non-Functional
1. The view rule (requirement 2 and 3) is evaluated on every request from the database; no cached permission decides access.
2. A document deleted to the trash disappears from lists, search, the Chatbot and AI Solution Suggestion in the same request that deletes it.
3. Uniqueness rules (folder names, document titles) hold in the database: two requests sent at the same moment cannot break them.
4. Indexing runs outside the request, on the worker. An AI failure does not fail an upload; the document stays found by keyword.
5. A Workspace's Wiki lives only in that Workspace's database (GBR-37, ADR-0002).
6. Document text goes only to services on T-Solve's own servers: Ollama and docling-serve on the AI VPS (architecture, AI row).

### Interim limits
These are known limits of the code this module builds on. They are not defects of this module.

1. Original files are stored through `FileStorage` (platform, KAN-96). Until it is merged, wiki's tasks that store files wait for it.
2. The shipped app has one datasource until the tenant layer (KAN-98, KAN-99, platform Task 6) lands. Wiki's ITs use the test database and an in-memory `FileStorage` in wiki's test tree.
3. A real Keycloak sign-in cannot reach these screens until KAN-275 lands; the web app is verified with MSW and the backend with `identity-mock` and MockMvc tests.
4. The web app does not send the CSRF header yet (workspace interim limit 3); browser writes are verified with MSW.
5. A Knowledge Manager is assigned to a Space by identity (UC-05, UC-07, UC-09). Until that is built, tests write `space_manager` rows directly.

## User Stories

### STORY-001: Who can view what (view rule and retrieval ports)
- As the system, I want one view rule for Spaces and Wiki documents so that the Wiki, the Knowledge Chatbot and AI Solution Suggestion show each user only what they may read.
- Acceptance:
  - AC-001.1: WHEN the view rule is evaluated for a user and a Space, THE system SHALL grant View only if the user is Active, the Space is Active, its Department is Active, and one of these holds: the user is the Space's Knowledge Manager (a `space_manager` row and the role `KNOWLEDGE_MANAGER`); one of the user's Departments (AC-001.2) is the Space's Department; one of the user's Departments has a permission on the Space; the user has their own permission on the Space.
  - AC-001.2: WHEN the user's Departments are computed, THE system SHALL use every own Department of the user (identity ID21), plus, when the user has the role `TICKET_RESOLVER`, the Departments of the Projects in which the user is a `MEMBER`, counting only Active Departments.
  - AC-001.3: IF a user is Deactivated, THEN THE system SHALL apply none of that user's permissions and grant them no View.
  - AC-001.4: WHEN the view rule is evaluated for a user and a Wiki document, THE system SHALL grant it only if the document is Published, its Space and Department are Active, and the document is Company-wide or the user can view its Space.
  - AC-001.5: WHEN the Knowledge Chatbot calls `WikiSources.nearest(user, vector, minSimilarity, limit)`, THE system SHALL return, for each document the user can view whose best passage has a similarity of at least `minSimilarity`, one item with the document's id and title, the similarity of that best passage, and as text the best passage with up to two more of the document's nearest passages (taken nearest first while the chosen passages have at most 3,000 characters together; the best passage is always kept), in the order of the document with an empty line between them; the items SHALL be most similar first, at most `limit` items.
  - AC-001.6: WHEN the Knowledge Chatbot calls `WikiSources.unavailable(user, ids)`, THE system SHALL return exactly the given ids that the user cannot view, including unknown, deleted and permanently deleted documents.
  - AC-001.7: WHEN AI Solution Suggestion calls `WikiSourceRetrieval.nearest(vector, minSimilarity, limit)`, THE system SHALL return only Published Company-wide documents of Active Spaces of Active Departments, one best passage per document, most similar first, at most `limit` items.
  - AC-001.8: WHEN triage calls `WikiDocumentAccess.available(userId, ids)`, THE system SHALL return exactly the given ids that the user can view; an id that is not a UUID SHALL be left out.
  - AC-001.9: WHEN identity calls `ManagedSpaceLookup.findManagedSpaces(userId)`, THE system SHALL return the Active Spaces of Active Departments that the user manages, only when the user has the role `KNOWLEDGE_MANAGER`, sorted by name.
  - AC-001.10: WHEN identity calls `ViewableSpaceLookup.findViewableSpaces(userId)`, THE system SHALL return every Space the user can view by AC-001.1, sorted by name.
  - AC-001.11: WHILE a document is not yet indexed, or its indexing failed, THE system SHALL leave it out of AC-001.5 and AC-001.7 and keep it in every list and keyword search.
  - AC-001.12: WHEN the Knowledge Chatbot calls `WikiSources.nearestCompanyWide(vector, minSimilarity, limit)` for a question asked in Jira (chatbot STORY-012), THE system SHALL return only Published Company-wide documents of Active Spaces of Active Departments, each as one item built as in AC-001.5.
  - AC-001.13: WHEN knowledge-gap calls `GapWikiLinks.wikiPage(accountId, pageId)` for a Wiki document the Account can view under AC-001.8's rule, THE system SHALL return its title, and otherwise empty (knowledge-gap AC-005.1).

### STORY-002: Browse, search and read Wiki documents
- As an Employee, I want to browse the Spaces I can view, the Company-wide documents of every Department and a search box so that I find and read the right document.
- Acceptance:
  - AC-002.1: WHEN a signed-in user calls `GET /api/v1/wiki/spaces`, THE system SHALL answer 200 with the Spaces the user can view, sorted by name, each with `spaceId`, `name`, `departmentName` and `accessLevel` (`KNOWLEDGE_MANAGER` for the Space's Knowledge Manager, otherwise `VIEW`).
  - AC-002.2: WHEN a signed-in user calls `GET /api/v1/wiki/company-wide`, THE system SHALL answer 200 with every Published Company-wide document of every Active Space of an Active Department, sorted by Space name and then title.
  - AC-002.3: WHEN a user who can view a Space calls `GET /api/v1/wiki/spaces/{spaceId}/folders`, THE system SHALL answer 200 with all folders of the Space as a flat list of `folderId`, `parentId` (null at the top level), `name` and `level` (1 to 3), sorted by name.
  - AC-002.4: WHEN a user who can view a Space calls `GET /api/v1/wiki/spaces/{spaceId}/documents` with an optional `folderId`, THE system SHALL answer 200 with the Published documents directly in that folder, or at the top level when `folderId` is absent, sorted by title.
  - AC-002.5: IF a user who cannot view an Active Space calls an endpoint of AC-002.3 or AC-002.4 for it, THEN THE system SHALL answer 403 with code MSG08.
  - AC-002.6: IF a request names a Space that does not exist, is Hidden or belongs to a Deleted Department, or a `folderId` that is not a folder of that Space, THEN THE system SHALL answer 404 with code MSG04.
  - AC-002.7: WHEN a signed-in user calls `GET /api/v1/wiki/documents/search?q=` that is not blank and has at most 200 characters, THE system SHALL answer 200 with at most 50 documents the user can view that match the words of `q` in the title or text, or whose best passage has a similarity of at least the configured `tsolve.wiki.search.min-similarity`, ordered by keyword rank plus similarity, highest first.
  - AC-002.8: IF the AI module cannot embed the query, THEN THE system SHALL answer AC-002.7 from the keyword match alone.
  - AC-002.9: IF `q` is missing or blank, THEN THE system SHALL answer 400 with code MSG01 on field `q`; IF `q` is not blank and longer than 200 characters as received, THEN THE system SHALL answer 400 with code MSG02 and `max_length` 200 on field `q`.
  - AC-002.10: WHEN a list of AC-002.2, AC-002.4 or AC-002.7 returns a document, THE item SHALL hold `documentId`, `title`, `spaceId`, `spaceName`, `folderId`, `folderName` (null at the top level), `visibility` (`DEPARTMENT` or `COMPANY_WIDE`), `documentType` (AC-007.1), `owner` (full name) and `updatedAt`.
  - AC-002.11: WHEN a user who can view a document calls `GET /api/v1/wiki/documents/{documentId}`, THE system SHALL answer 200 with the fields of AC-002.10 plus `content` (the extracted text), `fileName`, `fileSize`, `canDelete` (true only for the Space's Knowledge Manager) and `inTrash` false.
  - AC-002.12: WHEN a user who can view a document calls `GET /api/v1/wiki/documents/{documentId}/file`, THE system SHALL answer 200 with the original file, its content type and `Content-Disposition: attachment` with the original file name.
  - AC-002.13: IF a document does not exist, was deleted permanently, or the user cannot view it, or it is in the trash and the caller is not the Space's Knowledge Manager calling AC-002.11 (AC-005.4), THEN THE endpoints of AC-002.11 and AC-002.12 SHALL answer 404 with code MSG110.
  - AC-002.14: WHEN the user opens 11.1 Wiki Home, THE web app SHALL show three panes side by side: a navigator with the entry "Company-wide", then the viewable Spaces with their access level and, under the selected Space, its folder tree; a list pane with the search box on top and the documents of the selected entry, each row with its Title, Type, Folder (or Space name when the row is not in the selected Space), Owner, Visibility and Updated; and a preview pane.
  - AC-002.15: WHERE the user can view no Space, THE web app SHALL show only the "Company-wide" entry in the navigator, the search box, the Company-wide documents and the preview pane.
  - AC-002.16: WHERE the document list of the selected entry or the search result is empty, THE web app SHALL show MSG04 in its place, and MSG04 in the preview pane.
  - AC-002.17: WHEN the user selects a Space or a folder in the navigator, THE web app SHALL keep them in the URL as `?space=` and `?folder=`, remove `?q=` and `?doc=`, and show the documents of that folder.
  - AC-002.18: IF the search box holds more than 200 characters, THEN THE web app SHALL show MSG02 below it and send no request.
  - AC-002.19: WHEN the user opens a document, THE web app SHALL show 11.2 Wiki Document with its header (title, Space, folder, visibility, Type, Owner, last update), its original file of AC-002.12 with its images and tables in place (a PDF in the browser's own PDF viewer, a DOCX rendered as pages) and a Download button.
  - AC-002.20: IF the document answers 404 MSG110, THEN THE web app SHALL show "This document is no longer available." in place of the document.
  - AC-002.21: WHERE the user is the Knowledge Manager of the selected Space, THE web app SHALL show the buttons "Upload documents", "New folder" and "Space Settings" on 11.1, and folder actions Rename, Move and Delete; for any other user it SHALL show none of them.
  - AC-002.22: WHILE the URL names no Space the user can view, THE web app SHALL mark "Company-wide" as the current navigator entry and list every Company-wide document of AC-002.2, in its order (Space name, then title), with the Space name on each row.
  - AC-002.23: WHEN the user submits a search, THE web app SHALL keep it in the URL as `?q=`, show "Search results for “<q>”" and the results of AC-002.7 in the list pane in place of the selected entry's documents, and a "Clear search" link that removes `?q=`.
  - AC-002.24: WHEN the user selects a document row, THE web app SHALL keep it in the URL as `?doc=` and show in the preview pane the document of AC-002.11: its title, visibility, Type, Space, Folder, Owner, Updated, File, Size, the first page of its original file of AC-002.12 scaled to the pane's width (a PDF in the browser's own PDF viewer opened at page 1, a DOCX rendered as its first page only), an "Open" button to 11.2 and a Download button; WHILE `?doc=` names no row of the list, the first row SHALL be previewed.
  - AC-002.25: IF the previewed document answers 404 MSG110, THEN THE web app SHALL show "This document is no longer available." in the preview pane.
  - AC-002.26: IF the original file of a document cannot be loaded or rendered, or the document is in the trash, THEN THE web app SHALL show its content of AC-002.11 as plain text on 11.2 in place of the file.
  - AC-002.27: IF the original file of the previewed document cannot be loaded or rendered, THEN THE web app SHALL show the first 420 characters of its content of AC-002.11 in the preview pane in place of the file.
  - AC-002.28: IF 20 downloads of AC-002.12 are already being sent by the server process, THEN THE system SHALL answer the next one 503 with code MSG06 and open no file.

### STORY-003: Manage the folders of a Space
- As a Knowledge Manager, I want to create, rename, move and delete folders of my Space so that documents are grouped clearly.
- Acceptance:
  - AC-003.1: WHEN the Space's Knowledge Manager calls `POST /api/v1/wiki/spaces/{spaceId}/folders` with an allowed `name` and an optional `parentId`, THE system SHALL create the folder under that parent, or at the top level, with the name stripped of leading and trailing whitespace, and answer 201 with the folder of AC-002.3.
  - AC-003.2: WHEN the Space's Knowledge Manager calls `PUT /api/v1/wiki/folders/{folderId}` with an allowed `name` and a `parentId` (null for the top level), THE system SHALL save the new name and parent, keep its sub-folders and documents inside it, and answer 200 with the folder.
  - AC-003.3: IF the name is missing, empty or only whitespace, THEN THE system SHALL answer 400 with code MSG01 on field `name`; IF it is longer than 100 characters, THEN THE system SHALL answer 400 with code MSG02 and `max_length` 100 on field `name`.
  - AC-003.4: IF the stripped name equals, ignoring letter case, the name of another folder with the same parent, THEN THE system SHALL answer 409 with code MSG85 on field `name`.
  - AC-003.5: IF the new folder, or the deepest folder of a moved sub-tree, would be deeper than level 3, THEN THE system SHALL answer 400 with code MSG86 on field `parentId`.
  - AC-003.6: IF the new parent is the folder itself or one of its sub-folders, THEN THE system SHALL answer 400 with code MSG86 on field `parentId`.
  - AC-003.7: IF the `folderId` is not a folder, or the `parentId` is not a folder of the same Space, THEN THE system SHALL answer 404 with code MSG04.
  - AC-003.8: WHEN the Space's Knowledge Manager calls `DELETE /api/v1/wiki/folders/{folderId}` for a folder with no sub-folder and no document, Published or in the trash, THE system SHALL delete it and answer 204.
  - AC-003.9: IF the folder holds sub-folders or documents, THEN THE system SHALL answer 409 with code MSG87 and `folder_count` and `document_count`, counting its direct sub-folders and its Published and trashed documents, and delete nothing.
  - AC-003.10: IF anyone other than the Space's Knowledge Manager calls an endpoint of this story, THEN THE system SHALL answer 403 with code MSG08 and change nothing.
  - AC-003.11: WHEN a folder is created, updated or deleted, THE system SHALL write one audit entry in the same transaction with action `FOLDER_CHANGE`, target type `WIKI_FOLDER`, target id the folder id, and details `operation` (`CREATE`, `UPDATE` or `DELETE`), `name`, `spaceId` and `parentId`.
  - AC-003.12: IF two requests at the same moment would give two folders of one parent the same name, THEN THE system SHALL save one and answer the other with 409 MSG85.
  - AC-003.13: WHEN the Knowledge Manager clicks "New folder", Rename or Move, THE web app SHALL open the Folder popup with the field Name (at most 100 characters) and a Parent folder tree selector that offers no folder at level 3, not the folder itself and none of its sub-folders.
  - AC-003.14: IF the Name is blank or longer than 100 characters when Save is clicked, THEN THE web app SHALL show MSG01 or MSG02 below it and send no request.
  - AC-003.15: WHEN the server answers 201 or 200, THE web app SHALL close the popup, show MSG05 and refresh the folder tree; IF it answers MSG85 or MSG86, THEN THE web app SHALL show that message in the popup and keep it open.
  - AC-003.16: WHEN the Knowledge Manager clicks Delete on a folder, THE web app SHALL ask for confirmation, and after the answer show MSG05 and refresh the tree, or show MSG87 with the counts.
  - AC-003.17: WHERE an audit entry has action `FOLDER_CHANGE`, THE Audit Log screen SHALL label that action "Folder change".

### STORY-004: Upload documents
- As a Knowledge Manager, I want to upload up to ten PDF or DOCX files at once into a folder of my Space so that company guides become Wiki documents and Chatbot sources.
- Acceptance:
  - AC-004.1: WHEN the Space's Knowledge Manager calls `POST /api/v1/wiki/spaces/{spaceId}/uploads/extract` with 1 to 10 PDF or DOCX files, THE system SHALL answer 200 with one row per file in the order sent: `fileName`, `title` (the file name without its extension, stripped, cut to 200 characters), `excerpt` (the first 300 characters of the text), `wordCount`, `result` (`READY` or `UNREADABLE`) and `documentType` (the suggestion of AC-007.2), and store nothing.
  - AC-004.2: IF a file has no readable text (an error while reading it, an encrypted file, or text that is only whitespace), THEN THE system SHALL give its row `result` `UNREADABLE`, an empty `excerpt` and `wordCount` 0.
  - AC-004.3: IF a request holds more than 10 files, THEN THE system SHALL answer 400 with code MSG88; IF it holds no file, THEN THE system SHALL answer 400 with code MSG01 on field `files`.
  - AC-004.4: IF a file's name does not end in `.pdf` or `.docx` (ignoring letter case), or its content does not start like a PDF or a DOCX (ZIP) file, THEN THE system SHALL answer 400 with code MSG89 and `file_name`, and store nothing.
  - AC-004.5: IF a file is larger than 10 MB, THEN THE system SHALL answer 413 with code MSG28 and store nothing.
  - AC-004.6: WHEN the Space's Knowledge Manager calls `POST /api/v1/wiki/spaces/{spaceId}/documents` with the files and a `metadata` part holding an optional `folderId` and, for each file in order, a `title`, a `visibility` and a `documentType`, THE system SHALL create one Published document per file with the stripped title, the visibility, the document type, the folder, the caller as Owner, the original file, its extracted text and `indexStatus` `PENDING`, and answer 201 with their `documentId` and `title`.
  - AC-004.7: IF a title is blank, THEN THE system SHALL answer 400 with code MSG01 on field `documents[i].title`; IF it is longer than 200 characters, THEN THE system SHALL answer 400 with code MSG02 and `max_length` 200 on that field.
  - AC-004.8: IF a title equals, ignoring letter case, the title of a Published document of the target folder or of another file of the same request, THEN THE system SHALL answer 409 with code MSG84 on field `documents[i].title`.
  - AC-004.9: IF a file of the publish request has no readable text, THEN THE system SHALL answer 400 with code MSG90 and `file_name`.
  - AC-004.10: IF the `metadata` part is missing or its number of rows differs from the number of files, THEN THE system SHALL answer 400 with code MSG01 on field `metadata`; IF a row has no `documentType`, THEN THE system SHALL answer 400 with code MSG01 on field `documents[i].documentType`, and IF it is not a type of AC-007.1, with code MSG06 on that field; the publish request SHALL also apply AC-004.3 to AC-004.5.
  - AC-004.11: IF any check of the publish request fails, or storing any file or row fails, THEN THE system SHALL create no document and leave no stored file from that request.
  - AC-004.12: WHEN documents are published, THE system SHALL write, in the same transaction, one audit entry per document with action `PUBLISH`, target type `WIKI_DOCUMENT`, target id the document id, and details `operation` `UPLOAD`, `title`, `spaceId`, `folderId`, `visibility` and `documentType`.
  - AC-004.13: WHEN a document is published or restored without an index, THE system SHALL enqueue one indexing job for it after the transaction commits.
  - AC-004.14: WHEN the indexing job runs for a Published document of type `OTHER`, or falls back by AC-007.8, THE system SHALL split its extracted text into pieces of at most 1,000 characters, cut at a paragraph break or whitespace where possible, start each passage with the prefix of AC-007.6, keep at most the first 200 passages left after AC-008.8, store each passage with its bge-m3 vector, and set `indexStatus` `INDEXED`.
  - AC-004.15: IF embedding fails, THEN THE indexing job SHALL keep no passage of that run, set `indexStatus` `FAILED`, and leave the document Published.
  - AC-004.16: IF the document is no longer Published when the job runs, THEN THE job SHALL change nothing.
  - AC-004.17: IF anyone other than the Space's Knowledge Manager calls an endpoint of this story, THEN THE system SHALL answer 403 with code MSG08 and store nothing.
  - AC-004.18: WHEN the Knowledge Manager clicks "Upload documents", THE web app SHALL open 11.3 Upload Documents with a Folder tree selector (the selected folder by default), a Visibility choice (Department by default) and a file area.
  - AC-004.19: IF more than 10 files are added in total, THEN THE web app SHALL show MSG88 and add none of the extra files; IF a file is not PDF or DOCX or is larger than 10 MB, THEN THE web app SHALL show MSG89 with its name and not add it.
  - AC-004.20: WHEN files are added, THE web app SHALL send them to the extract endpoint and show one row per file: File name, Visibility (editable), Title (editable), Type (editable, the suggested type of AC-004.1 selected), Extracted text, Words, and Result (Ready or MSG90), with a Remove button.
  - AC-004.21: WHILE a row is `UNREADABLE`, has a blank title or a title longer than 200 characters, or no row is left, THE web app SHALL disable Publish.
  - AC-004.22: WHEN Publish succeeds, THE web app SHALL show MSG95 with the count and return to 11.1 on the target folder; IF it answers MSG84, MSG01 or MSG02 on a row, THEN THE web app SHALL show the message on that row and keep every row.
  - AC-004.23: WHEN the user clicks Cancel, THE web app SHALL return to 11.1 and send no publish request.

### STORY-007: Document type and document-type-aware chunking
- As a Knowledge Manager, I want each document to get a document type and be cut into passages along the structure of that type, so that the Knowledge Chatbot and AI Solution Suggestion retrieve a whole clause, procedure or answer instead of a fixed-size piece.
- Acceptance:
  - AC-007.1: THE system SHALL know exactly these document types, with these labels on screen, in this order: `POLICY` Policy, `RUNBOOK` Runbook, `GUIDE` Guide, `FAQ` FAQ, `REFERENCE` Reference, `SPEC` Spec, `RECORD` Record, `ANNOUNCEMENT` Announcement, `FORM` Form, `OTHER` Other.
  - AC-007.2: WHEN the extract endpoint (AC-004.1) reads a `READY` file, THE system SHALL ask the chat LLM (`LlmClient.chat` with a JSON schema whose `documentType` is one of AC-007.1) for one type, sending the type definitions and rules of the classification prompt, the row's `title` and the first 4,000 characters of the extracted text, and SHALL ask for the files of one request one at a time, so one extract request holds at most one of the chat model's slots (`AI_MAX_CONCURRENT`).
  - AC-007.3: IF the row is `UNREADABLE`, or the LLM fails, answers outside the schema, or gives no answer within `tsolve.wiki.classify.timeout` (default 20 seconds, counted per file from the start of its call), THEN THE system SHALL suggest `OTHER` for that row and still answer 200; at the timeout THE system SHALL stop that LLM call, so its slot is free for the next file and for other AI callers. One extract request SHALL spend at most `tsolve.wiki.classify.total-timeout` (default 45 seconds, counted from the start of the request, file parsing included) on classification: a file's call stops at its own timeout or at that total, whichever comes first, and every row still waiting once the total runs out gets `OTHER` without an LLM call.
  - AC-007.4: WHEN the indexing job runs for a Published document whose type is not `OTHER`, THE system SHALL send its original file to docling-serve (`POST {DOCLING_BASE_URL}/v1/convert/file`, output Markdown) and cut the Markdown into units of its type: `POLICY` one unit per section under its deepest heading, and inside a section a new unit at each line that starts with `Điều <n>` or `Article <n>`, plain or in bold (`**…**` or `__…__`), but not at a list item that cites one; `RUNBOOK`, `GUIDE`, `SPEC` and `RECORD` one unit per section under its deepest heading; `FAQ` a new unit at each heading, at each line that starts with `Q:`, `Hỏi:` or `Câu hỏi`, and at each line that ends with `?` and follows a line that does not; `REFERENCE` one unit per row of a table, written as `<header>: <cell>` pairs separated by `; `, and one unit per section for the rest; `ANNOUNCEMENT` and `FORM` the whole document as one unit.
  - AC-007.5: WHEN a unit with its prefix is longer than 1,500 characters, THE system SHALL cut it into passages of at most 1,500 characters, each with the prefix, cutting between list items, else at a paragraph break, else at whitespace; a unit with no text besides headings SHALL give no passage.
  - AC-007.6: THE indexing job SHALL start every passage with the prefix `[<type in lower case>] <document title>`, followed by ` > <heading>` for each heading above the passage from the top level down, then a line break, and SHALL keep at most the first 200 passages of a document left after AC-008.8.
  - AC-007.7: WHEN the passages of AC-007.4 to AC-007.6 are made, THE job SHALL embed, store and index them as AC-004.14 does, and AC-004.15 and AC-004.16 SHALL apply.
  - AC-007.8: IF `DOCLING_BASE_URL` is not set, or docling-serve answers an error, gives no answer within `tsolve.wiki.docling.timeout` (default 120 seconds), or returns Markdown that is only whitespace, THEN THE indexing job SHALL log at WARN the document id and the cause's class name and index the document by AC-004.14.
  - AC-007.9: WHEN the changeset of this story applies to a database that holds documents, THE system SHALL give each of them the type `OTHER` and keep their passages and `indexStatus`.
  - AC-007.10: WHEN a document is retrieved by AC-001.5, AC-001.7, AC-001.12 or AC-002.7, THE system SHALL neither filter nor rank by its type.
  - AC-007.11: WHEN 11.3 shows the Type selector of a row, THE web app SHALL offer the labels of AC-007.1 in that order, with the suggested type of AC-004.1 selected until the Knowledge Manager changes it, and SHALL send the selected type in the publish request.

### STORY-008: Clean text before indexing
- As a Knowledge Manager, I want the text of a document cleaned of layout noise and Markdown syntax before it is stored and indexed, so that search, the Knowledge Chatbot and AI Solution Suggestion match on the document's words and not on page numbers, running headers or formatting marks.
- Acceptance:
  - AC-008.1: WHEN the system extracts the text of a PDF or DOCX file (AC-004.1, AC-004.6), THE system SHALL clean it by AC-008.2 to AC-008.4 and use only the cleaned text as the document's extracted text: for the `excerpt` and `wordCount` of AC-004.1, the `UNREADABLE` check of AC-004.2 and AC-004.9, the classification of AC-007.2, the stored text of AC-004.6, keyword search (AC-002.7) and the splitter of AC-004.14.
  - AC-008.2: THE cleaning SHALL normalize the text to Unicode NFC; remove U+0000 and every other control character except line feed and tab, the zero-width characters U+200B to U+200D, U+2060 and U+FEFF, and the soft hyphen U+00AD; turn CR LF and a lone CR into a line feed, and a tab or a no-break space (U+00A0) into a space; collapse each run of spaces into one, except the spaces that indent the start of a line; strip the spaces at the end of each line; and collapse three or more consecutive line breaks into two.
  - AC-008.3: THE cleaning SHALL join a word split across two lines by a hyphen (a letter, `-`, a line break, then a lower-case letter) into one word without the hyphen and the line break, and SHALL remove every table-of-contents line: a line that ends with a run of at least four `.`, two `…` or four `·` (spaces allowed between them) followed by a number.
  - AC-008.4: WHEN the file is a PDF of at least three pages, THE cleaning SHALL remove, on each page, every line among its first two and last two non-blank lines that either consists only of a page number, optionally with `Page` or `Trang` (any letter case) before it, `-` around it, or `/ <n>` or `of <n>` after it, or equals, after each run of digits is replaced by one placeholder and letter case is ignored, a line among the first two or last two non-blank lines of at least half of the pages; WHEN the file is a DOCX, THE system SHALL extract the text of the document body only, without its page headers and footers.
  - AC-008.5: WHEN the indexing job gets Markdown from docling-serve (AC-007.4), THE job SHALL clean it by AC-008.2 and AC-008.3 before cutting it into units.
  - AC-008.6: WHEN a unit of a type other than `REFERENCE` holds a Markdown table, THE indexing job SHALL write each of its rows on its own line as the `<header>: <cell>` pairs of AC-007.4 and drop the table's separator row.
  - AC-008.7: WHEN a passage is made from docling Markdown, THE indexing job SHALL remove Markdown syntax from its body and from the heading names in its prefix, but not from the document title: `**x**`, `__x__`, `*x*`, `_x_` and `~~x~~` become `x`, and an `_` inside a word stays, as does a `*` that follows a letter, a digit, `/` or an `_` inside a word (`2*3*4`, `/var/log/*.gz`, `app_*.gz`); `` `x` `` becomes `x`; a link `[text](url)` becomes `text`; an image `![alt](url)` and an HTML comment `<!-- … -->` are removed; `<br>` (with or without `/`) becomes a space; the opening and closing lines of a fenced code block are removed and the code between them kept; the `>` that starts a quoted line, the `#` marks of a heading line kept in an `ANNOUNCEMENT` or `FORM` unit, and every line made only of three or more `-`, `*` or `_` are removed; a backslash before an ASCII punctuation character is removed; `&amp;`, `&lt;`, `&gt;`, `&quot;`, `&#39;` and `&nbsp;` become `&`, `<`, `>`, `"`, `'` and a space; list markers (`-`, `*`, `+`, `<n>.`, `<n>)`) stay.
  - AC-008.8: WHEN the passages of a document are made (AC-004.14, AC-007.4 to AC-007.6), THE indexing job SHALL drop each passage whose text after its prefix has fewer than 10 letters or digits, and each passage whose text after its prefix equals that of an earlier passage of the same document when letter case and whitespace are ignored, before it keeps the first 200.
  - AC-008.9: IF no passage is left after AC-008.8 from the Markdown of docling-serve, THEN THE indexing job SHALL log and fall back as AC-007.8 does; IF no passage is left from the plain splitter of AC-004.14, THEN THE job SHALL remove the document's earlier passages, store none, and set `indexStatus` `INDEXED`.
  - AC-008.10: WHEN this story ships, THE system SHALL leave the extracted text, passages and `indexStatus` of every existing document unchanged; a document is cleaned by AC-008.5 to AC-008.9 only when it is indexed again (AC-004.13).

### STORY-009: Confluence-linked read-only Space (Issue Assist redesign)
- As a Knowledge Manager, I want a Wiki Space linked to a Confluence space to receive its pages, read-only, with a "Confluence" label and a link to the original, so that existing knowledge is usable without copying it by hand and edits stay in Confluence.
- Sources: brief stories 79–82, ADR-0005, glossary "Knowledge source"; decisions C0–C9 in `artifacts/04-plans/wiki/confluence-source-decisions.md`.
- Acceptance:
  - AC-009.1: THE system SHALL read Confluence only with the Confluence account stored on the link (an Atlassian account email and its Confluence API token, entered by the Knowledge Manager, AC-009.2 and AC-009.22), as HTTP Basic authentication on `https://{site}/wiki/rest/api`, where `{site}` is the Atlassian site the Workspace is bound to (`JiraServiceAccount.current()`), only with GET requests (ADR-0005); THE system SHALL store the API token encrypted with the Workspace's key (`TokenCipher`), and SHALL never log it or return it in any answer.
  - AC-009.2: WHEN the Space's Knowledge Manager calls `PUT /api/v1/wiki/spaces/{spaceId}/confluence-link` with `spaceKey`, `email` and `apiToken` such that this account can read that Confluence space, THE system SHALL store the link (space key, email, encrypted token, the caller, now), queue a first synchronisation (AC-009.5) and answer 200 with the link of AC-009.13.
  - AC-009.3: IF `spaceKey`, `email` or `apiToken` is blank, THEN THE system SHALL answer 400 with MSG01 on that field; IF `spaceKey` or `email` is longer than 255 characters, or `apiToken` longer than 1,000, THEN THE system SHALL answer 400 with MSG02 and that `max_length`; IF the Workspace is bound to no Atlassian site, Confluence does not answer, rejects the email and token (401 or 403), or the account cannot read that space, THEN THE system SHALL answer 502 with MSG50 and store no link; IF the Space is already linked, or another Space of the Workspace is linked to that Confluence space, THEN THE system SHALL answer 409 with MSG06 and change nothing.
  - AC-009.4: IF the Space holds a folder or a document, Published or in the trash, when the link is requested, THEN THE system SHALL answer 409 with MSG06 and store no link; only an empty Space can be linked.
  - AC-009.5: WHILE a Space is linked and Active and its Department is Active, THE worker SHALL synchronise it every `WIKI_CONFLUENCE_SYNC_INTERVAL` minutes (default 60; a whole number of at least 15, otherwise the application fails to start naming the variable), with at most one run per Space at a time; WHEN the Space's Knowledge Manager calls `POST /api/v1/wiki/spaces/{spaceId}/confluence-sync` ("Sync now"), THE system SHALL queue one synchronisation of that Space and answer 202.
  - AC-009.6: IF a synchronisation of that Space is already queued or running, THEN `POST …/confluence-sync` SHALL answer 202 and queue no second one; IF the Space is not linked, THEN it SHALL answer 404 with MSG04.
  - AC-009.7: WHEN a synchronisation reads a page of the linked Confluence space that is not stored yet, THE system SHALL store it as a Published Wiki document of the Space at the top level (no folder), with visibility `DEPARTMENT`, document type `OTHER`, no Owner, its Confluence page id, its title cut to 200 characters, the URL of the original page, its last-modified time and its author's display name at the source, and as extracted text its body converted from the Confluence storage format to plain text (each heading, paragraph and list item on its own line, each table row as the `<header>: <cell>` pairs of AC-007.4) and cleaned by AC-008.2 and AC-008.3; THE document SHALL then be indexed by AC-004.13 and AC-004.14.
  - AC-009.8: WHEN a synchronisation reads a page already stored, THE system SHALL update its title, text, URL, last-modified time and author and index it again only if its last-modified time at the source changed; THE system SHALL never store a second document for the same Confluence page id in a Space.
  - AC-009.9: WHEN a synchronisation no longer finds a stored page in the linked Confluence space (deleted, moved out, or no longer readable with the token), THE system SHALL mark the document `notAtSource`, keep it readable and listed, and leave it out of `WikiSources`, `WikiSourceRetrieval` and `WikiDocumentAccess.available` (AC-001.5 to AC-001.8, AC-001.12); WHEN the page is found again, THE system SHALL remove the mark and update it by AC-009.8.
  - AC-009.10: WHEN a synchronisation reads a page, THE system SHALL read its view restrictions and those of its ancestor pages, and SHALL mark the document `accessUnmapped` exactly WHILE any of them restricts viewing to named users or groups. (decision C2: proposal (a), brief story 80; C2b: space permissions are not mapped, AC-009.20.)
  - AC-009.11: WHEN the view rule (AC-001.4) is evaluated for a document marked `accessUnmapped`, THE system SHALL grant View only to the Space's Knowledge Managers; THE document SHALL never be indexed (its passages are removed when it gets the mark) and SHALL be left out of `WikiSources`, `WikiSourceRetrieval` and `WikiDocumentAccess.available`.
  - AC-009.12: IF a request would change a linked Space or one of its documents — create, rename, move or delete a folder (STORY-003), upload or publish (STORY-004), delete, restore or permanently delete a document (STORY-005) — THEN THE system SHALL answer 409 with MSG06 and change nothing; reading, View permissions (STORY-006) and the endpoints of this story stay allowed.
  - AC-009.13: WHEN the Space's Knowledge Manager calls `GET /api/v1/wiki/spaces/{spaceId}/settings`, THE answer SHALL also hold `confluence`: null when the Space is not linked, otherwise the `WikiConfluenceLink` with the space key, the email of the Confluence account (never the token), when and by whom it was linked, the time and result (`SUCCEEDED` or `FAILED`) of the last finished synchronisation, and for a failure its error code only.
  - AC-009.14: IF a synchronisation fails (no Jira access, Confluence unreachable, the token refused, a page that cannot be read), THEN THE system SHALL keep every stored document as it was before that run, record the failure of AC-009.13, log at WARN only the Space id, the Confluence space key, the HTTP status and the error class (no page content), and try again at the next interval.
  - AC-009.15: WHEN the Space's Knowledge Manager calls `DELETE /api/v1/wiki/spaces/{spaceId}/confluence-link`, THE system SHALL, in one transaction, remove the link and permanently delete every document of the Space with their passages (no trash), and answer 204; a synchronisation of that Space running at that moment SHALL store nothing; IF the Space is not linked, THEN THE system SHALL answer 404 with MSG04.
  - AC-009.16: WHEN a link is created or removed, and WHEN a synchronisation ends that created, updated or marked at least one document, THE system SHALL write one audit entry with action `KNOWLEDGE_SOURCE_CHANGE`, target type `WIKI_SPACE`, target id the Space id, and details `operation` (`LINK`, `UNLINK`, `SYNC` or `CREDENTIAL`), `source` `CONFLUENCE`, the Confluence space key and, for `SYNC`, the counts `created`, `updated`, `notAtSource` and `accessUnmapped`; no page content. The actor of a `LINK`, `UNLINK` or `CREDENTIAL` entry SHALL be the Knowledge Manager who called; the actor of a `SYNC` entry SHALL be the system, written as no user and the actor name `T-Solve`, for a recurring run and for "Sync now" alike.
  - AC-009.17: IF a user who is not a Knowledge Manager of the Space calls an endpoint of AC-009.2, AC-009.5, AC-009.15 or AC-009.22, THEN THE system SHALL answer 403 with MSG08 and change nothing.
  - AC-009.18: WHEN a list of AC-002.10 or the detail of AC-002.11 returns a document, THE item SHALL also hold `source` (`UPLOAD` or `CONFLUENCE`), `sourceUrl` (null for an upload) and `notAtSource` (always false for an upload); for a Confluence document `owner` SHALL be its author's display name at the source, `fileName` and `fileSize` null and `canDelete` false; and `GET …/documents/{documentId}/file` SHALL answer 404 with MSG110 for it.
  - AC-009.19: WHEN the web app shows a Confluence document in the list or preview of 11.1 or on 11.2, THE web app SHALL show a "Confluence" tag, an "Open in Confluence" link to `sourceUrl` in a new tab, its text of AC-002.11 in place of the original file, no Download button, and, WHILE `notAtSource`, a warning tag "No longer at the source".
  - AC-009.20: WHILE 11.1 or 11.5 shows a linked Space, THE web app SHALL hide "Upload documents", "New folder" and every folder or document action that changes it, and SHALL show in 11.5 the link of AC-009.13 with "Sync now", "Replace API token" (email and a masked API token field, AC-009.22) and "Unlink"; Unlink SHALL first ask for confirmation with `MSG_NEW_WIKI_1` "Unlink <Space name> from Confluence? Every page of this Space is removed from T-Solve." (parameter `space_name`) (provisional until System_Messages numbers it); WHERE the Space is not linked and holds nothing (no folder, no top-level document and an empty trash, as 11.5 reads them), 11.5 SHALL offer "Link to Confluence" with a space key field, an email field, a masked API token field, a link to Atlassian's "Manage API tokens" page, and the note "Everyone who can view this Space will read the pages that have no restrictions in Confluence."; IF a request is rejected, THEN THE web app SHALL show its message (MSG50 with `tracker_name` "Confluence" and the answered `error_message`).
  - AC-009.21: WHERE an audit entry has action `KNOWLEDGE_SOURCE_CHANGE`, THE Audit Log screen SHALL label that action "Knowledge source change".
  - AC-009.22: WHEN the Space's Knowledge Manager calls `PUT /api/v1/wiki/spaces/{spaceId}/confluence-link/credential` with `email` and `apiToken` such that this account can read the linked Confluence space, THE system SHALL replace the stored email and token, write one audit entry of AC-009.16 with `operation` `CREDENTIAL` (no token), and answer 200 with the link of AC-009.13; IF a field is blank or too long, or Confluence rejects the account as in AC-009.3, THEN THE system SHALL answer as AC-009.3 does and keep the stored email and token; IF the Space is not linked, THEN it SHALL answer 404 with MSG04.

### STORY-005: Delete, trash, restore and permanently delete
- As a Knowledge Manager, I want to move wrong documents to the trash and then restore them or remove them for good so that mistakes can be undone and outdated content goes away.
- Acceptance:
  - AC-005.1: WHEN the Space's Knowledge Manager calls `DELETE /api/v1/wiki/documents/{documentId}` for a Published document, THE system SHALL set its status `DELETED` with `deletedBy` the caller and `deletedAt` now, and answer 204.
  - AC-005.2: WHEN a document is in the trash, THE system SHALL leave it out of every endpoint of STORY-002, except the Knowledge Manager's read of AC-005.4, and every port of STORY-001 from that request on.
  - AC-005.3: WHEN the Space's Knowledge Manager calls `GET /api/v1/wiki/spaces/{spaceId}/trash`, THE system SHALL answer 200 with the documents in its trash, newest `deletedAt` first, each with `documentId`, `title`, `folderName`, `owner`, `deletedBy` (full name) and `deletedAt`.
  - AC-005.4: WHEN the Space's Knowledge Manager calls `GET /api/v1/wiki/documents/{documentId}` for a document in the trash of their Space, THE system SHALL answer 200 with the document read-only, `canDelete` false and `inTrash` true.
  - AC-005.5: WHEN the Space's Knowledge Manager calls `POST /api/v1/wiki/documents/{documentId}/restore` for a document in the trash, THE system SHALL set it Published in its folder, clear `deletedBy` and `deletedAt`, and answer 200 with `title` and `renamed`.
  - AC-005.6: IF the restored title is already used, ignoring letter case, by a Published document of the folder, THEN THE system SHALL append " (restored)", or " (restored 2)", " (restored 3)" and so on until the title is free, shorten the original title so that the result has at most 200 characters, and answer `renamed` true.
  - AC-005.7: WHEN a restored document has `indexStatus` other than `INDEXED`, THE system SHALL enqueue its indexing job (AC-004.13); an indexed document SHALL be found again by meaning at once.
  - AC-005.8: WHEN the Space's Knowledge Manager calls `DELETE /api/v1/wiki/documents/{documentId}/permanent` for a document in the trash, THE system SHALL delete the document and its passages, delete its original file from storage after the commit, and answer 204.
  - AC-005.9: IF the document of AC-005.1 is not Published, or the document of AC-005.5 or AC-005.8 is not in the trash, THEN THE system SHALL answer 404 with code MSG110 and change nothing.
  - AC-005.10: IF anyone other than the Space's Knowledge Manager calls an endpoint of this story, THEN THE system SHALL answer 403 with code MSG08 for a document they can view, otherwise 404 with code MSG110, and change nothing.
  - AC-005.11: WHEN a document is moved to the trash, restored or permanently deleted, THE system SHALL write one audit entry in the same transaction with target type `WIKI_DOCUMENT`, target id the document id, action `DELETE` with `operation` `TRASH` or `PERMANENT`, or action `PUBLISH` with `operation` `RESTORE`, and details `title` and `spaceId`.
  - AC-005.12: IF deleting the original file from storage fails after a permanent delete, THEN THE system SHALL keep the delete, log the file key at WARN and answer 204.
  - AC-005.18: WHERE the document on 11.2 has `inTrash` true, THE web app SHALL show the status tag "In trash" next to the title and SHALL show neither Download nor Delete.
  - AC-005.17: IF the free title chosen by AC-005.6 is taken by another request (an upload or a restore) before the restore commits, THEN THE system SHALL answer 409 with code MSG84 and leave the document in the trash.
  - AC-005.13: WHEN the Knowledge Manager clicks Delete on 11.2, THE web app SHALL ask MSG100 with the title; on confirm it SHALL show MSG101 and return to 11.1.
  - AC-005.14: WHEN the Knowledge Manager opens the Trash tab of 11.5, THE web app SHALL show the trash table (Title, Folder, Owner, Deleted by, Deleted on) with Restore and "Delete permanently" on each row, or MSG04 when it is empty.
  - AC-005.15: WHEN Restore succeeds, THE web app SHALL show MSG102, and also MSG84 as information when `renamed` is true, and refresh the trash.
  - AC-005.16: WHEN the Knowledge Manager clicks "Delete permanently", THE web app SHALL ask MSG103 with the title; on confirm it SHALL show MSG05 and refresh the trash.

### STORY-006: Space permissions
- As a Knowledge Manager, I want to see, grant and revoke View on my Space for Departments and users so that only the right people read its Department documents.
- Acceptance:
  - AC-006.1: WHEN the Space's Knowledge Manager calls `GET /api/v1/wiki/spaces/{spaceId}/settings`, THE system SHALL answer 200 with the Space `name`, `departmentName`, the Knowledge Manager's full name, the own Department (always first, `locked` true), the Department permissions (`permissionId`, `departmentId`, `name`, `grantedBy`, `grantedAt`) sorted by name, and the user permissions (`permissionId`, `userId`, `fullName`, `email`, `homeDepartments`, `active`, `grantedBy`, `grantedAt`) sorted by full name.
  - AC-006.2: WHEN the Space's Knowledge Manager calls `GET /api/v1/wiki/spaces/{spaceId}/permission-candidates`, THE system SHALL answer 200 with the Active Departments other than the own Department and the Active users that have no permission on the Space yet, each sorted by name.
  - AC-006.3: WHEN the Space's Knowledge Manager calls `POST /api/v1/wiki/spaces/{spaceId}/permissions` with `departmentIds` and `userIds`, THE system SHALL store one permission per id with the caller as `grantedBy` and now as `grantedAt`, skip ids that already have a permission, and answer 201.
  - AC-006.4: IF both lists are empty, THEN THE system SHALL answer 400 with code MSG01 on field `grantees`.
  - AC-006.5: IF an id is unknown, not Active, or is the own Department, THEN THE system SHALL answer 404 with code MSG04 and store no permission from that request.
  - AC-006.6: WHEN the Space's Knowledge Manager calls `DELETE /api/v1/wiki/permissions/{permissionId}` for a permission of their Space, THE system SHALL delete it and answer 204; a user who still has View through a Department keeps it.
  - AC-006.7: IF the permission does not exist or belongs to another Space, THEN THE system SHALL answer 404 with code MSG04.
  - AC-006.8: IF anyone other than the Space's Knowledge Manager calls an endpoint of this story, THEN THE system SHALL answer 403 with code MSG08 and change nothing.
  - AC-006.9: WHEN a permission is granted or revoked, THE system SHALL write one audit entry per permission in the same transaction with action `PERMISSION_CHANGE`, target type `WIKI_SPACE`, target id the Space id, and details `operation` (`GRANT` or `REVOKE`), `granteeType` (`DEPARTMENT` or `USER`) and `granteeId`.
  - AC-006.10: WHEN a permission is granted or revoked, THE view rule of AC-001.1 SHALL reflect it from the next request on.
  - AC-006.11: WHEN the Knowledge Manager opens 11.5 Space Settings, THE web app SHALL show the Space header (name, Department, and the full names of the Space's Active Knowledge Managers in name order, separated by commas, or "—" when it has none) and the Permissions tab with a Departments table (Department, Granted by, Date, Remove) whose first row is the own Department without Remove and with the MSG107 tooltip, and a Users table (Full name, Email, Departments (all names, separated by commas), Granted by, Date, Remove) with deactivated users greyed out, or MSG04 when it has no row.
  - AC-006.12: WHEN the Knowledge Manager clicks "Grant access", THE web app SHALL show a selector of the candidates of AC-006.2, or MSG04 when there is none, and after Save show MSG05 and refresh the tables.
  - AC-006.13: WHEN the Knowledge Manager clicks Remove, THE web app SHALL ask MSG106 with the grantee and Space name; on confirm it SHALL show MSG05 and refresh the tables.
  - AC-006.14: IF a user who is not the Knowledge Manager of the Space opens 11.5, THEN THE web app SHALL show the no-permission page with MSG08.

## Out of Scope
- Editing a document's text, title, visibility or folder after upload; there is no use case for it.
- Moving a document between folders; UC-42 moves whole folders.
- Automatic purge of the trash (GBR-34: none in the MVP).
- Assigning or handing over the Knowledge Manager of a Space (identity UC-05, UC-07, UC-09) and creating, renaming, hiding or restoring Spaces with their Department (workspace).
- File types other than PDF and DOCX (CR-09); text from images (OCR).
- The `GET /api/v1/me/spaces` endpoint itself (identity AC-003.4); wiki provides only its lookup (AC-001.10).
- Signed download URLs (platform Task 17); downloads stream through the backend (W19).
- Changing a document's type after it is published (it would need a re-index); filtering or ranking retrieval by type (AC-007.10); a count of `OTHER` documents to review the type list (the user's rule: more than about 10% `OTHER`).
- Converting text in legacy Vietnamese encodings (TCVN3, VNI) to Unicode; joining the lines of a PDF paragraph broken by the layout (only a word split by a hyphen is joined, AC-008.3).
- Cleaning the text and passages of documents published before STORY-008 until they are indexed again (AC-008.10); a re-index sweep.
- Writing pages, comments or permissions back to Confluence (ADR-0005); Notion and other knowledge sources (brief, out of scope).
- Confluence attachments, comments, inline images and page history; only the current body of each page is read.
- Linking one Space to several Confluence spaces, or one Confluence space to several Spaces (AC-009.3); linking a Space that holds documents (AC-009.4).
- Mapping Confluence space permissions or page restrictions to Departments and users (AC-009.10); the Confluence page tree as folders (AC-009.7); typed chunking and an AI document type for Confluence pages (AC-009.7).
- Alerts when a Space keeps failing to synchronise — `platform` / `platform-console` (brief story 91).

## Interface Contracts

### Exposed by this module

REST, tag `wiki`, added to `frontend/openapi/tsolve-api.yaml` before the code. All ids are UUIDs. Errors are `application/problem+json` with `code`, `params` and, for a field error, `fieldErrors`.

| Method and path | operationId | Who | Answer |
|-----------------|-------------|-----|--------|
| `GET /api/v1/wiki/spaces` | `listWikiSpaces` | signed in | 200 `WikiSpace[]` |
| `GET /api/v1/wiki/company-wide` | `listCompanyWideDocuments` | signed in | 200 `WikiDocumentSummary[]` |
| `GET /api/v1/wiki/spaces/{spaceId}/folders` | `listWikiFolders` | viewer | 200 `WikiFolder[]` |
| `GET /api/v1/wiki/spaces/{spaceId}/documents?folderId=` | `listWikiDocuments` | viewer | 200 `WikiDocumentSummary[]` |
| `GET /api/v1/wiki/documents/search?q=` | `searchWikiDocuments` | signed in | 200 `WikiDocumentSummary[]` |
| `GET /api/v1/wiki/documents/{documentId}` | `getWikiDocument` | viewer, or Knowledge Manager for the trash | 200 `WikiDocumentDetail` |
| `GET /api/v1/wiki/documents/{documentId}/file` | `downloadWikiDocumentFile` | viewer | 200 binary |
| `POST /api/v1/wiki/spaces/{spaceId}/folders` | `createWikiFolder` | Knowledge Manager | 201 `WikiFolder` |
| `PUT /api/v1/wiki/folders/{folderId}` | `updateWikiFolder` | Knowledge Manager | 200 `WikiFolder` |
| `DELETE /api/v1/wiki/folders/{folderId}` | `deleteWikiFolder` | Knowledge Manager | 204 |
| `POST /api/v1/wiki/spaces/{spaceId}/uploads/extract` | `extractWikiUploads` | Knowledge Manager | 200 `WikiUploadPreview[]` |
| `POST /api/v1/wiki/spaces/{spaceId}/documents` | `publishWikiDocuments` | Knowledge Manager | 201 `WikiDocumentRef[]` |
| `DELETE /api/v1/wiki/documents/{documentId}` | `trashWikiDocument` | Knowledge Manager | 204 |
| `GET /api/v1/wiki/spaces/{spaceId}/trash` | `listWikiTrash` | Knowledge Manager | 200 `WikiTrashItem[]` |
| `POST /api/v1/wiki/documents/{documentId}/restore` | `restoreWikiDocument` | Knowledge Manager | 200 `WikiRestoreResult` |
| `DELETE /api/v1/wiki/documents/{documentId}/permanent` | `deleteWikiDocumentPermanently` | Knowledge Manager | 204 |
| `GET /api/v1/wiki/spaces/{spaceId}/settings` | `getWikiSpaceSettings` | Knowledge Manager | 200 `WikiSpaceSettings` |
| `GET /api/v1/wiki/spaces/{spaceId}/permission-candidates` | `listWikiPermissionCandidates` | Knowledge Manager | 200 `WikiPermissionCandidates` |
| `POST /api/v1/wiki/spaces/{spaceId}/permissions` | `grantWikiPermissions` | Knowledge Manager | 201 |
| `DELETE /api/v1/wiki/permissions/{permissionId}` | `revokeWikiPermission` | Knowledge Manager | 204 |

Schemas:

| Schema | Fields |
|--------|--------|
| `WikiSpace` | `spaceId`, `name`, `departmentName`, `accessLevel` (`VIEW`, `KNOWLEDGE_MANAGER`) |
| `WikiFolder` | `folderId`, `parentId` (nullable), `name`, `level` |
| `WikiDocumentSummary` | `documentId`, `title`, `spaceId`, `spaceName`, `folderId` (nullable), `folderName` (nullable), `visibility` (`DEPARTMENT`, `COMPANY_WIDE`), `documentType` (`WikiDocumentType`), `owner`, `updatedAt` |
| `WikiDocumentDetail` | `WikiDocumentSummary` fields plus `content`, `fileName`, `fileSize`, `canDelete`, `inTrash` |
| `WikiUploadPreview` | `fileName`, `title`, `excerpt`, `wordCount`, `result` (`READY`, `UNREADABLE`), `documentType` (`WikiDocumentType`, the suggestion) |
| `WikiDocumentType` (enum) | `POLICY`, `RUNBOOK`, `GUIDE`, `FAQ`, `REFERENCE`, `SPEC`, `RECORD`, `ANNOUNCEMENT`, `FORM`, `OTHER` |
| `WikiPublishMetadata` (multipart part `metadata`, JSON) | `folderId` (nullable), `documents`: array of `{ title, visibility, documentType }` in file order |
| `WikiDocumentRef` | `documentId`, `title` |
| `WikiTrashItem` | `documentId`, `title`, `folderName` (nullable), `owner`, `deletedBy`, `deletedAt` |
| `WikiRestoreResult` | `title`, `renamed` |
| `WikiSpaceSettings` | `spaceId`, `name`, `departmentName`, `knowledgeManagers` (full names of the Space's Active Knowledge Managers, ordered by name ignoring case; empty when none), `ownDepartment` `{ departmentId, name, locked: true }`, `departments`: `{ permissionId, departmentId, name, grantedBy, grantedAt }[]`, `users`: `{ permissionId, userId, fullName, email, homeDepartments: string[], active, grantedBy, grantedAt }[]` |
| `WikiPermissionCandidates` | `departments`: `{ departmentId, name }[]`, `users`: `{ userId, fullName, email, homeDepartments: string[] }[]` |
| `GrantWikiPermissionsRequest` | `departmentIds`, `userIds` |
| `CreateWikiFolderRequest` | `name`, `parentId` (nullable) |
| `UpdateWikiFolderRequest` | `name`, `parentId` (nullable) |

Error table:

| Status | `code` | `params` | When |
|--------|--------|----------|------|
| 400 | MSG01 | `{field_name}` | Required field blank (`name`, `q`, `files`, `metadata`, `grantees`, `documents[i].title`, `documents[i].documentType`) |
| 400 | MSG06 | `{}` | `documents[i].documentType` is not a `WikiDocumentType` |
| 400 | MSG02 | `{field_name, max_length}` | Over 100 (folder name) or 200 (title, `q`) characters |
| 400 | MSG86 | `{}` | Folder too deep, or moved inside itself |
| 400 | MSG88 | `{}` | More than 10 files |
| 400 | MSG89 | `{file_name}` | Not PDF or DOCX |
| 400 | MSG90 | `{file_name}` | No readable text at publish |
| 401 | MSG07 | `{}` | Not signed in |
| 403 | MSG08 | `{}` | Not a viewer of the Space, or not its Knowledge Manager |
| 404 | MSG04 | `{}` | Unknown, Hidden or Deleted-Department Space; unknown folder, permission or grantee |
| 404 | MSG110 | `{}` | Document unknown, not visible, or not in the state the action needs |
| 409 | MSG84 | `{}` | Title used in the folder or the request |
| 409 | MSG85 | `{}` | Folder name used under the parent |
| 409 | MSG87 | `{folder_count, document_count}` | Folder not empty |
| 413 | MSG28 | `{}` | File larger than 10 MB |

`AuditAction` gains `FOLDER_CHANGE`.

Confluence link (STORY-009, Change 2026-12-06):

| Method and path | operationId | Who | Answer |
|-----------------|-------------|-----|--------|
| `PUT /api/v1/wiki/spaces/{spaceId}/confluence-link` `{ spaceKey, email, apiToken }` | `linkWikiSpaceToConfluence` | Knowledge Manager | 200 `WikiConfluenceLink` |
| `DELETE /api/v1/wiki/spaces/{spaceId}/confluence-link` | `unlinkWikiSpaceFromConfluence` | Knowledge Manager | 204 |
| `POST /api/v1/wiki/spaces/{spaceId}/confluence-sync` | `syncWikiSpaceFromConfluence` | Knowledge Manager | 202 |
| `PUT /api/v1/wiki/spaces/{spaceId}/confluence-link/credential` `{ email, apiToken }` | `replaceWikiConfluenceCredential` | Knowledge Manager | 200 `WikiConfluenceLink` |

`WikiConfluenceLink`: `spaceKey`, `email`, `linkedAt`, `linkedBy` (full name), `lastSyncAt` (nullable), `lastSyncResult` (`SUCCEEDED`, `FAILED`, nullable), `lastSyncErrorCode` (nullable). `WikiSpaceSettings` gains `confluence` (`WikiConfluenceLink`, nullable). `WikiDocumentSummary` and `WikiDocumentDetail` gain `source` (`UPLOAD`, `CONFLUENCE`), `sourceUrl` (nullable) and `notAtSource`; `WikiDocumentDetail.fileName` and `fileSize` become nullable. New rejections: 409 MSG06 (linked Space is read-only; Space not empty; already linked) · 502 MSG50 (no Atlassian site bound, Confluence unreachable, the email and API token rejected, or the space cannot be read).

`AuditAction` gains `KNOWLEDGE_SOURCE_CHANGE`. Database: a new changeset adds the link table (Space, space key, account email, API token encrypted by `TokenCipher`, linked by and at, last synchronisation time, result and error code) and, on `wiki_document`, `source`, `source_page_id`, `source_url`, `source_modified_at`, `source_author`, `not_at_source`, `access_unmapped`; `owner` and the file columns become nullable for a Confluence document; existing rows get `source` `UPLOAD`.

Java ports implemented by wiki (their callers declared them):
- `vn.tsolve.chatbot.source.service.WikiSources` (AC-001.5, AC-001.6); `NoWikiSources` is deleted.
- `vn.tsolve.triage.service.WikiSourceRetrieval` (AC-001.7), once triage's KAN-47 is merged.
- `vn.tsolve.triage.service.WikiDocumentAccess` (AC-001.8); `NoWikiDocumentAccess` is deleted.
- `vn.tsolve.common.session.lookup.ManagedSpaceLookup` (AC-001.9).
- `vn.tsolve.knowledgegap.service.GapWikiLinks` (AC-001.13): `Optional<String> wikiPage(UUID accountId, UUID pageId)`.
- `vn.tsolve.common.session.lookup.ViewableSpaceLookup` (AC-001.10), a new interface `List<SpaceRef> findViewableSpaces(UUID userId)` next to `ManagedSpaceLookup`.

### Required from other modules
- workspace and identity: tables `space`, `space_manager`, `department`, `app_user`, `user_role`, `project_membership`, `project` (read only).
- platform: `FileStorage` (KAN-96), `TenantJobService` and `TenantJobHandler` (worker).
- ai: `EmbeddingClient.embed`, 1024 dimensions; `LlmClient.chat` with a JSON schema (AC-007.2).
- Confluence REST API of the Workspace's Atlassian site, read only: the space by key, its pages with body in storage format, page ancestors and page view restrictions.
- tracker and workspace: `JiraServiceAccount.current()`, only for the Atlassian site the Workspace is bound to (AC-009.1); the Jira App's token is not used for Confluence (decision C1).
- workspace: `TokenCipher.encrypt` and `decrypt` for the Confluence API token (AC-009.1).
- worker (platform): a recurring tenant job per linked Space for AC-009.5, at most one run per Space at a time.
- dashboard-audit: the Audit Log screen labels `KNOWLEDGE_SOURCE_CHANGE` (AC-009.21).
- docling-serve on the AI VPS (architecture): `POST /v1/convert/file`, Markdown output, at `DOCLING_BASE_URL` (no default), called by wiki's own client.
- Database: `wiki_document.document_type`, not null, added by a new changeset (AC-007.9).
- common: `AuditService.record`, `BusinessRuleException`, `GlobalExceptionHandler` (413 MSG28), `TSolveUser`.
- fe-foundation: route guards, `DataTable`, `FormModal`, confirmation dialog, message catalog, `features/wiki` route stubs.

## Definition of Done
- [ ] Every acceptance criterion has a test whose name cites its AC id (backend suffix `_AC_001_4`, frontend prefix `AC-002.14`)
- [ ] `sdd.ts trace wiki` passes
- [ ] Backend: `mvn verify` passes, including the ITs on real PostgreSQL with pgvector
- [ ] Frontend: `format:check`, `lint`, `typecheck`, `test` and `build` pass, and `generate:api` leaves no diff
- [ ] The changeset applies on an empty database and on one that holds the existing tables
- [ ] Each task is committed on its own after the user agrees
