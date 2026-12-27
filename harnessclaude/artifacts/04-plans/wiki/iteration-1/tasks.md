---
module: wiki
date: 2026-11-13
total_tasks: 29
owner: Dev
---

# Tasks: wiki

Spec: `artifacts/03-modules/wiki/spec.md` · Design: `artifacts/04-plans/wiki/iteration-1/design.md` · Master: `artifacts/04-plans/wiki/design.md` · Decisions: `kan-91-decisions.md`

Branches (team rule, one per Jira issue, from an up-to-date `main`): Tasks 1 to 3 `feat/KAN-170-wiki-view-documents` (also KAN-171); Tasks 4 and 5 `feat/KAN-166-wiki-folders` (also KAN-172, KAN-174); Tasks 6 to 8 `feat/KAN-167-wiki-upload` (also KAN-168, KAN-169); Tasks 9 and 10 `feat/KAN-173-wiki-trash` (also KAN-175 to KAN-177); Tasks 11 and 12 `feat/KAN-163-wiki-space-permissions` (also KAN-164, KAN-165). Each task is one commit after the user agrees. Test names cite the AC id: backend `..._AC_001_4`, frontend `it('AC-002.14 ...')`. Contract first: every API task edits `frontend/openapi/tsolve-api.yaml` and runs `npm run generate:api` before the Java code (`backend/AGENTS.md` rule 8).

Blockers: Tasks 6 and 9 need `FileStorage` (KAN-96) on `main`. AC-001.7 needs triage's `WikiSourceRetrieval` (KAN-47); if it is not merged when Task 1 starts, AC-001.7 is a second commit on the same branch once it is.

## Task 1: Wiki tables, view rule and retrieval ports

**Story:** STORY-001
**Feature:** wiki-view-rule
**Description:** The changeset of the design (four tables, indexes, generated `search_vector`), the JPA entities, `AccessRepository` with the `AccessSql` fragments, and the port implementations: `WikiSourcesImpl` (AC-001.5, AC-001.6), `WikiSourceRetrievalImpl` (AC-001.7), `WikiDocumentAccessImpl` (AC-001.8), `WikiSpaceLookups` implementing `ManagedSpaceLookup` and the new `ViewableSpaceLookup` (AC-001.9, AC-001.10). Delete `NoWikiSources`, `NoWikiDocumentAccess` and `NoWikiSourcesTest`; `SuggestionResultServiceImplTest` mocks `WikiDocumentAccess` instead. ITs insert `space`, `space_manager`, users, roles, memberships, documents and chunks with SQL.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0NN-wiki-tables.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`
- Create: `backend/src/main/java/vn/tsolve/wiki/entity/{Folder,WikiDocument,WikiChunk,SpacePermission}.java`
- Create: `backend/src/main/java/vn/tsolve/wiki/repository/AccessRepository.java`
- Create: `backend/src/main/java/vn/tsolve/wiki/repository/{FolderRepository,WikiDocumentRepository,WikiChunkRepository,SpacePermissionRepository}.java`
- Create: `backend/src/main/java/vn/tsolve/wiki/service/impl/{WikiSourcesImpl,WikiSourceRetrievalImpl,WikiDocumentAccessImpl,WikiSpaceLookups}.java`
- Create: `backend/src/main/java/vn/tsolve/common/session/lookup/ViewableSpaceLookup.java`
- Delete: `backend/src/main/java/vn/tsolve/chatbot/source/service/impl/NoWikiSources.java`, `backend/src/test/java/vn/tsolve/chatbot/source/service/impl/NoWikiSourcesTest.java`, `backend/src/main/java/vn/tsolve/triage/service/impl/NoWikiDocumentAccess.java`
- Modify: `backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionResultServiceImplTest.java`
- Test: `backend/src/test/java/vn/tsolve/wiki/WikiAccessIT.java` (Testcontainers pgvector)
**Tests:** AC-001.1 each grant path (manager, own Department, Department permission, own permission, Ticket Resolver project Department) and the negatives (Space Hidden, Department Deleted) · AC-001.2 Ticket Resolver without the role (row 2) · AC-001.3 (row 1) · AC-001.4 Company-wide of a non-viewable Space, Department document of a non-viewable Space, deleted Department (row 3) · AC-001.5 best passage per document, threshold, limit, order · AC-001.6 unknown, trashed, revoked (row 25) · AC-001.7 Department documents never returned (row 26) · AC-001.8 non-UUID id dropped · AC-001.9 role removed (row 5) · AC-001.10 · AC-001.11 `PENDING` and `FAILED` excluded from ports.

## Task 2: Browse, search and read API

**Story:** STORY-002
**Feature:** wiki-browse-api
**Description:** Contract for `listWikiSpaces`, `listCompanyWideDocuments`, `listWikiFolders`, `listWikiDocuments`, `searchWikiDocuments`, `getWikiDocument` and their schemas (tag `wiki`). `WikiBrowseService`, `WikiSearchService` and `WikiSearchRepository` (the query of the design, `tsolve.wiki.search.min-similarity` default 0.55 in `application.yml`). Controllers answer the errors of the spec's table.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (regenerated)
- Create: `backend/src/main/java/vn/tsolve/wiki/controller/{WikiBrowseController,WikiDocumentController}.java`
- Create: `backend/src/main/java/vn/tsolve/wiki/service/{WikiBrowseService,WikiSearchService}.java` and their `impl/`
- Create: `backend/src/main/java/vn/tsolve/wiki/repository/WikiSearchRepository.java`
- Create: `backend/src/main/java/vn/tsolve/wiki/dto/*` (records of the spec's schemas)
- Modify: `backend/src/main/resources/application.yml`
- Test: `backend/src/test/java/vn/tsolve/wiki/controller/WikiBrowseControllerTest.java`, `WikiDocumentControllerTest.java`
- Test: `backend/src/test/java/vn/tsolve/wiki/WikiBrowseIT.java`, `WikiSearchIT.java`
**Tests:** AC-002.1 to AC-002.11 and AC-002.13 · rows 4, 14, 18 (search with `EmbeddingClient` stubbed to throw).

## Task 3: Wiki Home and Wiki Document screens

**Story:** STORY-002
**Feature:** wiki-home-ui
**Description:** Replace the stubs `WikiHomePage` and `WikiDocumentPage` with 11.1 and 11.2: `CompanyWideView`, Spaces list, `FolderTree` (read-only here), `DocumentsTable`, search box, URL state `?space=&folder=`. Knowledge Manager buttons are shown but only "Space Settings" and "Upload documents" navigate; folder actions come in Task 5. MSW handlers in `features/wiki/mocks/handlers.ts` use the generated factories.
**Files:**
- Modify: `frontend/src/features/wiki/pages/{WikiHomePage,WikiDocumentPage}.tsx`, `frontend/src/features/wiki/mocks/handlers.ts`
- Create: `frontend/src/features/wiki/components/{CompanyWideView,FolderTree,DocumentsTable}.tsx`, `frontend/src/features/wiki/hooks/*`
- Test: `frontend/src/features/wiki/pages/WikiHomePage.test.tsx`, `WikiDocumentPage.test.tsx`
**Tests:** AC-002.14 to AC-002.20, AC-002.21 (the three buttons only; its folder actions are tested in Task 5).

## Task 4: Folder API

**Story:** STORY-003
**Feature:** wiki-folder-api
**Description:** Contract for `createWikiFolder`, `updateWikiFolder`, `deleteWikiFolder`; `FOLDER_CHANGE` in `AuditAction` (contract, enum, changeset like `027-…`), audit label "Folder change". `WikiFolderService`: strip, depth of the moved sub-tree (recursive CTE), cycle check, unique index violation → MSG85, MSG87 counts.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`, `frontend/src/features/audit-log/hooks/audit-filters.ts`
- Create: `backend/src/main/resources/db/changelog/changes/0NN-wiki-audit-folder-change.sql`; Modify: `db.changelog-master.xml`
- Modify: `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java`
- Create: `backend/src/main/java/vn/tsolve/wiki/controller/WikiFolderController.java`, `service/WikiFolderService.java`, `service/impl/WikiFolderServiceImpl.java`, dto records
- Test: `WikiFolderControllerTest.java`, `WikiFolderServiceImplTest.java`, `WikiFolderIT.java`, `frontend/src/features/audit-log/hooks/audit-filters.test.ts`
**Tests:** AC-003.1 to AC-003.12, AC-003.17 · rows 6, 15, 16, 17.

## Task 5: Folder popup and actions

**Story:** STORY-003
**Feature:** wiki-folder-ui
**Description:** `FolderModal` (create, rename, move) with a parent tree selector that hides level 3, the folder and its sub-tree; Delete with confirmation; refresh of the folder query.
**Files:**
- Create: `frontend/src/features/wiki/components/FolderModal.tsx`
- Modify: `frontend/src/features/wiki/components/FolderTree.tsx`, `pages/WikiHomePage.tsx`, `mocks/handlers.ts`
- Test: `frontend/src/features/wiki/components/FolderModal.test.tsx`, `WikiHomePage.test.tsx`
**Tests:** AC-003.13 to AC-003.16, AC-002.21 (folder actions Rename, Move and Delete).

## Task 6: Upload API and download

**Story:** STORY-004, STORY-002
**Feature:** wiki-upload-api
**Description:** Add `pdfbox` 3.0.x and `poi-ooxml` 5.3.x to `pom.xml`; `max-request-size` 101 MB. Contract for `extractWikiUploads`, `publishWikiDocuments`, `downloadWikiDocumentFile`. `TextExtractor` (magic bytes, PDFBox, `XWPFWordExtractor`), `WikiUploadService` (checks, store files, one transaction, delete stored keys on failure, `afterCommit` enqueue of `wiki-index`). Download streams `FileStorage.read` with try-with-resources. Tests use a small in-memory `FileStorage` in the test tree and fixture files (a PDF, a DOCX, an encrypted PDF, an image-only PDF, a `.pdf` holding text).
**Files:**
- Modify: `backend/pom.xml`, `backend/src/main/resources/application.yml`
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`
- Create: `backend/src/main/java/vn/tsolve/wiki/controller/WikiUploadController.java`, `service/{WikiUploadService,TextExtractor}.java`, `service/impl/WikiUploadServiceImpl.java`, dto records
- Modify: `backend/src/main/java/vn/tsolve/wiki/controller/WikiDocumentController.java`
- Create: `backend/src/test/resources/wiki/*` (fixture files), `backend/src/test/java/vn/tsolve/wiki/InMemoryFileStorage.java`
- Test: `TextExtractorTest.java`, `WikiUploadControllerTest.java`, `WikiUploadIT.java`
**Tests:** AC-004.1 to AC-004.13, AC-004.17, AC-002.12 · rows 7, 10 to 13, 20, 27, 31 to 33. AC-004.13 here: one `wiki-index` job enqueued after commit, none on rollback (the handler comes in Task 7).

## Task 7: Indexing job

**Story:** STORY-004
**Feature:** wiki-indexing
**Description:** `PassageSplitter` (≤ 1,000 characters, paragraph or whitespace cut, ≤ 200, `ponytail:` comment) and `WikiIndexJobHandler` (`handlerType` `wiki-index`), batches of 16, `INDEXED` or `FAILED`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/PassageSplitter.java`, `service/impl/WikiIndexJobHandler.java`
- Test: `PassageSplitterTest.java`, `WikiIndexJobHandlerTest.java`, `WikiIndexIT.java`
**Tests:** AC-004.14 to AC-004.16 · rows 8, 19, 28.

## Task 8: Upload Documents screen

**Story:** STORY-004
**Feature:** wiki-upload-ui
**Description:** 11.3: folder selector, visibility default, AntD `Upload` with `beforeUpload` checks (count, type, size), extract call, editable rows, Publish rules, MSG95, Cancel.
**Files:**
- Modify: `frontend/src/features/wiki/pages/UploadDocumentsPage.tsx`, `mocks/handlers.ts`
- Test: `frontend/src/features/wiki/pages/UploadDocumentsPage.test.tsx`
**Tests:** AC-004.18 to AC-004.23.

## Task 9: Trash API

**Story:** STORY-005
**Feature:** wiki-trash-api
**Description:** Contract for `trashWikiDocument`, `listWikiTrash`, `restoreWikiDocument`, `deleteWikiDocumentPermanently`. `WikiTrashService`: status changes, restore title with " (restored n)", enqueue when not `INDEXED`, permanent delete with `afterCommit` file delete; `getWikiDocument` allows the Knowledge Manager to read a trashed document (AC-005.4).
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`
- Create: `backend/src/main/java/vn/tsolve/wiki/controller/WikiTrashController.java`, `service/WikiTrashService.java`, `service/impl/WikiTrashServiceImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiBrowseServiceImpl.java`
- Test: `WikiTrashControllerTest.java`, `WikiTrashServiceImplTest.java`, `WikiTrashIT.java`
**Tests:** AC-005.1 to AC-005.12, AC-005.17 · rows 21 to 24, 30.

## Task 10: Delete button and Trash tab

**Story:** STORY-005
**Feature:** wiki-trash-ui
**Description:** Delete on 11.2 with MSG100 and MSG101; the Trash tab of `SpaceSettingsPage` (tab shell built here, Permissions tab content in Task 12) with Restore and "Delete permanently".
**Files:**
- Modify: `frontend/src/features/wiki/pages/{WikiDocumentPage,SpaceSettingsPage}.tsx`, `mocks/handlers.ts`
- Create: `frontend/src/features/wiki/components/TrashTable.tsx`
- Test: `WikiDocumentPage.test.tsx`, `frontend/src/features/wiki/components/TrashTable.test.tsx`
**Tests:** AC-005.13 to AC-005.16.

## Task 11: Space permissions API

**Story:** STORY-006
**Feature:** wiki-permissions-api
**Description:** Contract for `getWikiSpaceSettings`, `listWikiPermissionCandidates`, `grantWikiPermissions`, `revokeWikiPermission`. `WikiPermissionService`: validate all ids first, insert with `ON CONFLICT DO NOTHING`, one audit entry per stored permission.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`
- Create: `backend/src/main/java/vn/tsolve/wiki/controller/WikiSpaceSettingsController.java`, `service/WikiPermissionService.java`, `service/impl/WikiPermissionServiceImpl.java`
- Test: `WikiSpaceSettingsControllerTest.java`, `WikiPermissionIT.java`
**Tests:** AC-006.1 to AC-006.10 · row 9.

## Task 12: Permissions tab

**Story:** STORY-006
**Feature:** wiki-permissions-ui
**Description:** Space header, Departments and Users tables, locked own Department with the MSG107 tooltip, `GrantAccessModal`, Remove with MSG106, no-permission page for non-managers.
**Files:**
- Modify: `frontend/src/features/wiki/pages/SpaceSettingsPage.tsx`, `mocks/handlers.ts`
- Create: `frontend/src/features/wiki/components/GrantAccessModal.tsx`
- Test: `frontend/src/features/wiki/pages/SpaceSettingsPage.test.tsx`
**Tests:** AC-006.11 to AC-006.14.

## Task 13: Trashed document view (PR #255 review)

**Story:** STORY-005
**Feature:** wiki-trash-detail
**Description:** `inTrash` on `WikiDocumentDetail` (false on a normal read, true on the Knowledge Manager's trash read); 11.2 shows the StatusTag preset `IN_TRASH` ("In trash") and hides Download and Delete when `inTrash` is true. Also from the review: after a trash from 11.2, return to 11.1 with the document's Space selected.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`, `backend/src/main/java/vn/tsolve/wiki/dto/WikiDocumentDetail.java`, `backend/src/main/java/vn/tsolve/wiki/repository/WikiSearchRepository.java`, `frontend/src/features/wiki/pages/WikiDocumentPage.tsx`, `frontend/src/shared/ui/StatusTag/status-tags.ts`
- Test: `WikiBrowseIT.java` (or the existing trash IT), `WikiDocumentPage.test.tsx`
**Tests:** AC-002.11, AC-005.4, AC-005.18.

---

## Task 14: Wiki passages of a Project's Department (KAN-294)

**Story:** STORY-001
**Feature:** wiki-project-department-sources
**Description:** `WikiSources.nearestCompanyWide(vector, minSimilarity, limit)` (AC-001.12): the existing
`AccessRepository.nearestCompanyWide` query (Published Company-wide documents of Active Spaces), mapped by
`WikiSourcesImpl` (risk review of 17/11: no Department-only document for a page without a T-Solve user). For the Jira App's Ask T-Solve page (the chatbot's answer for a Jira project).
**Files:** Modify `backend/src/main/java/vn/tsolve/chatbot/source/service/WikiSources.java` (the chatbot-owned port),
`backend/src/main/java/vn/tsolve/wiki/repository/AccessRepository.java`,
`backend/src/main/java/vn/tsolve/wiki/service/impl/WikiSourcesImpl.java`; tests `WikiPortsTest` (mapping, arguments) and
`WikiIndexIT` (the three Space rules and the unknown Project, on CI).
**Estimated size:** small

## Task 15: Space Settings lists every Knowledge Manager (KAN-362)

**Story:** STORY-006
**Feature:** wiki-space-managers-list
**Decisions owned:** KAN-362 (Dương, 17/11: Space Settings shows the Knowledge Managers as a list)
**Acceptance criteria:** AC-006.11
**Description:** identity design "Several Knowledge Managers per Space — KAN-362", Wiki. `WikiSpaceSettings.knowledgeManager`
becomes `knowledgeManagers: string[]` (Active Knowledge Managers' full names, ordered by name ignoring case, empty when
none); the header query aggregates instead of joining one row; the page joins the names with ", " or shows "—"; the
MSW wiki mock returns the list. Access checks already use `EXISTS`; a test proves both co-managers can manage the Space.
Not in scope: identity assignment and handover (identity Tasks 38–39).
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml` (`WikiSpaceSettings`), `backend/src/main/java/vn/tsolve/wiki/{dto/WikiSpaceSettings,repository/WikiPermissionRepository}.java`, `frontend/src/features/wiki/pages/SpaceSettingsPage.tsx`, `frontend/src/features/wiki/mocks/handlers.ts`, regenerated `frontend/src/shared/api/generated`
- Test: `backend/src/test/java/vn/tsolve/wiki/WikiPermissionIT.java` (two managers), `frontend/src/features/wiki/pages/SpaceSettingsPage.test.tsx`
**Dependencies:** identity Task 38 (changeset 047) for two `space_manager` rows in the IT.
**PR / Jira:** same branch as identity Tasks 38–39; Jira KAN-362.
**Estimated size:** small (5 modified files); about 5 tests
**Verification:** Tests name AC-006.11; `sdd.ts trace wiki`; backend `mvn verify`; frontend verify; `generate:api` committed with no further diff.

## Task 16: Wiki Home as a three-pane explorer (KAN-372)

**Story:** STORY-002
**Feature:** wiki-home-explorer
**Decisions owned:** KAN-372 (Hải Anh, 18/11: 11.1 matches `plans/261118-1513-wiki-ui-redesign-preview/wiki-variant-b.html`; the preview fetches the document detail; a navigator selection clears the search)
**Acceptance criteria:** AC-002.14 to AC-002.17, AC-002.21 to AC-002.25
**Description:** Rebuild 11.1 as variant B: navigator (256px) | list pane | preview pane (360px) inside one card.
Navigator: "Company-wide" entry (current when `?space=` names no viewable Space), "Spaces" label, each Space with
its access level, the selected Space's FolderTree; folder actions Rename, Move and Delete in a "⋯" menu per folder so
nothing overflows the column. List pane: toolbar on top (search box, then for the Knowledge Manager "New folder" and
"Space Settings" as icon buttons with those accessible names, and "Upload documents"); title (entry name, or
"Search results for “q”" with "Clear search"); document rows (title, Folder or Space name, Owner, Visibility tag,
Updated) as links that set `?doc=`. Preview pane: `getWikiDocument(?doc= or first row)` — title, visibility, Space,
Folder, Owner, Updated, File, Size, first 420 characters, "Open" (11.2) and Download (`wikiDocumentFileUrl`); MSG04
when the list is empty; "This document is no longer available." on 404 MSG110. Loading and error states per pane.
Below 1280px the preview pane moves under the list (Decided in planning: responsive fallback).
`DocumentsTable` is no longer used by 11.1; keep it only if another screen imports it.
Also: Delete folder popup disables Delete after a 409 MSG87 answer (AC-003.16 shows MSG87 with the counts).
**Files:**
- Modify: `frontend/src/features/wiki/pages/WikiHomePage.tsx`, `frontend/src/features/wiki/pages/WikiHomePage.module.css`, `frontend/src/features/wiki/hooks/useWikiHome.ts`, `frontend/src/features/wiki/components/FolderTree.tsx`, `frontend/src/features/wiki/components/CompanyWideView.tsx` (remove or replace), `frontend/src/features/wiki/components/DeleteFolderModal.tsx`
- Test: `frontend/src/features/wiki/pages/WikiHomePage.test.tsx`
**Tests:** AC-002.14 to AC-002.17, AC-002.21 to AC-002.25, each test name prefixed with its id.
**Estimated size:** medium
**Verification:** frontend `format:check`, `lint`, `typecheck`, `test`, `build` (CI); `sdd.ts trace wiki`.

## Task 17: Document type on upload (KAN-374)

**Story:** STORY-007, STORY-004, STORY-002
**Feature:** wiki-document-type
**Decisions owned:** `artifacts/04-plans/wiki/doc-type-chunking-decisions.md` (U1, U2, C3 to C6)
**Acceptance criteria:** AC-007.1 to AC-007.3, AC-007.9, AC-007.10, AC-004.1, AC-004.6, AC-004.10, AC-004.12, AC-002.10
**Description:** Changeset `NNN-wiki-document-type.sql`: `wiki_document.document_type varchar(20) NOT NULL DEFAULT 'OTHER'` with a check on the ten values. Enum `WikiDocumentType`. `DocumentTypeClassifier` (concrete class) calls `LlmClient.chat` with the prompt file and a JSON schema enum, files in parallel, `tsolve.wiki.classify.timeout` 20 s, any failure → `OTHER`. Extract rows gain `documentType`; publish rows require it (MSG01 / MSG06); audit detail; summary and detail DTOs carry it. OpenAPI first, then `generate:api`.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/NNN-wiki-document-type.sql`, `backend/src/main/java/vn/tsolve/wiki/entity/WikiDocumentType.java`, `backend/src/main/java/vn/tsolve/wiki/service/DocumentTypeClassifier.java`, `backend/src/main/resources/prompts/wiki-document-type.txt`
- Modify: `frontend/openapi/tsolve-api.yaml`, `WikiDocument.java`, `WikiUploadServiceImpl.java`, upload DTOs, summary and detail DTOs and their queries
- Test: `DocumentTypeClassifierTest.java`, `WikiUploadIT.java`, `WikiDocumentTypeMigrationIT.java`
**Tests:** AC-007.1 to AC-007.3, AC-007.9, AC-007.10, AC-004.1, AC-004.6, AC-004.10, AC-004.12, AC-002.10 · edge cases 30, 31, 35.
**Estimated size:** medium
**Verification:** backend `mvn verify`; `generate:api` committed with no further diff; `sdd.ts trace wiki`.

## Task 18: Document-type-aware chunking with docling-serve (KAN-374)

**Story:** STORY-007, STORY-004
**Feature:** wiki-typed-chunking
**Decisions owned:** U3 to U5, C1, C2, C7, C8
**Acceptance criteria:** AC-007.4 to AC-007.8, AC-004.14
**Dependencies:** Task 17
**Description:** `DoclingClient` (wiki, `DOCLING_BASE_URL` no default, `tsolve.wiki.docling.timeout` 120 s) posts the original file from `FileStorage` and returns Markdown. `TypedChunker` parses Markdown headings, list items and tables and cuts units per type, applies the 1,500-character limit and the prefix, at most 200. `PassageSplitter` gains the prefix. `WikiIndexJobHandler` picks the path: `OTHER` or any docling failure or zero typed passages → `PassageSplitter`. Docker Compose service `docling` (official image, pinned tag) for local dev; `.env.example` gains `DOCLING_BASE_URL`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/DoclingClient.java`, `backend/src/main/java/vn/tsolve/wiki/service/TypedChunker.java`
- Modify: `PassageSplitter.java`, `WikiIndexJobHandler.java`, `docker-compose.yml`, `backend/.env.example`
- Test: `TypedChunkerTest.java` (one case per type, the limit, the prefix, heading-only units), `WikiIndexJobHandlerTest.java` (fallback causes), `WikiIndexIT.java` (stub docling server)
**Tests:** AC-007.4 to AC-007.8, AC-004.14 · edge cases 32 to 34.
**Estimated size:** medium
**Verification:** backend `mvn verify`; `sdd.ts trace wiki`.

## Task 19: Type on the Wiki screens (KAN-374)

**Story:** STORY-007, STORY-002, STORY-004
**Feature:** wiki-document-type-ui
**Dependencies:** Task 17 (generated API)
**Acceptance criteria:** AC-007.11, AC-002.14, AC-002.19, AC-002.24, AC-004.20
**Description:** Type label (AC-007.1) on 11.1 rows and preview, on the 11.2 header, and an editable Type select on each 11.3 row with the suggestion selected; publish sends it. MSW handlers return `documentType`.
**Files:**
- Modify: `frontend/src/features/wiki/pages/WikiHomePage.tsx`, `WikiDocumentPage.tsx`, `UploadDocumentsPage.tsx`, `frontend/src/features/wiki/mocks/handlers.ts`
- Test: `WikiHomePage.test.tsx`, `WikiDocumentPage.test.tsx`, `UploadDocumentsPage.test.tsx`
**Tests:** AC-007.11, AC-002.14, AC-002.19, AC-002.24, AC-004.20, each test name prefixed with its id.
**Estimated size:** small
**Verification:** frontend `format:check`, `lint`, `typecheck`, `test`, `build`; `sdd.ts trace wiki`.

## Task 20: First page of the original file in the 11.1 preview pane (KAN-372)

**Story:** STORY-002
**Feature:** wiki-preview-file
**Branch:** `feat/KAN-372-wiki-preview-file`
**Decisions owned:** `view-images-decisions.md` rows 5, 5a, 5b
**Acceptance criteria:** AC-002.24, AC-002.27
**Dependencies:** none (reuses `WikiFileView` of AC-002.19)
**Description:** `WikiFileView` gains `variant?: 'full' | 'preview'` (default `full`, 11.2 unchanged). `preview`: a PDF iframe gets `#page=1&view=FitH&toolbar=0` on its `blob:` URL and is about one page tall; a DOCX keeps only the first `section` that `docx-preview` renders and scales it to the pane width (CSS `zoom`, never above 1, width measured with a `ResizeObserver`). `WikiPreview` renders `<WikiFileView key={documentId} variant="preview" fallback={excerpt} />` in place of the 420-character excerpt, which becomes the fallback (AC-002.27).
**Files:**
- Modify: `frontend/src/features/wiki/components/WikiFileView.tsx`, `frontend/src/features/wiki/components/WikiFileView.module.css`, `frontend/src/features/wiki/components/WikiPreview.tsx`
- Test: `frontend/src/features/wiki/pages/WikiHomePage.test.tsx`
**Tests:** `it('AC-002.24 ...')` the pane shows the file view; `it('AC-002.27 ...')` the first 420 characters when the file download fails.
**Estimated size:** small
**Verification:** frontend `format:check`, `lint`, `typecheck`, `test`, `build`, `generate:api` no diff; `sdd.ts trace wiki`.

## Task 21: Clean extracted text (STORY-008)

**Story:** STORY-008, STORY-004
**Feature:** wiki-text-cleaning
**Branch:** `feat/KAN-387-wiki-text-cleaning`
**Decisions owned:** `artifacts/04-plans/wiki/text-cleaning-decisions.md` (C1, C2, C4 to C7, C15)
**Acceptance criteria:** AC-008.1 to AC-008.4, AC-008.10
**Description:** New `TextCleaner` (concrete `@Component` in `wiki/service`) with `clean(String)` for AC-008.2 and AC-008.3. `TextExtractor` extracts a PDF page by page (PDFBox `setStartPage`/`setEndPage`), removes page numbers and repeated headers and footers by AC-008.4 when the PDF has at least 3 pages, joins the pages and applies `TextCleaner.clean`; a DOCX is read from the body only (no `XWPFHeaderFooterPolicy` text), then cleaned. The existing NUL rule (BUG-293) is kept inside the cleaner. No changeset: existing rows are untouched (AC-008.10).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/TextCleaner.java`
- Modify: `backend/src/main/java/vn/tsolve/wiki/service/TextExtractor.java`, `WikiUploadServiceImpl.java` only if the extractor's construction changes
- Test: `backend/src/test/java/vn/tsolve/wiki/service/TextCleanerTest.java`, `TextExtractorTest.java` (PDF with a running header, footer and page numbers built with PDFBox in the test; DOCX with a header and footer built with POI), `WikiUploadIT.java` (excerpt and wordCount from cleaned text)
**Tests:** AC-008.1 to AC-008.4, AC-008.10, each test name suffixed with its AC id (`_AC_008_2`).
**Estimated size:** medium
**Verification:** backend `mvn verify` (includes `spotless:check`); `sdd.ts trace wiki`.

## Task 22: Clean passages before embedding (STORY-008)

**Story:** STORY-008, STORY-007, STORY-004
**Feature:** wiki-passage-cleaning
**Branch:** `feat/KAN-387-wiki-text-cleaning`
**Decisions owned:** C3, C8 to C14
**Dependencies:** Task 21 (`TextCleaner`)
**Acceptance criteria:** AC-008.5 to AC-008.9, AC-004.14, AC-007.6
**Description:** `WikiIndexJobHandler.passages` applies `TextCleaner.clean` to docling Markdown before `TypedChunker.split` (AC-008.5). `TypedChunker` writes table rows of non-`REFERENCE` types as `header: cell` lines (AC-008.6) and no longer stops at 200 itself. New `MarkdownStripper` (concrete class) strips Markdown from each typed passage body and the heading names of its prefix, never from the title (AC-008.7). One shared step after both paths drops passages with fewer than 10 letters or digits after the prefix and later repeats (case and whitespace ignored), then keeps the first 200 (AC-008.8). Zero typed passages → existing fallback with WARN log; zero plain passages → delete old chunks, store none, `INDEXED` (AC-008.9).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/MarkdownStripper.java`
- Modify: `TypedChunker.java`, `PassageSplitter.java`, `WikiIndexJobHandler.java`
- Test: `MarkdownStripperTest.java`, `TypedChunkerTest.java`, `WikiIndexJobHandlerTest.java`, `WikiIndexIT.java`
**Tests:** AC-008.5 to AC-008.9, AC-004.14, AC-007.6, each test name suffixed with its AC id.
**Estimated size:** medium
**Verification:** backend `mvn verify`; `sdd.ts trace wiki`.

## Task 23: Title of a viewable Wiki document for knowledge gaps (KAN-552)

**Story:** STORY-001
**Feature:** wiki-viewable-title
**Branch:** `feat/KAN-552-wiki-page-links`
**Dependencies:** Task 1 (the view rule, `AccessSql.VIEWABLE_DOCUMENT`); knowledge-gap Task 3 (the `GapWikiLinks` port)
**Acceptance criteria:** AC-001.13 (under AC-001.8's rule; AC-009.9 is inherited through `AccessSql.VIEWABLE_DOCUMENT` once STORY-009 adds `not_at_source`)
**Description:** Under knowledge-gap's decision OD8-A (`04-plans/knowledge-gap/design.md`, "Dependency direction"), wiki does
not implement the knowledge-gap port itself: a class in `vn.tsolve.wiki` implementing `knowledgegap.service.GapWikiLinks`
would make wiki depend on knowledge-gap. Wiki exposes its own read, `WikiDocumentTitles.viewableTitle(UUID accountId,
UUID documentId)` → `Optional<String>`, and knowledge-gap Task 24's adapter in `vn.tsolve.integration` calls it, which
meets AC-001.13. The read answers the title only when the document passes exactly the predicate of
`WikiDocumentAccess.available` (AC-001.8: `AccessSql.VIEWABLE_DOCUMENT`, Published, viewer Active,
Company-wide or a viewable Space); otherwise (unknown id, Trashed, Draft, not viewable, inactive viewer, null argument)
it answers empty. Read only; logs no ids.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/WikiDocumentTitles.java`, `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiDocumentTitlesImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/wiki/repository/AccessRepository.java` (`findViewableTitle`, reusing `AccessSql.VIEWABLE_DOCUMENT`)
- Test: `backend/src/test/java/vn/tsolve/wiki/WikiDocumentTitlesIT.java`, `backend/src/test/java/vn/tsolve/wiki/service/impl/WikiDocumentTitlesImplTest.java`
**Tests:** AC-001.13, each test name suffixed with its AC id.
**Estimated size:** small
**Verification:** backend `mvn verify`; `sdd.ts trace wiki`.

## Confluence source (STORY-009, KAN-509)

Branch for Tasks 24 to 29: `feat/KAN-509-wiki-confluence-source` (user decision 17/12: reuse KAN-509). Design: master `design.md`, section "Confluence source". Each task is one commit after the user agrees; contract first (`frontend/openapi/tsolve-api.yaml`, `npm run generate:api`) for every API task.

## Task 24: Confluence link schema

**Story:** STORY-009
**Feature:** wiki-confluence-schema
**Branch:** `feat/KAN-509-wiki-confluence-source`
**Dependencies:** none
**Acceptance criteria:** AC-009.1 (encrypted token column), AC-009.7, AC-009.8 (one document per page id), AC-009.13 (link fields)
**Description:** Changeset `0NN-wiki-confluence-source.sql` (next free number) with rollback: table `wiki_confluence_link` and the new `wiki_document` columns of the design's data model; existing rows `source = 'UPLOAD'`; partial unique index (`space_id`, `source_page_id`); check that upload rows keep owner and file columns. Entity `WikiConfluenceLink` + repository; `WikiDocument` gains the fields and a Confluence factory; `WikiDocumentSource` enum.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0NN-wiki-confluence-source.sql`, `backend/src/main/java/vn/tsolve/wiki/entity/WikiConfluenceLink.java`, `backend/src/main/java/vn/tsolve/wiki/repository/WikiConfluenceLinkRepository.java`
- Modify: `db.changelog-master.xml`, `backend/src/main/java/vn/tsolve/wiki/entity/WikiDocument.java`
- Test: `backend/src/test/java/vn/tsolve/wiki/WikiConfluenceSchemaIT.java`
**Tests:** existing rows stay `UPLOAD` with flags false (edge C13); duplicate page id in a Space refused (AC-009.8).
**Estimated size:** small
**Verification:** backend `mvn verify`.

## Task 25: Confluence client and storage-format text

**Story:** STORY-009
**Feature:** wiki-confluence-client
**Branch:** `feat/KAN-509-wiki-confluence-source`
**Dependencies:** none
**Acceptance criteria:** AC-009.1, AC-009.3 (502 cases), AC-009.7 (text conversion), AC-009.10 (reading restrictions)
**Description:** `ConfluenceClient` (concrete): Basic auth on `https://{site}/wiki/rest/api` with the site of `JiraServiceAccount.current()`, GET only, timeouts of the design; `readSpace(key)`, `pages(key)` following `_links.next` (cap 5,000, `shortcut:` comment), `readRestricted(pageId)`; maps no site, 401, 403, 404 space, IO/5xx to a `ConfluenceException` with the error codes of the design; never logs or embeds the token. `ConfluenceStorageText` (jsoup): headings, paragraphs and list items one per line, table rows as `<header>: <cell>` pairs (AC-007.4), macros reduced to their text, then `TextCleaner`. Add `org.jsoup:jsoup` to `backend/pom.xml`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/ConfluenceClient.java`, `backend/src/main/java/vn/tsolve/wiki/service/ConfluenceStorageText.java`, `backend/src/main/java/vn/tsolve/wiki/exception/ConfluenceException.java`
- Modify: `backend/pom.xml`
- Test: `ConfluenceClientTest.java` (WireMock: 200 with paging, 401, 403, timeout, token absent from logs), `ConfluenceStorageTextTest.java`
**Tests:** AC-009.1, AC-009.3, AC-009.7, AC-009.10; edges C1, C7, C10.
**Estimated size:** medium
**Verification:** backend `mvn verify`.

## Task 26: Link, unlink and replace the credential

**Story:** STORY-009
**Feature:** wiki-confluence-link-api
**Branch:** `feat/KAN-509-wiki-confluence-source`
**Dependencies:** Tasks 24, 25
**Acceptance criteria:** AC-009.2, AC-009.3, AC-009.4, AC-009.13, AC-009.15, AC-009.16 (`LINK`, `UNLINK`, `CREDENTIAL`), AC-009.17, AC-009.22
**Description:** Contract first: the three endpoints and `WikiConfluenceLink` in `tsolve-api.yaml`, `WikiSpaceSettings.confluence`. `WikiConfluenceController` + `WikiConfluenceService(Impl)`: validation (MSG01, MSG02), empty-Space and duplicate checks (409 MSG06), check the account with `readSpace` before storing (502 MSG50), encrypt with `TokenCipher`, audit `KNOWLEDGE_SOURCE_CHANGE`; unlink deletes the link and every document with its passages in one transaction (no files to delete); settings answer the link without the token. The first sync is reserved and enqueued after commit (handler arrives in Task 27; until then the reservation stays `QUEUED`).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/controller/WikiConfluenceController.java`, `backend/src/main/java/vn/tsolve/wiki/service/WikiConfluenceService.java`, `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiConfluenceServiceImpl.java`, DTOs `LinkWikiConfluenceRequest`, `ReplaceWikiConfluenceCredentialRequest`, `WikiConfluenceLink`
- Modify: `frontend/openapi/tsolve-api.yaml`, `WikiSpaceSettings.java`, `WikiPermissionServiceImpl.java` (settings), `frontend/src/shared/api/generated/**` (generated)
- Test: `WikiConfluenceLinkIT.java`, `WikiConfluenceServiceImplTest.java`
**Tests:** AC-009.2, -.3, -.4, -.13, -.15, -.16, -.17, -.22; edges C1, C11.
**Estimated size:** large
**Verification:** backend `mvn verify`; `npm run generate:api` leaves no diff.

## Task 27: Synchronisation job and Sync now

**Story:** STORY-009
**Feature:** wiki-confluence-sync
**Branch:** `feat/KAN-509-wiki-confluence-source`
**Dependencies:** Task 26
**Acceptance criteria:** AC-009.5 to AC-009.11, AC-009.14, AC-009.15 (a running sync stores nothing), AC-009.16 (`SYNC`)
**Description:** `WikiConfluenceSyncProperties` (`WIKI_CONFLUENCE_SYNC_INTERVAL`, `@Min(15)`, default 60). `WikiConfluenceSyncRegistration` (recurring, like `JiraSyncRegistration`) reserves every linked Space whose Space and Department are Active. `POST …/confluence-sync` reserves (202; 404 MSG04 when unlinked). `WikiConfluenceSyncJobHandler`: read phase, then the one-transaction write phase of the design (lock link row, create/update by page id when `source_modified_at` changed, `notAtSource`, `accessUnmapped` with passage delete, SUCCEEDED/FAILED + error code, WARN log of AC-009.14, audit only when counts > 0), then enqueue `WikiIndexJobHandler` after commit. Stale `RUNNING` taken over after 2 × interval.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiConfluenceSyncJobHandler.java`, `WikiConfluenceSyncRegistration.java`, `WikiConfluenceSyncProperties.java`
- Modify: `WikiConfluenceController.java`, `WikiConfluenceServiceImpl.java`, `WikiConfluenceLinkRepository.java`, `WikiChunkRepository.java`, `application.yml`, `frontend/openapi/tsolve-api.yaml`
- Test: `WikiConfluenceSyncIT.java` (WireMock Confluence), `WikiConfluenceSyncJobHandlerTest.java`, `WikiConfluenceSyncPropertiesTest.java`
**Tests:** AC-009.5 to AC-009.11, -.14, -.15, -.16; edges C2 to C9.
**Estimated size:** large
**Verification:** backend `mvn verify`.

## Task 28: Read-only Space, AI exclusion and document fields

**Story:** STORY-009, STORY-001, STORY-002
**Feature:** wiki-confluence-read-only
**Branch:** `feat/KAN-509-wiki-confluence-source`
**Dependencies:** Task 24
**Acceptance criteria:** AC-009.9 and AC-009.11 (ports and view rule), AC-009.12, AC-009.18
**Description:** `WikiSpaceWriteGuard.requireWritable` (409 MSG06) called first in every write of STORY-003, -004, -005. `AccessSql`: `access_unmapped` documents only for the Space's Knowledge Managers; `WikiSourcesImpl`, `WikiSourceRetrievalImpl`, `WikiDocumentAccessImpl`, `WikiDocumentTitlesImpl` and search exclude `not_at_source` and `access_unmapped`. Contract first: `source`, `sourceUrl`, `notAtSource` on `WikiDocumentSummary` and `WikiDocumentDetail`, nullable `fileName`/`fileSize`; Confluence `owner` = source author, `canDelete` false; `/file` → 404 MSG110. Joins on `owner_id` (`WikiSearchRepository`) become LEFT JOIN with `source_author` as the owner name.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/wiki/service/WikiSpaceWriteGuard.java`
- Modify: `AccessRepository.java` (`AccessSql`), `WikiSearchRepository.java`, `WikiFolderServiceImpl.java`, `WikiUploadServiceImpl.java`, `WikiTrashServiceImpl.java`, `WikiSourcesImpl.java`, `WikiSourceRetrievalImpl.java`, `WikiDocumentAccessImpl.java`, `WikiDocumentTitlesImpl.java`, `WikiDocumentMapper.java`, DTOs, `WikiDocumentController.java`, `frontend/openapi/tsolve-api.yaml`
- Test: `WikiConfluenceReadOnlyIT.java` (one case per write endpoint), `WikiConfluenceAccessIT.java`
**Tests:** AC-009.9, -.11, -.12, -.18; edge C12.
**Estimated size:** large
**Verification:** backend `mvn verify`; `npm run generate:api` leaves no diff.

## Task 29: Confluence on the Wiki screens

**Story:** STORY-009
**Feature:** wiki-confluence-ui
**Branch:** `feat/KAN-509-wiki-confluence-source`
**Dependencies:** Tasks 26, 27, 28
**Acceptance criteria:** AC-009.19, AC-009.20 (AC-009.21 already met by KAN-499)
**Description:** `ConfluenceLinkPanel` on 11.5 (`SpaceSettingsPage`): link form (space key, email, masked token, Atlassian "Manage API tokens" link, the note), linked state (key, email, linked at/by, last sync result), Sync now, Replace API token, Unlink with confirmation; server messages shown. On a linked Space, hide Upload, New folder and changing actions on 11.1 and 11.5. 11.1 preview and 11.2: "Confluence" tag, "Open in Confluence" (new tab, `rel="noopener noreferrer"`), text instead of the file, no Download, "No longer at the source" warning tag. MSW handlers updated.
**Files:**
- Create: `frontend/src/features/wiki/components/ConfluenceLinkPanel.tsx`, `ConfluenceLinkPanel.test.tsx`
- Modify: `SpaceSettingsPage.tsx`, `WikiHomePage.tsx`, `WikiDocumentPage.tsx`, `WikiPreview.tsx`, `WikiFileView.tsx`, `frontend/src/features/wiki/mocks/handlers.ts`, their tests
**Tests:** AC-009.19, AC-009.20, names `it('AC-009.20 ...')`.
**Estimated size:** large
**Verification:** in `frontend/`: `npm run format:check`, `lint`, `typecheck`, `test`, `build`.

## Task 30: Give the Chatbot up to three passages of a document (BUG-614, BUG-615, KAN-623)

**Story:** STORY-001
**Feature:** wiki-chatbot-more-passages
**Branch:** `fix/KAN-623-wiki-chatbot-more-passages`
**Dependencies:** none
**Acceptance criteria:** AC-001.5, AC-001.12 (2026-12-25); AC-001.7 does not change
**Description:** The existing queries still choose, check, rank and limit the documents. `AccessRepository.nearestPassages` then reads, for those documents, up to three nearest passages with at most 3,000 characters together (the best passage always). `WikiSourcesImpl` joins them in document order into one `WikiPassage`, so a document is still cited once. `WikiSourceRetrievalImpl` keeps the best passage only.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/wiki/repository/AccessRepository.java`, `backend/src/main/java/vn/tsolve/wiki/service/impl/WikiSourcesImpl.java`
- Test: `WikiAccessIT.java` (`givesTheChatbotTheNearestPassagesOfAPageInDocumentOrder_AC_001_5_BUG_614_BUG_615` and the character limit), `WikiPortsTest.java`
**Tests:** AC-001.5, AC-001.12.
**Estimated size:** small
**Verification:** backend `mvn verify`.

## Task 31: Wiki access through every own Department (KAN-676)

**Story:** STORY-001, STORY-006
**Feature:** wiki-several-departments
**Acceptance criteria:** AC-001.2, AC-006.1, AC-006.11
**Description:** A user views the Space of each of their Departments; Space Settings lists all Departments of a person.
**Files:**
- Modify: `wiki/repository/{Access,WikiPermission}Repository.java`, `frontend/src/features/wiki/components/{GrantAccessModal,PermissionTables}.tsx`
- Test: `WikiAccessIT.java`, `WikiPermissionIT.java`, `SpaceSettingsPage.test.tsx`
**Dependencies:** identity Task 73
**Estimated size:** small

## Task 32: Read Confluence with REST API v2 (BUG-687, KAN-697)

**Story:** STORY-009
**Feature:** wiki-confluence-v2
**Branch:** `fix/KAN-697-wiki-confluence-v2-api`
**Dependencies:** none
**Acceptance criteria:** AC-009.1, AC-009.3, AC-009.7, AC-009.10 (2026-12-27)
**Description:** `ConfluenceClient` reads the space, pages, ancestors and view restrictions with v2 and author names with v1 `user/bulk`. Ancestors carry their content type; an unreadable ancestor or restriction fails the run. A refused link or credential is logged at WARN with the HTTP status.
**Files:**
- Modify: `wiki/service/ConfluenceClient.java`, `wiki/service/impl/{WikiConfluenceServiceImpl,WikiConfluenceSyncJobHandler}.java`
- Test: `ConfluenceClientTest.java`, `WikiConfluenceServiceImplTest.java`, `WikiConfluenceSyncJobHandlerTest.java`, `WikiConfluenceSyncIT.java`
**Estimated size:** medium
**Verification:** backend `mvn verify`; link a real space on staging.

## Task 33: Confluence page tree as folders (KAN-698)

**Story:** STORY-009, STORY-002
**Feature:** wiki-confluence-tree
**Branch:** `feat/KAN-698-wiki-confluence-tree`
**Dependencies:** Task 32
**Acceptance criteria:** AC-002.3, AC-002.6, AC-009.7 to AC-009.9, AC-009.15, AC-009.16, AC-009.18, AC-009.19, AC-009.23 to AC-009.25, AC-009.31 (the documents marked `notAtSource`)
**Description:** The synchronisation reads the title and parent of every content above a page, stores them as folders of any depth, hides restricted folders, moves documents, and deletes the documents and folders that are gone. `notAtSource` disappears from the database, the API and the web app. Until Task 34, every page counts as selected.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/098-wiki-confluence-folders.sql`
- Modify: `wiki/service/ConfluenceClient.java`, `wiki/service/impl/{WikiConfluenceSyncJobHandler,WikiConfluenceServiceImpl,WikiBrowseServiceImpl}.java`, `wiki/entity/{Folder,WikiDocument}.java`, `wiki/repository/{Folder,WikiDocument,WikiSearch,Access}Repository.java`, `wiki/dto/{WikiDocumentSummary,WikiDocumentDetail}.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/wiki/components/{FolderTree,ConfluenceSource}.tsx`, help guides, status tags
- Test: `WikiConfluenceSyncIT.java`, `WikiConfluenceSchemaIT.java`, `WikiConfluenceSyncJobHandlerTest.java`, `ConfluenceClientTest.java`, `WikiBrowseIT.java`, `WikiConfluenceLinkIT.java`, `WikiHomePage.test.tsx`
**Estimated size:** large
**Verification:** changed backend test classes locally, full suite in CI; frontend checks.

## Task 34: Choose the Confluence pages to synchronise (KAN-699)

**Story:** STORY-009
**Feature:** wiki-confluence-page-selection
**Branch:** `feat/KAN-699-wiki-confluence-page-selection`
**Dependencies:** Task 33
**Acceptance criteria:** AC-009.2, AC-009.5, AC-009.6, AC-009.7, AC-009.9, AC-009.13, AC-009.16, AC-009.17, AC-009.20, AC-009.26 to AC-009.31
**Description:** The link stores `defaultSelected` and the marks; two endpoints read the page tree and save the choice; the synchronisation keeps the selected pages only; 11.5 gets the "Choose pages" tree.
**Files:**
- Create: a changeset, the request and answer DTOs, `frontend/src/features/wiki/components/ConfluencePagesModal.tsx` (+ test)
- Modify: `WikiConfluenceController.java`, `WikiConfluenceService(Impl).java`, `WikiConfluenceSyncJobHandler.java`, `SpaceConfluenceLink.java`, `ConfluenceLinkPanel.tsx`, `tsolve-api.yaml`
**Estimated size:** large
**Verification:** as Task 33.
