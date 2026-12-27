---
module: wiki
date: 2026-11-13
owner: Dev
---

# Design: wiki

Spec: `artifacts/03-modules/wiki/spec.md` · Decisions: `artifacts/04-plans/wiki/iteration-1/kan-91-decisions.md` (W1 to W30) · Architecture: `artifacts/03-modules/architecture.md`

## Architecture Overview

Backend package `vn.tsolve.wiki`, layered as `backend/AGENTS.md` requires (controller, service + impl, repository, entity, dto). Wiki writes only its own four tables. It reads the identity and workspace tables with native read-only SQL, the precedent of `identity/repository/ScopeAccessRepository`, `review/repository/ProjectMembershipRepository` and `search/retrieval/repository/SolutionRetrievalRepository` (W10).

```
web app (features/wiki) ──REST──> wiki controllers ──> wiki services ──> wiki repositories ──> tenant DB
                                                    │                    └─ AccessRepository (read only: space, space_manager,
                                                    │                       department, app_user, user_role, project_membership, project)
                                                    ├─> TextExtractor (PDFBox, POI)
                                                    ├─> FileStorage (platform, KAN-96)
                                                    ├─> AuditService (common)
                                                    ├─> EmbeddingClient (ai) ─ search query only
                                                    └─> TenantJobService (worker) ─ after commit
worker ──> WikiIndexJobHandler ──> EmbeddingClient ──> wiki_chunk
chatbot ──> WikiSources (impl in wiki)       triage ──> WikiSourceRetrieval, WikiDocumentAccess (impl in wiki)
identity/common session ──> ManagedSpaceLookup, ViewableSpaceLookup (impl in wiki)
```

### The view rule in one SQL fragment

Every read goes through one fragment, `AccessSql.VIEWABLE_SPACE` (a `static final String` in `AccessRepository`), so the rule exists once (Non-Functional 1). Parameters: `:userId`.

```sql
-- space s is viewable by :userId
s.status = 'ACTIVE'
AND EXISTS (SELECT 1 FROM department d WHERE d.department_id = s.department_id AND d.status = 'ACTIVE')
AND EXISTS (SELECT 1 FROM app_user u WHERE u.id = :userId AND u.status = 'ACTIVE' AND (
      EXISTS (SELECT 1 FROM space_manager sm JOIN user_role r ON r.user_id = sm.user_id AND r.role = 'KNOWLEDGE_MANAGER'
              WHERE sm.space_id = s.space_id AND sm.user_id = u.id)
   OR s.department_id IN (
          SELECT u.department_id
          UNION
          SELECT pr.department_id FROM project_membership m JOIN project pr ON pr.public_id = m.project_id
          WHERE m.user_id = u.id AND m.role_in_project = 'MEMBER'
            AND EXISTS (SELECT 1 FROM user_role r WHERE r.user_id = u.id AND r.role = 'TICKET_RESOLVER'))
   OR EXISTS (SELECT 1 FROM space_permission p WHERE p.space_id = s.space_id AND p.user_id = u.id)
   OR EXISTS (SELECT 1 FROM space_permission p JOIN department pd ON pd.department_id = p.department_id AND pd.status = 'ACTIVE'
              WHERE p.space_id = s.space_id AND p.department_id IN (
          SELECT u.department_id
          UNION
          SELECT pr.department_id FROM project_membership m JOIN project pr ON pr.public_id = m.project_id
          WHERE m.user_id = u.id AND m.role_in_project = 'MEMBER'
            AND EXISTS (SELECT 1 FROM user_role r WHERE r.user_id = u.id AND r.role = 'TICKET_RESOLVER')))))
```

A document `w` is viewable when `w.status = 'PUBLISHED'` and its Space is Active with an Active Department and (`w.visibility = 'COMPANY_WIDE'` or the Space is viewable). `AccessSql.VIEWABLE_DOCUMENT` wraps this. The user's Departments count only when Active (AC-001.2): the fragment joins the granted Department to `department` with `status = 'ACTIVE'`, so a Deleted Department's permission grants nothing. Copy the fragment as it is.

Knowledge Manager check (`AccessSql.MANAGES_SPACE`): the `space_manager` row with the role and the user Active, the Space Active and its Department Active.

### Request flows

- **Upload**: `extract` reads each multipart file into memory once (10 MB cap), checks name and magic bytes (`%PDF-`; `PK\x03\x04` for DOCX), extracts text and answers. `publish` repeats the checks and extraction, validates titles, then stores each file with `FileStorage.store`, then opens one transaction for the rows and audit entries. If the transaction fails, the service deletes the stored keys (`FileStorage.delete`, errors logged) and rethrows (AC-004.11). After commit, one `TenantJobService.enqueue("wiki-index", documentId)` per document (`TransactionSynchronization.afterCommit`).
- **Indexing** (`WikiIndexJobHandler`, handler type `wiki-index`): load the document; not Published → return (AC-004.16). Split text (`PassageSplitter`), embed in batches of 16 with `EmbeddingClient.embed`, then in one transaction delete old chunks, insert the new ones, set `index_status = 'INDEXED'`. Any `RuntimeException` from the embedding → set `FAILED` in its own transaction, keep no new chunk (AC-004.15). No retry beyond what the worker does.
- **Search** (AC-002.7): embed `q` (catch failure → keyword only, AC-002.8). One query: viewable documents left-joined to the best chunk similarity (`MAX(1 - (c.embedding <=> :vector))` per document), filtered by `search_vector @@ websearch_to_tsquery('simple', :q)` OR similarity ≥ `:minSimilarity`, ordered by `ts_rank_cd(search_vector, query) + COALESCE(similarity, 0)` desc, then `title`, `LIMIT 50`.
- **Permanent delete**: delete row (chunks cascade) and audit in one transaction; `afterCommit` deletes the file; a failure is logged at WARN with the key (AC-005.12).

## Data Model

One changeset `0NN-wiki-tables.sql` (the next free number when the task starts) plus `0NN-wiki-audit-folder-change.sql` adding `FOLDER_CHANGE` to `ck_audit_log_entry_action` the way `027-workspace-audit-department-change.sql` does. Keys follow W12.

```sql
CREATE TABLE space_permission (
    space_permission_id UUID PRIMARY KEY,
    space_id            BIGINT NOT NULL REFERENCES space (space_id),
    department_id       BIGINT REFERENCES department (department_id),
    user_id             UUID REFERENCES app_user (id),
    granted_by          UUID NOT NULL REFERENCES app_user (id),
    granted_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_space_permission_one_grantee CHECK ((department_id IS NULL) <> (user_id IS NULL))
);
CREATE UNIQUE INDEX uq_space_permission_department ON space_permission (space_id, department_id) WHERE department_id IS NOT NULL;
CREATE UNIQUE INDEX uq_space_permission_user ON space_permission (space_id, user_id) WHERE user_id IS NOT NULL;

CREATE TABLE folder (
    folder_id  UUID PRIMARY KEY,
    space_id   BIGINT NOT NULL REFERENCES space (space_id),
    parent_id  UUID REFERENCES folder (folder_id) ON DELETE RESTRICT,
    name       VARCHAR(100) NOT NULL,
    level      SMALLINT NOT NULL CHECK (level BETWEEN 1 AND 3),
    created_by UUID NOT NULL REFERENCES app_user (id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
-- one name per parent, ignoring case; the top level uses a sentinel so NULL parents collide too
CREATE UNIQUE INDEX uq_folder_parent_name ON folder (space_id, COALESCE(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), LOWER(name));

CREATE TABLE wiki_document (
    wiki_document_id UUID PRIMARY KEY,
    space_id         BIGINT NOT NULL REFERENCES space (space_id),
    folder_id        UUID REFERENCES folder (folder_id) ON DELETE RESTRICT,
    title            VARCHAR(200) NOT NULL,
    visibility       VARCHAR(20) NOT NULL CHECK (visibility IN ('DEPARTMENT', 'COMPANY_WIDE')),
    status           VARCHAR(20) NOT NULL CHECK (status IN ('PUBLISHED', 'DELETED')),
    content          TEXT NOT NULL,
    file_key         VARCHAR(255) NOT NULL,
    file_name        VARCHAR(255) NOT NULL,
    file_size        BIGINT NOT NULL,
    content_type     VARCHAR(100) NOT NULL,
    word_count       INTEGER NOT NULL,
    index_status     VARCHAR(20) NOT NULL CHECK (index_status IN ('PENDING', 'INDEXED', 'FAILED')),
    owner_id         UUID NOT NULL REFERENCES app_user (id),
    deleted_by       UUID REFERENCES app_user (id),
    deleted_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    search_vector    TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', title || ' ' || content)) STORED
);
CREATE UNIQUE INDEX uq_wiki_document_published_title
    ON wiki_document (space_id, COALESCE(folder_id, '00000000-0000-0000-0000-000000000000'::uuid), LOWER(title))
    WHERE status = 'PUBLISHED';
CREATE INDEX ix_wiki_document_search ON wiki_document USING GIN (search_vector);
CREATE INDEX ix_wiki_document_space_status ON wiki_document (space_id, status);

CREATE TABLE wiki_chunk (
    wiki_chunk_id    UUID PRIMARY KEY,
    wiki_document_id UUID NOT NULL REFERENCES wiki_document (wiki_document_id) ON DELETE CASCADE,
    position         INTEGER NOT NULL,
    text             TEXT NOT NULL,
    embedding        vector(1024) NOT NULL,
    model            VARCHAR(100) NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_wiki_chunk_position UNIQUE (wiki_document_id, position)
);
```

No vector index: the Wiki of one Workspace holds hundreds of documents; an exact scan is fast (`ponytail:` comment, add HNSW when a Workspace passes ~50,000 chunks). Folder depth is stored (`level`) and recomputed for the moved sub-tree in the same transaction as the move.

Audit target types: `WIKI_FOLDER`, `WIKI_DOCUMENT`, `WIKI_SPACE` (the column is free text, 50 characters).

## Key Decisions

Every decision is in the decisions log with options and reasons. The ones that shape the code:

| Topic | Chosen | Alternatives | Rationale |
|-------|--------|--------------|-----------|
| File types, extraction | PDF and DOCX; PDFBox 3 + `poi-ooxml` (W2, W3) | Tika | Two formats, two direct libraries |
| Upload | Stateless extract, then publish with the files again (W4) | Temporary upload id | No temp storage to clean |
| Indexing | Background job per document, passages ≤ 1,000 chars, ≤ 200 per document, best passage per document (W5 to W7); the Chatbot gets up to 3 nearest passages, at most 3,000 chars, as one source (AC-001.5, KAN-623) | Inline; whole document | AI failures do not fail uploads (GBR-12) |
| Search | Full-text `simple` plus similarity, keyword-only fallback, top 50 (W8, W27) | One of them | Works without AI |
| View rule | One SQL fragment, read-only joins to identity tables; own Department computed (W9 to W11) | Lookup ports in identity | No identity change; one rule |
| Errors | 404 MSG110 for documents, 403 MSG08 for Spaces, 404 MSG04 for unknown Space or folder (W17, W18) | | Hide documents; same as identity's scope checks |
| Download | Stream through the backend (W19) | Signed URL | Permission checked per download |
| Size limit | Keep the global 413 MSG28; `max-request-size` 101 MB (W20, W21) | New handler | No change in `common/exception` |
| Ports | Implemented in wiki, stand-ins deleted (W22, W26) | | Callers declared them for wiki |
| Trash | Passages kept, filtered by status; restore re-indexes only if needed (W28) | Rebuild | No AI call on restore |
| Document type (KAN-374) | One of ten types on `wiki_document.document_type`; AI suggests on extract (title + first 4,000 chars, JSON-schema enum, parallel, 20 s timeout → `OTHER`); KM confirms | Manual pick only; AI assigns after publish with no check | One cheap LLM call per file; a person confirms what drives chunking |
| Chunking (KAN-374) | Worker sends the original file to docling-serve (AI VPS) → Markdown → `TypedChunker` cuts by type; prefix `[type] Title > headings`; ≤ 1,500 chars, ≤ 200; `OTHER` and any docling failure → `PassageSplitter` with the prefix | Heuristics on POI/PDFBox text only; unstructured-api; marker (GPL) | Real headings and tables from DOCX and PDF; the fallback keeps indexing working without docling |
| Retrieval and type (KAN-374) | No filter or ranking by type; the type lives in the passage text | Intent-based routing | No extra LLM call per question; a wrong guess would hide the right document |
| Text cleaning (STORY-008) | `TextCleaner` (wiki, concrete class): text rules (NFC, invisible and control characters, whitespace, hyphenated line ends, table-of-contents lines) on extracted text and on docling Markdown; page headers, footers and numbers per PDF page inside `TextExtractor`; DOCX body only. `MarkdownStripper` on each passage after chunking (body and heading names, not the title); then drop passages with < 10 letters or digits and repeats, then cap 200. Existing documents untouched until re-indexed | Clean before chunking; LLM cleaning | The chunker needs Markdown structure; rules are deterministic and cheap. Decisions: `text-cleaning-decisions.md` |

Decided in planning: the extraction runs in the request thread (at most 10 files of 10 MB); a PDF page count is not limited (`ponytail:` comment, add a page cap if a large PDF times out).

## File Structure

```
backend/src/main/java/vn/tsolve/wiki/
  controller/  WikiBrowseController, WikiDocumentController, WikiFolderController, WikiUploadController,
               WikiTrashController, WikiSpaceSettingsController
  service/     WikiBrowseService, WikiSearchService, WikiFolderService, WikiUploadService, WikiTrashService,
               WikiPermissionService, TextExtractor, PassageSplitter (package-private helpers allowed)
  service/impl/ one *Impl per service interface; WikiIndexJobHandler (TenantJobHandler);
               WikiSourcesImpl (chatbot), WikiSourceRetrievalImpl (triage), WikiDocumentAccessImpl (triage),
               WikiSpaceLookups (ManagedSpaceLookup + ViewableSpaceLookup)
  repository/  AccessRepository (native, read only, holds AccessSql), FolderRepository, WikiDocumentRepository,
               WikiChunkRepository, SpacePermissionRepository, WikiSearchRepository (native)
  entity/      Folder, WikiDocument, WikiChunk, SpacePermission
  dto/         records matching the spec's schemas
backend/src/main/java/vn/tsolve/common/session/lookup/ViewableSpaceLookup.java   (new)
backend/src/main/resources/db/changelog/changes/0NN-wiki-*.sql
frontend/src/features/wiki/  pages (WikiHomePage, WikiDocumentPage, UploadDocumentsPage, SpaceSettingsPage),
               components (FolderTree, FolderModal, DocumentsTable, CompanyWideView, GrantAccessModal, TrashTable),
               hooks, mocks/handlers.ts
```

`TextExtractor` and `PassageSplitter` are concrete classes (one implementation each; no interface).

## External Dependencies

- New Maven dependencies (named for the reviewer, `backend/AGENTS.md`): `org.apache.pdfbox:pdfbox` 3.0.x and `org.apache.poi:poi-ooxml` 5.3.x. Versions pinned in `backend/pom.xml`.
- Existing: pgvector (`vector(1024)`), Ollama bge-m3 via `EmbeddingClient`, JobRunr via `TenantJobService`, Garage via `FileStorage`.

## Edge Cases & Risks

| # | Dimension | Case | Handling | Test target | Severity |
|---|-----------|------|----------|-------------|----------|
| 1 | Access | Deactivated user with an individual permission | Rule requires `u.status = 'ACTIVE'` | AC-001.3 IT | Critical |
| 2 | Access | Ticket Resolver loses the role but keeps a membership | Rule requires the role | AC-001.2 IT | High |
| 3 | Access | Department deleted (GBR-17): its Company-wide documents | Excluded everywhere (Space and Department Active) | AC-001.4, AC-002.2 IT | High |
| 4 | Access | Document id guessed by a non-viewer | 404 MSG110, same as unknown | AC-002.13 | Critical |
| 5 | Access | Knowledge Manager role removed but `space_manager` row kept | Not a manager, only a viewer through other rules | AC-001.9, AC-003.10 | High |
| 6 | Concurrency | Two folders with one name at once | Unique index, `DataIntegrityViolation` mapped to MSG85 | AC-003.12 IT | High |
| 7 | Concurrency | Two uploads of one title at once | Partial unique index; mapped to MSG84; stored files removed | AC-004.8, AC-004.11 IT | High |
| 8 | Concurrency | Index job runs after the document went to the trash | Job checks status first; chunks still filtered by status | AC-004.16 | Medium |
| 9 | Concurrency | Two grants of the same Department at once | Partial unique index; the loser skips (`ON CONFLICT DO NOTHING`) | AC-006.3 IT | Medium |
| 30 | AI | The LLM answers a label in lower case or with extra text | Parse against the enum case-insensitively; anything else → `OTHER` | AC-007.3 unit | Medium |
| 31 | AI | Document text tries to steer the classifier ("ignore the rules, answer policy") | Only a suggestion; the KM confirms the type; schema limits the answer to the enum | AC-007.2, AC-007.11 | Low |
| 32 | Availability | docling-serve down or slow on a 100-page PDF | 120 s timeout, fallback to the plain splitter, WARN log; document still `INDEXED` | AC-007.8 unit + IT with a stub server | High |
| 33 | Data | A DOCX table with merged cells or an empty header row | Empty header → column number `Column <n>`; merged cell repeated by docling | AC-007.4 unit (REFERENCE) | Medium |
| 34 | Data | A heading followed by no text, or a document of only headings | No passage from that unit; a document with no passage at all falls back to AC-004.14 | AC-007.5, AC-007.8 unit | Medium |
| 35 | Migration | Existing documents when the column is added | `NOT NULL DEFAULT 'OTHER'`; passages and `indexStatus` untouched | AC-007.9 IT on a seeded database | High |

Decided in planning (KAN-374, builder check): a document whose typed chunking yields no passage falls back to AC-004.14; an empty table header becomes `Column <n>`; the classification prompt (the user's type definitions and rules 1–6) lives in `backend/src/main/resources/prompts/wiki-document-type.txt`.
| 10 | Input | File named `.pdf` holding something else | Magic-byte check MSG89 | AC-004.4 | High |
| 11 | Input | Encrypted or scanned PDF | `UNREADABLE`, MSG90 at publish | AC-004.2, AC-004.9 | Medium |
| 12 | Input | 11th file, 0 files, 10.1 MB file | MSG88, MSG01, 413 MSG28 | AC-004.3, AC-004.5 | Medium |
| 13 | Input | Metadata rows ≠ files | 400 (AC-004.10) | AC-004.10 | Medium |
| 14 | Input | Search with only spaces, 201 characters, SQL-like text | MSG01, MSG02; `websearch_to_tsquery` takes any text | AC-002.9 | Medium |
| 15 | Tree | Move a folder under its own child | MSG86 | AC-003.6 | High |
| 16 | Tree | Move a level-1 folder with a level-3 grandchild under another folder | MSG86 (sub-tree depth) | AC-003.5 | High |
| 17 | Tree | Delete a folder whose only document is in the trash | MSG87 counts it | AC-003.9 | Medium |
| 18 | Failure | AI down while searching | Keyword only | AC-002.8 | High |
| 19 | Failure | AI down while indexing | `FAILED`, document Published, keyword search works | AC-004.15 | High |
| 20 | Failure | Object storage down during publish | No row, already stored files deleted | AC-004.11 | High |
| 21 | Failure | Object storage delete fails after permanent delete | Row gone, WARN log | AC-005.12 | Low |
| 22 | State | Restore when the title is taken twice | " (restored 2)" | AC-005.6 | Medium |
| 23 | State | Restore with a 200-character title | Base shortened | AC-005.6 | Low |
| 24 | State | Trash action on a Published document, or delete on a trashed one | 404 MSG110 | AC-005.9 | Medium |
| 25 | Privacy | Citation of a document that was revoked | `unavailable` returns it (MSG110 in Chatbot) | AC-001.6 | High |
| 26 | Privacy | AI Solution Suggestion must never see Department documents | Retrieval filters `COMPANY_WIDE` | AC-001.7 | Critical |
| 27 | Performance | 10 × 10 MB upload sent twice | `max-request-size` 101 MB; memory bounded by the request | W21 | Low |
| 28 | Performance | 200 passages × bge-m3 on CPU | Background job; batches of 16 | AC-004.14 | Medium |
| 29 | Tenancy | Request bound to Workspace A | Only A's database (platform tenant layer) | Non-Functional 5, after Task 6 | Medium |
| 30 | Concurrency | Restore races with an upload or another restore of the same title | The update hits `uq_wiki_document_published_title`; 409 MSG84, the document stays in the trash; no retry (W31) | AC-005.17 IT | Medium |
| 31 | Input | DOCX zip bomb | POI `ZipSecureFile` defaults kept (inflate ratio, entry size); the extractor maps its exception to `UNREADABLE` | AC-004.2 | Medium |
| 32 | Input | Stored file name with CR/LF or non-ASCII on download | `Content-Disposition` built with Spring `ContentDisposition` (RFC 5987 `filename*`), CR/LF removed | AC-002.12 | Medium |
| 33 | Input | Browser sniffs a downloaded file as HTML | Download answers `X-Content-Type-Options: nosniff` | AC-002.12 | Low |

Risk: two blockers outside wiki, `FileStorage` (KAN-96) and `TenantContext` (platform Task 6). Tasks 1 and 2 do not need them; tasks that store files start once KAN-96 is merged and use a test fake of `FileStorage` until Task 6 binds a tenant.

## Confluence source (STORY-009, KAN-509)

Spec: STORY-009 (AC-009.1 to AC-009.22) · Decisions C0 to C9: `confluence-source-decisions.md` · Branch `feat/KAN-509-wiki-confluence-source` · Tasks 24 to 29.

### Flow

```
Knowledge Manager ──PUT confluence-link──► WikiConfluenceServiceImpl ──GET space──► ConfluenceClient ──Basic──► https://{site}/wiki/api/v2
                                              │ stores wiki_confluence_link (token via TokenCipher), audit LINK
                                              └ after commit: reserve + enqueue
JobRunr recurring "wiki-confluence-sync" (every WIKI_CONFLUENCE_SYNC_INTERVAL) ─► per Active Workspace ─► reserve each linked Space
POST confluence-sync ────────────────────────────────────────────────────────► reserve (no-op if QUEUED/RUNNING) → 202
WikiConfluenceSyncJobHandler (TenantJobHandler, recordId = link id)
  1. read every page + ancestors' restrictions into memory (no DB writes)        ── any failure → FAILED, documents untouched (AC-009.14)
  2. one transaction: lock the link row (gone or other id → store nothing, AC-009.15); create / update / mark notAtSource / accessUnmapped;
     delete passages of newly accessUnmapped documents; SUCCEEDED; audit SYNC if anything changed
  3. after commit: enqueue WikiIndexJobHandler for every created or changed document that is not accessUnmapped
```

### Data model

- `wiki_confluence_link`: `id` (uuid, pk), `space_id` (unique, fk `space`), `space_key` (varchar 255; unique per Workspace database), `account_email` (varchar 255), `api_token_encrypted` (text), `linked_by`, `linked_at`, `sync_state` (`IDLE`, `QUEUED`, `RUNNING`), `sync_reserved_at`, `last_sync_at`, `last_sync_result` (`SUCCEEDED`, `FAILED`), `last_sync_error_code` (varchar 64).
- `wiki_document` gains `source` (`UPLOAD`, `CONFLUENCE`; existing rows `UPLOAD`), `source_page_id`, `source_url`, `source_modified_at`, `source_author`, `not_at_source` (default false), `access_unmapped` (default false); unique (`space_id`, `source_page_id`) where `source_page_id` is not null; `owner_id`, `file_key`, `file_name`, `file_size`, `content_type` become nullable with a check that they are set when `source = 'UPLOAD'`.
- The view rule `AccessSql` gains: `access_unmapped` → only the Space's Knowledge Managers (AC-009.11); `WikiSources`, `WikiSourceRetrieval`, `WikiDocumentAccess.available` and `WikiDocumentTitles` add `not_at_source = false AND access_unmapped = false` (AC-009.9, AC-009.11).

### Key decisions

| Topic | Chosen | Alternatives | Rationale |
|-------|--------|--------------|-----------|
| Storage XHTML to text (AC-009.7, C9) | `org.jsoup:jsoup` in `ConfluenceStorageText` | JDK XML parser; ADF body with `AdfTextExtractor` | User decision 17/12: tolerates malformed XHTML, `ac:`/`ri:` tags and HTML entities; the spec names the storage format |
| HTTP client | Spring `RestClient` built per run with Basic auth, 10 s connect / 30 s read timeout, GET only | Reuse `JiraClient` | Different base path and credential; `JiraClient` holds the Jira App token |
| Recurring sync (AC-009.5) | One JobRunr recurring job like `JiraSyncRegistration`, iterating `WorkerTenantService.activeWorkspaceIds()` and reserving each linked Space with an Active Space and Department | One recurring job per Space | No job to add or remove on link and unlink |
| One run per Space (AC-009.5, AC-009.6) | Conditional `UPDATE … SET sync_state = 'QUEUED' WHERE sync_state = 'IDLE'`; a reservation older than 2 × the interval is taken over | A run table like identity's | One row per Space already exists |
| All-or-nothing run (AC-009.14) | Read everything first, write in one transaction | Write page by page | A failure keeps every document as it was |
| Unlink during a run (AC-009.15) | The job locks the link row `FOR UPDATE` and checks the id it was queued with before writing | Cancel the JobRunr job | A re-link gets a new id, so an old run never writes into it |
| Read-only Space (AC-009.12) | `WikiSpaceWriteGuard.requireWritable(spaceId)` called first by folder, upload, publish and trash services → 409 MSG06 | A filter on URLs | Services already load the Space; one call per write path |
| Interval (AC-009.5) | `WIKI_CONFLUENCE_SYNC_INTERVAL` bound to a `@Validated` record, `@Min(15)`, default 60 | | Start-up fails naming the variable |

Decided in planning (builder check): the space id is read with `GET /wiki/api/v2/spaces?keys={key}` (an empty list is `FORBIDDEN`), pages with `GET /wiki/api/v2/spaces/{id}/pages?status=current&body-format=storage&limit=50` following `_links.next`, author names with v1 `GET /wiki/rest/api/user/bulk` (v2 has only a POST); ancestors follow `parentId` among the pages read, and `GET /wiki/api/v2/{type}/{id}/ancestors` once per run for a parent outside them; restrictions with `GET /wiki/api/v2/{type}/{id}/restriction-state` (`VIEW_RESTRICTED`), each content read once per run, an embed counting as restricted (KAN-697, BUG-687: Atlassian removed the v1 space endpoint); the error code of AC-009.13 is one of `NO_SITE`, `UNAUTHORIZED`, `FORBIDDEN`, `UNREACHABLE`, `PAGE_UNREADABLE`; a sync reads at most 5,000 pages (`shortcut:` comment, raise when a Space needs more). Every query that joins `app_user` on `owner_id` (today `WikiSearchRepository`) becomes a LEFT JOIN, the owner name falling back to `source_author`, so Confluence documents (no Owner) stay listed and searchable; indexing a Confluence document never reads storage, since type `OTHER` takes the plain splitter on `content`.

### File structure

```
backend/src/main/java/vn/tsolve/wiki/
  controller/ WikiConfluenceController            (4 endpoints)
  service/    WikiConfluenceService, ConfluenceClient, ConfluenceStorageText, WikiSpaceWriteGuard
  service/impl/ WikiConfluenceServiceImpl, WikiConfluenceSyncJobHandler, WikiConfluenceSyncRegistration
  entity/     WikiConfluenceLink   · repository/ WikiConfluenceLinkRepository
  dto/        LinkWikiConfluenceRequest, ReplaceWikiConfluenceCredentialRequest, WikiConfluenceLink
backend/src/main/resources/db/changelog/changes/0NN-wiki-confluence-source.sql   (next free number)
frontend/src/features/wiki/components/ConfluenceLinkPanel.tsx (+ test); pages SpaceSettingsPage, WikiHomePage, WikiDocumentPage; WikiPreview
```

### External dependencies

- New Maven dependency: `org.jsoup:jsoup` (latest 1.x, pinned in `backend/pom.xml`; named for the reviewer, `backend/AGENTS.md`).
- Confluence Cloud REST API v2 (and v1 `user/bulk`) of the Workspace's site (`JiraServiceAccount.current()`), GET only. Tests use WireMock; no real Atlassian account.
- Already present: `TokenCipher`, `AuditService`, JobRunr, `WikiIndexJobHandler`, `TextCleaner`. `KNOWLEDGE_SOURCE_CHANGE` and its Audit Log label (AC-009.21) are already merged (KAN-499, changeset 060).

### Edge cases & risks

| # | Dimension | Case | Handling | Test target | Severity |
|---|-----------|------|----------|-------------|----------|
| C1 | Security | Token in logs, answers, exceptions | Never in DTOs or `toString`; WARN logs Space id, key, status, error class only; `TokenCipher` errors carry no cause | AC-009.1, AC-009.14 unit + log capture | Critical |
| C2 | Access | Restricted page or restricted ancestor | `accessUnmapped`; KM-only view; passages deleted, never indexed | AC-009.10, AC-009.11 IT | Critical |
| C3 | Access | Restriction removed later | Mark cleared, document indexed again | AC-009.10 IT | High |
| C4 | Concurrency | Unlink while a run is reading | Run finds no link row (or another id) and stores nothing | AC-009.15 IT | High |
| C5 | Concurrency | Sync now twice, or recurring + Sync now | Second reservation is a no-op, 202 | AC-009.6 IT | High |
| C6 | Concurrency | Worker crash leaves `RUNNING` | Taken over after 2 × interval | AC-009.5 unit | Medium |
| C7 | Availability | Confluence 5xx or timeout mid-pagination | FAILED, `UNREACHABLE`, documents unchanged | AC-009.14 IT (WireMock) | High |
| C8 | Availability | Token expired after link | FAILED `UNAUTHORIZED`; KM replaces it (AC-009.22) | AC-009.14, AC-009.22 | Medium |
| C9 | Data | Page moved out of the space, then back | `notAtSource`, then cleared and updated | AC-009.9 IT | Medium |
| C10 | Data | Title > 200 chars, empty body, macro-only body | Cut to 200; empty text → `INDEXED` with no passages (AC-008.9) | AC-009.7 unit | Medium |
| C11 | Data | Same Confluence key linked to a second Space; Space not empty | 409 MSG06 | AC-009.3, AC-009.4 IT | Medium |
| C12 | Write | Upload, folder, trash or publish on a linked Space | 409 MSG06 from the guard | AC-009.12 IT per endpoint | High |
| C13 | Migration | Existing documents | `source = 'UPLOAD'`, flags false; nothing re-indexed | changeset IT | High |

## Confluence page tree and page selection (STORY-009, KAN-698, KAN-699)

Spec: AC-009.23 to AC-009.31 · Decisions C10 to C14: `confluence-source-decisions.md` · Tasks 33 and 34. Where this section differs from "Confluence source" above, this section holds (`notAtSource` no longer exists).

| Topic | Chosen | Alternatives | Rationale |
|-------|--------|--------------|-----------|
| Where the tree is stored | The existing `folder` table with `source_content_id` and `access_unmapped` | A separate tree table | Folder list, document list and web app work unchanged |
| Reading titles and parents above a page | `GET /wiki/api/v2/{type}/{id}` once per content that is not among the pages read, walking up `parentId` | `/{id}/ancestors` | `ancestors` answers ids and types only; the single read has title and parent for all five types |
| Level | Check `level <= 3` only when `source_content_id` is null | Drop the check | Other Spaces keep three levels in the database (Non-Functional 3) |
| Equal names | The unique folder name and unique published title apply to T-Solve's own folders and uploads only | Add a suffix | Identity is the Confluence id; titles cut to 200, or swapped between two pages in one run, would break the index |
| Write order in one transaction | Folders top-down, documents, delete documents, delete folders | | `parent_id` and `folder_id` are `ON DELETE RESTRICT` |
| Folder author | The Knowledge Manager who linked the Space (`linked_by`) | Nullable `created_by` | No schema change |

Edge cases: a page restricted above its folder hides the whole branch from other users (AC-009.24, Critical); a failed read keeps folders and documents (AC-009.25, High); a page that becomes a parent moves into its own new folder without being indexed again (AC-009.8, Medium); a content without a title is a folder named "Untitled" (Low).

Decided in planning: the changeset deletes the documents marked `not_at_source` and drops the column in one step, because without the column they would count as live pages.
