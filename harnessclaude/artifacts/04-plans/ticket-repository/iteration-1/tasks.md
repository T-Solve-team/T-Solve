---
module: ticket-repository
date: 2026-11-07
total_tasks: 43
owner: Dev
---

# Tasks: ticket-repository — Iteration 1 (KAN-45 Jira import)

Spec: `artifacts/03-modules/ticket-repository/spec.md`
Design: `artifacts/04-plans/ticket-repository/iteration-1/design.md` (Master: `artifacts/04-plans/ticket-repository/design.md`)

Paths are relative to the repo root. `T` = `backend/src/main/java/vn/tsolve/ticket`, `TT` = `backend/src/test/java/vn/tsolve/ticket`,
`F` = `frontend/src/features/ticket-import`. Every test method name cites its AC id (`…_AC_001_2`). Test files of this
module are named `Jira*`, `*Draft*` or live under `jira/` (module.md `paths`), so trace can tell them from the CSV
tests of `import-ticket-list`, which use the same AC ids.

Order: Tasks 1–4 and 7 need nothing else. Tasks 5, 6, 8 and 9 start after the `import-ticket-list` features
`import-type-upload`, `preview-fill-solution`, `import-type-confirm`, `row-solution-popup` and
`fill-solution-screen` of PR #110 are done.

## Task 1: OpenAPI contract for Jira import and Drafts

**Story:** STORY-001, STORY-002, STORY-003, STORY-004
**Feature:** jira-import-contract
**Description:** Replace the separate Jira preview endpoints added first (issues, issue, solutions, remove-issues, finish and their schemas) by the shape of the spec's Interface Contracts: `POST /imports/jira` (`projectId` UUID) returning `ImportPreviewResponse`; `POST …/draft`, `GET /imports/drafts`, `DELETE /imports/drafts/{previewId}`; `ImportPreviewResponse` + `source`, `resolvedFrom`, `resolvedTo`, `draftSavedAt`, nullable `fileName`; `ImportPreviewRowResponse` + `sourceUrl`, `comments`; `ImportResultResponse` + `notice`. Regenerate the client.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`
- Modify: `frontend/src/shared/api/generated/**` (generated only)
**Dependencies:** none
**Estimated size:** small

---

## Task 2: Schema, entities, Draft-aware repositories, Project Jira key

**Story:** STORY-001, STORY-004
**Feature:** jira-import-schema
**Description:** Liquibase `009-ticket-jira-import.sql` as the design's Data Model. `ImportPreview`: `resolvedFrom`, `resolvedTo`, `moreAvailable`, `draftSavedAt`, a Jira factory, `saveAsDraft(Instant)`; `ImportPreviewRow`: `sourceUrl`, `comments` (JSONB list of `IssueComment`) and a Jira constructor. `ImportPreviewRepository`: `deleteByOwner` and `findIdsCreatedBefore` skip Drafts, `findDraftsByOwner` newest first. `ProjectService.findJiraProjectKey(UUID)`. Testcontainers IT for the partial unique index, the Draft-aware queries and the JSONB round trip.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/009-ticket-jira-import.sql`, `T/dto/IssueComment.java`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `T/entity/ImportPreview.java`, `T/entity/ImportPreviewRow.java`, `T/repository/ImportPreviewRepository.java`, `backend/src/main/java/vn/tsolve/project/service/ProjectService.java`, `backend/src/main/java/vn/tsolve/project/service/impl/ProjectServiceImpl.java`
- Test: `TT/repository/ImportDraftRepositoryIT.java` (AC-004.6)
**Dependencies:** none
**Estimated size:** medium

---

## Task 3: Jira client — `JiraIssueSource` and `JiraRestIssueSource`

**Story:** STORY-001
**Feature:** jira-issue-source
**Description:** Port `JiraIssueSource.resolvedIssues(projectKey, from, to)` returning issues oldest first page by page (`JiraIssue`: key, summary, description text, assignee, resolvedAt, url, comments). `JiraRestIssueSource` with `RestClient` (10 s / 30 s, basic auth), `search/jql` + `nextPageToken`, extra comment pages, Vietnam-time re-check, `AdfText`. `JiraProperties` (no defaults, trailing slash trimmed, non-https rejected). Any 4xx/5xx, timeout or missing config → `JiraUnavailableException` whose message holds only status / error type. Keys in `application.yml` and `.env.example`. Tests with `MockRestServiceServer` (Edge 1, 2, 4, 5, 16).
**Files:**
- Create: `T/service/JiraIssueSource.java`, `T/service/JiraIssue.java`, `T/jira/JiraRestIssueSource.java`, `T/jira/JiraProperties.java`, `T/jira/AdfText.java`, `T/exception/JiraUnavailableException.java`
- Modify: `backend/src/main/resources/application.yml`, `.env.example`
- Test: `TT/jira/JiraRestIssueSourceTest.java`, `TT/jira/AdfTextTest.java`
**Dependencies:** none
**Estimated size:** medium

---

## Task 4: Pull from Jira — service and endpoint

**Story:** STORY-001
**Feature:** jira-pull
**Description:** `JiraImportService.pull(user, projectId, from, to)` per the design's Pull flow (MSG01 / MSG39 first, 403, Jira key or MSG50, duplicate filter per page, 100 + MSG35, scan cap, MSG04, replace the non-Draft preview, preview + Needs Solution rows in one transaction after the Jira calls; Failed batch + MSG50 on `JiraUnavailableException`). `JiraImportController` `POST /api/v1/imports/jira`, PM role.
**Files:**
- Create: `T/service/JiraImportService.java`, `T/service/impl/JiraImportServiceImpl.java`, `T/controller/JiraImportController.java`, `T/dto/JiraPullRequest.java`
- Modify: `T/service/impl/ImportBatchRecorder.java`, `T/dto/ImportPreviewResponse.java` and its mapper
- Test: `TT/service/impl/JiraImportServiceImplTest.java` (AC-001.1…AC-001.10), `TT/controller/JiraImportControllerTest.java`
**Dependencies:** Task 2, Task 3
**Estimated size:** medium

---

## Task 5: Jira preview through the CSV preview endpoints

**Story:** STORY-002
**Feature:** jira-preview
**Description:** Make the rows list, row detail, fill-solution and remove-rows of `import-ticket-list` serve a `JIRA_IMPORT` preview like a `WITHOUT_SOLUTION` one; row detail returns `sourceUrl` and `comments`; the preview response carries source, dates and MSG35. Tests on the Jira paths only (the CSV tests stay as they are).
**Files:**
- Modify: `T/service/impl/ImportPreviewServiceImpl.java`, `T/dto/ImportPreviewRowResponse.java`, `T/mapper/ImportPreviewMapper.java`
- Test: `TT/service/impl/JiraPreviewServiceTest.java` (AC-002.1…AC-002.5, AC-002.7…AC-002.9)
**Dependencies:** Task 4, `import-ticket-list` `preview-fill-solution`
**Estimated size:** small

---

## Task 6: Finish — Confirm of a Jira preview

**Story:** STORY-003
**Feature:** jira-finish
**Description:** In `ImportConfirmServiceImpl`, for `JIRA_IMPORT`: skip Valid rows whose key is now a Ticket (`notice` MSG38 with count and keys; all skipped → Completed batch with 0), retry once after a unique violation (Edge 6), Ticket source `JIRA_IMPORT`, title cut to 200 (Edge 13), Draft deleted with the preview. The Needs Solution check (`MSG_NEW_4`), MSG40 / 403 order, the lock, the Failed batch and the event stay as `import-ticket-list` has them. IT for the concurrency cases (Edge 6, 7) and a Draft of an inactive Project (Edge 11).
**Files:**
- Modify: `T/service/impl/ImportConfirmServiceImpl.java`, `T/dto/ImportResultResponse.java`
- Test: `TT/service/impl/JiraFinishTest.java` (AC-003.1…AC-003.10), `TT/service/impl/JiraFinishIT.java`
**Dependencies:** Task 4, `import-ticket-list` `import-type-confirm`
**Estimated size:** medium

---

## Task 7: Drafts — save, list, reopen, delete

**Story:** STORY-004
**Feature:** jira-drafts
**Description:** `ImportDraftService`: save (`saveAsDraft`, no validation, MSG41, same Draft on save again), list the caller's Drafts newest first, delete (404 for another user's or a CSV preview). Reopen is `GET /imports/previews/{previewId}`. `ImportDraftController`.
**Files:**
- Create: `T/service/ImportDraftService.java`, `T/service/impl/ImportDraftServiceImpl.java`, `T/controller/ImportDraftController.java`, `T/dto/ImportDraftSummary.java`, `T/dto/DraftSavedResponse.java`
- Test: `TT/service/impl/ImportDraftServiceImplTest.java` (AC-004.1…AC-004.5, AC-004.7), `TT/controller/ImportDraftControllerTest.java`
**Dependencies:** Task 2
**Estimated size:** small

---

## Task 8: Web — Import Tickets: Jira tab and Drafts list

**Story:** STORY-001, STORY-004
**Feature:** jira-import-tickets-page
**Description:** Enable the Jira tab of `ImportTicketsPage` (D13 of `import-ticket-list` showed it disabled): Project select, Resolved from / to with MSG01 / MSG39, Pull from Jira → Import Preview; MSG04, MSG50 inline. Drafts list (Open, Delete with MSG42). MSW handlers.
**Files:**
- Create: `F/components/JiraPullForm.tsx`, `F/components/DraftsList.tsx`, `F/components/JiraPullForm.test.tsx`, `F/components/DraftsList.test.tsx`
- Modify: `F/pages/ImportTicketsPage.tsx`, `F/mocks/handlers.ts`
**Dependencies:** Task 1
**Estimated size:** medium

---

## Task 9: Web — Import Preview and popup for a Jira preview

**Story:** STORY-002, STORY-003, STORY-004
**Feature:** jira-import-preview-page
**Description:** `ImportPreviewPage` for a Jira preview: Summary with the date range and MSG35, Finish label and its disabled state (AC-002.10), MSG38 notice after Finish, Save as draft (MSG41), Cancel / leave with MSG37 (AC-002.11), 404 → back to Import Tickets (Edge 10). Popup: comments and the Jira link. Fill solution with MSG36 is the shared KAN-31 one.
**Files:**
- Modify: `F/pages/ImportPreviewPage.tsx`, `F/components/ImportTicketPreviewModal.tsx`, `F/mocks/handlers.ts`
- Test: `F/pages/JiraImportPreviewPage.test.tsx`
**Dependencies:** Task 1, Task 8, `import-ticket-list` `row-solution-popup`, `fill-solution-screen`
**Estimated size:** medium

---

## Task 10: Trace and end-to-end check

**Story:** STORY-001, STORY-002, STORY-003, STORY-004
**Feature:** jira-import-verify
**Description:** `bun harnessclaude/hooks/sdd.ts trace ticket-repository` shows a test for every AC; `mvn verify` and the frontend checks pass; one manual run against a real Jira site (service account scoped token, `JIRA_CLOUD_ID` in `.env`): pull a small range, write a Solution, Finish, and a Draft round trip — recorded in the session log.
**Files:**
- Test: none new (fill gaps found by `trace`)
**Dependencies:** Task 1–9, Task 11
**Estimated size:** small

---

## Task 11: Jira client — scoped token through the API gateway, and 429 / 503 retry

**Story:** STORY-001
**Feature:** jira-gateway-auth
**Description:** Change D2 of 2026-11-07 (RESEARCH-003). `JiraRestIssueSource`: base URL `https://api.atlassian.com/ex/jira/{cloudId}`, `Authorization: Bearer {token}`, no email; issue link stays `{siteUrl}/browse/{key}` (AC-001.12). Settings `JIRA_SITE_URL` (https only, trailing slash trimmed), `JIRA_CLOUD_ID`, `JIRA_API_TOKEN`; any of them empty → not configured (MSG50). Retry each GET on 429, or 503 with `Retry-After`, waiting `Retry-After` ≤ 5 s (429 without it = 1 s), at most 2 retries; above 5 s or still failing → `JiraUnavailableException` as today (AC-001.11, AC-001.7). Sleep through an injectable hook so tests run without waiting. Replace `JIRA_EMAIL` with `JIRA_CLOUD_ID` in `.env.example` with a comment on where to find the cloud id (`https://<site>.atlassian.net/_edge/tenant_info`). Existing `JiraRestIssueSourceTest` cases move to the gateway URL and Bearer header.
**Files:**
- Modify: `T/client/JiraRestIssueSource.java`, `.env.example`
- Test: `TT/client/JiraRestIssueSourceTest.java` (AC-001.7, AC-001.11, AC-001.12)
**Dependencies:** Task 3
**Estimated size:** small

## Task 12: Pull deadline — 60 s for every Jira call of one pull

**Story:** STORY-001
**Feature:** jira-pull-deadline
**Description:** Change of 2026-11-08 (PR #166 review, BUG-189). `JiraImportServiceImpl.read` sets one deadline, now + 60 s, and passes it with every page to `JiraIssueSource.resolvedIssues`. `JiraRestIssueSource` (now given the `Clock`) starts no request and waits for no retry past it, and throws `JiraUnavailableException("The pull took more than 60 seconds")`, so the pull answers MSG50 with a Failed batch as in AC-001.7 (AC-001.13). A request already running at the deadline still ends at its read timeout.
**Files:**
- Modify: `T/service/JiraIssueSource.java`, `T/client/JiraRestIssueSource.java`, `T/service/impl/JiraImportServiceImpl.java`
- Test: `TT/client/JiraRestIssueSourceTest.java`, `TT/service/impl/JiraImportServiceImplTest.java` (AC-001.13)
**Dependencies:** Task 11
**Estimated size:** small

## Task 13: Ticket status model — one state machine for submit, review and import

**Story:** STORY-005
**Feature:** ticket-status-model
**Description:** KAN-132, master design "Change 2026-11-13". `TicketStatus.canMoveTo` with the AC-005.1 table;
`Ticket.moveTo(to, at)` throws `BusinessRuleException("MSG06")` on a forbidden change; `applyReview` goes through it.
New `TicketTransitions.move(tickets, to, at)`: check all, then move all, then publish one `TicketsPublishedEvent`
(to PUBLISHED) or new `TicketsUnpublishedEvent` (to UNPUBLISHED) with every id. `TicketDecisionServiceImpl.decide`
uses it, so review Approve publishes `TicketsPublishedEvent`. Bulk SQL (expiry, send back) and import Finish unchanged.
**Files:**
- Create: `T/service/impl/TicketTransitions.java`, `T/event/TicketsUnpublishedEvent.java`
- Modify: `T/entity/TicketStatus.java`, `T/entity/Ticket.java`, `T/service/impl/TicketDecisionServiceImpl.java`, `T/event/TicketsPublishedEvent.java`
- Test: `TT/entity/TicketStatusTest.java` (AC-005.1 every one of the 36 pairs, AC-005.2 `Ticket.imported`),
  `TT/service/impl/TicketTransitionsTest.java` (AC-005.3 mixed batch → MSG06 and no status changed, AC-005.4 one
  event with all ids, AC-005.5 one unpublished event, no event for REJECTED/CHANGES_REQUESTED); existing
  `review/TicketDecisionIT` and `ImportConfirm*` tests stay green.
**Dependencies:** none
**Estimated size:** small

## Task 14: Manual entry contract

**Story:** STORY-006
**Feature:** manual-ticket-contract
**Description:** KAN-133, master design "Change 2026-11-14". In `frontend/openapi/tsolve-api.yaml` (tag `import`):
`POST /imports/manual` (`ManualTicketRequest` → 201 `ImportResultResponse`; 400 with `fieldErrors`, 403, 404, 409),
`POST /imports/manual/drafts` (`ManualTicketRequest` → `DraftSavedResponse`; 403, 404),
`GET /imports/manual/drafts/{previewId}` (→ `ManualTicketDraft`; 403, 404); the `source` enum of
`ImportDraftSummary` gains `MANUAL`. Field shapes as in the spec's Interface Contracts. Run `npm run generate:api`
and keep the generated client. Backend DTO records match the schema.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`
- Create: `T/dto/ManualTicketRequest.java`, `T/dto/ManualTicketDraft.java`
**Dependencies:** none
**Estimated size:** small

## Task 15: Save a manual ticket

**Story:** STORY-006
**Feature:** manual-ticket-create
**Description:** Master design "Change 2026-11-14" (Save, Writer). `ManualTicketController.create` +
`ManualTicketService.create(TSolveUser, ManualTicketRequest)`. Validation reports every invalid field at once
(AC-006.3–AC-006.6); 409 MSG31 on a taken Ticket ID, also on a unique-violation race (AC-006.7); 403 MSG08
(AC-006.8); Published Ticket + approve decision + Completed MANUAL batch + MSG32 (AC-006.1); one
`TicketsPublishedEvent` (AC-006.2). `Ticket.writerId` insertable and set. `draftId` is Task 16 — ignore it here.
**Files:**
- Create: `T/controller/ManualTicketController.java`, `T/service/ManualTicketService.java`,
  `T/service/impl/ManualTicketServiceImpl.java`
- Modify: `T/entity/Ticket.java`
- Test: `TT/service/impl/ManualTicketServiceImplTest.java` (AC-006.1–AC-006.8),
  `TT/controller/ManualTicketControllerIT.java` (AC-006.1, AC-006.3, AC-006.7, AC-006.8 over HTTP with the real DB)
**Dependencies:** Task 14
**Estimated size:** medium

## Task 16: Manual entry Drafts

**Story:** STORY-006
**Feature:** manual-ticket-drafts
**Description:** Master design "Change 2026-11-14" (Drafts). `POST /imports/manual/drafts` creates or updates (by
`draftId`) a Manual Draft, checks only the Project, answers MSG41 (AC-006.9, AC-006.10);
`GET /imports/manual/drafts/{id}` (AC-006.11); `create` with `draftId` deletes the Draft in its transaction and keeps
it on any rejection (AC-006.12); 404 MSG04 for another user's, a missing or a non-Manual Draft (AC-006.13).
`ImportDraftServiceImpl.list` and `delete` accept MANUAL; a CSV preview stays 404.
**Files:**
- Modify: `T/controller/ManualTicketController.java`, `T/service/ManualTicketService.java`,
  `T/service/impl/ManualTicketServiceImpl.java`, `T/service/impl/ImportDraftServiceImpl.java`,
  `T/entity/ImportPreview.java`, `T/entity/ImportPreviewRow.java`
- Test: `TT/service/impl/ManualTicketDraftTest.java` (AC-006.9–AC-006.13), extend `ManualTicketControllerIT`
  (save draft → list shows MANUAL → reopen → save → Draft gone)
**Dependencies:** Task 15
**Estimated size:** medium

## Task 17: Manual entry tab

**Story:** STORY-006
**Feature:** manual-entry-tab
**Description:** Master design "Change 2026-11-14" (Web app). Enable the Manual entry tab of `ImportTicketsPage`
with `ManualEntryForm`; the tab and the Draft come from `?tab=manual&draftId=N`; `DraftsList` labels MANUAL
"Manual" and opens it on that tab. MSW handlers and data for the three endpoints. Server `fieldErrors` shown under
each field with the input kept (AC-006.14).
**Files:**
- Create: `F/components/ManualEntryForm.tsx`, `F/components/ManualEntryForm.test.tsx`
- Modify: `F/pages/ImportTicketsPage.tsx`, `F/pages/ImportTicketsPage.test.tsx`, `F/components/DraftsList.tsx`,
  `F/api/**` (API helpers, if the feature keeps them there), `F/mocks/handlers.ts`, `F/mocks/data.ts`
- Test: `ManualEntryForm.test.tsx` (AC-006.9, AC-006.11, AC-006.14 — test names cite the ids)
**Dependencies:** Task 14 (Tasks 15–16 only for a live run)
**Estimated size:** medium

## Task 18: Evidence contract and schema

**Story:** STORY-006
**Feature:** manual-evidence-contract
**Description:** Master design "Change 2026-11-14 (2)". `frontend/openapi/tsolve-api.yaml`: `createManualTicket` and
`saveManualTicketDraft` take `multipart/form-data` (part `entry` = `ManualTicketRequest` as JSON, part `files` =
array of binary, 0–5); `ManualTicketRequest` gains `keepEvidenceIds` (uuid[], optional); `ManualTicketDraft`
gains `evidence` (array of `{ evidenceId uuid, fileName, fileSize int64 }`, required, may be empty); 503 on both.
`npm run generate:api`. New Liquibase changeset: `evidence.storage_key`, table `import_preview_evidence`. Backend
DTO changes (`ManualTicketRequest.keepEvidenceIds`, `ManualTicketDraft.evidence` + record `ManualEvidence`) and
entities (`TicketEvidence` gets a constructor and `storage_key`; new `ImportPreviewEvidence` + repository).
Existing callers compile; frontend compiles (the form may send an empty `files` for now).
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**`, `T/dto/ManualTicketRequest.java`, `T/dto/ManualTicketDraft.java`, `T/entity/TicketEvidence.java`
- Create: `backend/src/main/resources/db/changelog/changes/NNN-manual-entry-evidence.sql` (+ master include), `T/dto/ManualEvidence.java`, `T/entity/ImportPreviewEvidence.java`, `T/repository/ImportPreviewEvidenceRepository.java`
**Dependencies:** none
**Estimated size:** small

## Task 19: Store Evidence on save and Save as draft

**Story:** STORY-006
**Feature:** manual-evidence-backend
**Description:** Master design "Change 2026-11-14 (2)" (Flow, Reopen). Controller takes multipart. File rules
(AC-006.16, AC-006.17), store outside the transaction, compensate on failure (AC-006.20), 503 MSG06 when storage is
missing or failing (AC-006.21), Evidence rows on save (AC-006.15) and on Save as draft (AC-006.18), dropped Draft
files deleted after commit and on Draft delete (AC-006.19), reopen lists Evidence (AC-006.18).
**Files:**
- Modify: `T/controller/ManualTicketController.java`, `T/service/ManualTicketService.java`, `T/service/impl/ManualTicketServiceImpl.java`, `T/service/impl/ImportDraftServiceImpl.java`
- Create: `T/exception/StorageUnavailableException.java` (if no fitting base/exception exists)
- Test: `TT/service/impl/ManualTicketEvidenceTest.java` (AC-006.15–AC-006.21, FileStorage mocked), extend `TT/controller/ManualTicketControllerIT.java` (multipart save with a mocked `FileStorage` bean: Evidence rows with storage keys; MSG34/MSG72 400; 503 without storage)
**Dependencies:** Task 18
**Estimated size:** medium

## Task 20: Evidence on the Manual entry tab

**Story:** STORY-006
**Feature:** manual-evidence-tab
**Description:** Master design "Change 2026-11-14 (2)" (Web app). Kit component `shared/ui/EvidenceUpload` (FE Lead
review); `ManualEntryForm` Evidence field, multipart send, kept Draft files, `files` field errors; MSW handlers
accept multipart and return Draft evidence (AC-006.22, AC-006.18 on screen).
**Files:**
- Create: `frontend/src/shared/ui/EvidenceUpload/EvidenceUpload.tsx`, `index.ts`, `EvidenceUpload.test.tsx`
- Modify: `frontend/src/shared/ui/index.ts`, `F/components/ManualEntryForm.tsx`, `F/components/ManualEntryForm.test.tsx`, `F/mocks/handlers.ts`
- Test: `ManualEntryForm.test.tsx` (AC-006.22, AC-006.18), `EvidenceUpload.test.tsx`
**Dependencies:** Task 18
**Estimated size:** medium

## Task 21: Date range on Import Batches

**Story:** STORY-007
**Feature:** import-batch-date-range
**Description:** KAN-134, master design "Change 2026-11-14: Import History and Ticket Detail" (Date range, D25).
Changeset `032-ticket-import-batch-date-range.sql` adds `import_batch.date_from` / `date_to` (DATE, nullable).
`ImportBatch` maps them; `completed(…)` / `failed(…)` take them. Jira Finish (Completed and Failed) passes the
preview's `resolvedFrom` / `resolvedTo`; `ImportBatchRecorder.recordJiraFailed` takes the pull request's range; CSV
and Manual pass null (AC-007.8).
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/032-ticket-import-batch-date-range.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `T/entity/ImportBatch.java`,
  `T/service/impl/ImportBatchRecorder.java`, `T/service/impl/JiraImportServiceImpl.java`,
  `T/service/impl/ImportConfirmServiceImpl.java`, `T/service/impl/ManualTicketServiceImpl.java`
- Test: `TT/service/impl/ImportHistoryDateRangeIT.java` (AC-007.8: Jira Finish Completed and Failed carry the range,
  a failed pull carries the request's range, CSV and Manual batches keep none); existing `ImportConfirm*`,
  `Jira*` and `Manual*` tests stay green.
**Dependencies:** none
**Estimated size:** small

## Task 22: Import History API

**Story:** STORY-007
**Feature:** import-history-api
**Description:** Master design "Change 2026-11-14: Import History and Ticket Detail" (Shape, Query, Filters, Error
code). OpenAPI first: `GET /imports/history` (tag `import`, operationId `getImportHistory`, query `projectId`,
`source`, `dateFrom`, `dateTo`, `Page`, `Size`; 200 `ImportHistoryPage`, 400, 403) and the schemas
`ImportHistoryPage`, `ImportHistoryItem` of the spec's Interface Contracts; `npm run generate:api`. Then
`ImportHistoryController` (PM guard), `ImportHistoryService` + impl, the native page and count query in
`ImportBatchRepository` (managed Projects through `project_membership`, legacy hex Project ids, `app_user` name or the
stored value, newest first), MSG code extraction, Vietnam-time date filter, `from > to` → 400 MSG39.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (generated only),
  `T/repository/ImportBatchRepository.java`
- Create: `T/controller/ImportHistoryController.java`, `T/service/ImportHistoryService.java`,
  `T/service/impl/ImportHistoryServiceImpl.java`, `T/dto/ImportHistoryItem.java`, `T/dto/ImportHistoryQuery.java`
- Test: `TT/service/impl/ImportHistoryServiceImplTest.java` (AC-007.3 name or raw value, AC-007.4 MSG code only,
  AC-007.6 MSG39), `TT/controller/ImportHistoryControllerIT.java` with the real DB (AC-007.1 only managed Projects,
  newest first, paging; AC-007.2 every field incl. Department and legacy hex Project id; AC-007.3; AC-007.5 each
  filter, 23:30 Vietnam time on `dateTo`, unmanaged `projectId` → empty page; AC-007.6; AC-007.7 TR → 403)
**Dependencies:** Task 21
**Estimated size:** medium

## Task 23: Import History screen

**Story:** STORY-007
**Feature:** import-history-page
**Description:** Master design "Change 2026-11-14: Import History and Ticket Detail" (Web app, Import History).
Replace the placeholder `ImportHistoryPage` with the filters (Project, Source, Date range) and the server-paged
table of AC-007.9 through the generated `useGetImportHistory`; "Date range / file" column (Jira range, CSV file
name); empty page → MSG04 (AC-007.10). MSW handler and data for `GET /imports/history`.
**Files:**
- Modify: `F/pages/ImportHistoryPage.tsx`, `F/mocks/handlers.ts`, `F/mocks/data.ts`
- Test: `F/pages/ImportHistoryPage.test.tsx` (AC-007.9 columns, Jira range vs CSV file name, filters sent as query
  params; AC-007.10 MSG04 — test names cite the ids)
**Dependencies:** Task 22 (Task 22's generated client; the backend only for a live run)
**Estimated size:** medium

## Task 24: Ticket Detail visibility and fields

**Story:** STORY-008
**Feature:** ticket-detail-scope
**Description:** Master design "Change 2026-11-14: Import History and Ticket Detail" (Ticket Detail). Extends
`ticket-review` code (D29, owner Phạm Tùng Dương). OpenAPI `ReviewTicketDetail` + optional nullable `department`
`{id, name}`, `resolvedDate`, `sourceLink`, and 403 on `getReviewTicketDetail`; `npm run generate:api`.
`ReviewReadController.detail` guard → `hasAnyRole(TICKET_RESOLVER, PROJECT_MANAGER)`.
`TicketRepository.findPlacement`; `TicketReviewReadServiceImpl.detail` applies AC-008.1–AC-008.5 in the design's
order with `ScopeAccessService.canAccessDepartment` and answers `AccessDeniedException` (403 MSG08);
`TicketReviewView.Detail` + `Department`, `resolvedDate`, `sourceLink` filled by `TicketReviewMapper` (AC-008.6);
`Ticket` maps `source_link` and `ImportConfirmServiceImpl.toTicket` copies the Jira row's `sourceUrl` (AC-008.7).
`canDecide` unchanged. Update the `ReviewDecisionApiIT` assertions that change (design Risks).
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (generated only),
  `backend/src/main/java/vn/tsolve/review/controller/ReviewReadController.java`, `T/service/TicketReviewReadService.java`,
  `T/service/impl/TicketReviewReadServiceImpl.java`, `T/dto/TicketReviewView.java`, `T/mapper/TicketReviewMapper.java`,
  `T/repository/TicketRepository.java`, `T/entity/Ticket.java`, `T/service/impl/ImportConfirmServiceImpl.java`,
  `T/service/impl/ManualTicketServiceImpl.java` (passes a null source link, if `Ticket.imported` changes signature),
  `backend/src/test/java/vn/tsolve/review/ReviewDecisionApiIT.java`
- Test: `TT/service/impl/TicketDetailVisibilityTest.java` (AC-008.1–AC-008.5 with mocks: TR of the Department, TR of
  another Department, writer of a pending ticket, PM of the Project, PM of the Department but not the Project,
  Employee-only caller, inactive Department, no Project row, unknown id), `TT/controller/TicketDetailIT.java` with the
  real DB (AC-008.1, AC-008.3, AC-008.4, AC-008.5 over HTTP; AC-008.6 the three fields and `canDecide`; AC-008.7 a
  Jira Finish stores the issue link); `CrossModuleIsolationIT` and the other `review/` tests stay green.
**Dependencies:** none
**Estimated size:** medium

## Task 25: Ticket Detail screen

**Story:** STORY-008
**Feature:** ticket-detail-page
**Description:** Master design "Change 2026-11-14: Import History and Ticket Detail" (Web app, Ticket Detail).
`ReviewTicketContent` shows Department, Resolved date and Source link (http/https only as a link, new tab,
`rel="noopener noreferrer"`; anything else as text) and the review due date only while `PENDING_REVIEW`.
`ReviewTicketDetail` shows MSG08 inline with no content on 403; other failures keep `ErrorState` and the global
MSG06 toast. Decision buttons unchanged.
**Files:**
- Modify: `frontend/src/features/review/components/ReviewTicketContent.tsx`,
  `frontend/src/features/review/components/ReviewTicketDetail.tsx`
- Test: `frontend/src/features/tickets/pages/TicketDetailPage.test.tsx` (AC-008.8 fields, `javascript:` link as
  text, https link attributes; AC-008.9 due date only for PENDING_REVIEW; AC-008.10 403 → MSG08 and no content, 500 →
  MSG06 toast — test names cite the ids); the existing `ReviewTicketDetail.test.tsx` stays green.
**Dependencies:** Task 24 (its generated client; the backend only for a live run)
**Estimated size:** small

## Task 26: Unpublish / re-publish contract

**Story:** STORY-009
**Feature:** ticket-publication-contract
**Description:** KAN-136, master design "Change 2026-11-15" (Contract). In `frontend/openapi/tsolve-api.yaml`, tag
`review`: `POST /api/v1/reviews/unpublish` (operationId `unpublishTickets`) and `POST /api/v1/reviews/republish`
(`republishTickets`), request `ApproveTicketsRequest`, 200 `ReviewDecisionResult`, responses 400, 401, 403, 404, 409
as `sendBackTickets`; the description names the status rule and MSG06 / MSG04 / MSG08. Run `npm run generate:api`
and keep the generated client.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (generated only)
**Dependencies:** none
**Estimated size:** small

## Task 27: Unpublish / re-publish on the backend

**Story:** STORY-009
**Feature:** ticket-publication
**Description:** Master design "Change 2026-11-15" (Service, Controller, Data). `TicketDecisionService.unpublish` /
`republish` through one private `changePublication` in `TicketDecisionServiceImpl`: ids → lock → scope →
`TicketTransitions.move` → `ReviewDecisionRecord` (`UNPUBLISH` / `REPUBLISH`) → audit (`UNPUBLISH` / `PUBLISH`).
`ReviewDecisionRecord.Decision` + the two values; changeset `0NN-review-decision-publication.sql` widens
`ck_review_decision` (with rollback) and is included in the master changelog. Two `@PostMapping`s in
`ReviewDecisionController`.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0NN-review-decision-publication.sql`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `T/entity/ReviewDecisionRecord.java`,
  `T/service/TicketDecisionService.java`, `T/service/impl/TicketDecisionServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/review/controller/ReviewDecisionController.java`
- Test: `TT/service/impl/TicketPublicationTest.java` (AC-009.1, AC-009.2 incl. due date / feedback untouched and the
  event of AC-005.4 / AC-005.5, AC-009.3 every wrong status and a mixed batch, AC-009.4, AC-009.5, AC-009.7),
  `TT/controller/TicketPublicationIT.java` (over HTTP with the real DB: AC-009.1 and AC-009.2 round trip with the
  stored decision and audit rows, AC-009.3 second unpublish → 409, AC-009.5 other Project and Removed Project → 403,
  AC-009.6 Ticket Resolver → 403). Test names cite the AC ids.
**Dependencies:** Task 13 (done); Task 26 for the names only
**Estimated size:** small

## Task 28: Unpublish / Re-publish buttons on Ticket Detail

**Story:** STORY-009
**Feature:** ticket-publication-buttons
**Description:** Master design "Change 2026-11-15" (Web app). `TicketPublicationActions` above `ReviewTicketDetail`
in `TicketDetailPage`: Unpublish for a Published ticket, Re-publish for an Unpublished one, only for the Project
Manager of the Project of the ticket; `ConfirmDialog` MSG21 (danger) / MSG23; MSG22 / MSG24 on success; on success or
error invalidate the detail, Ticket List and Review History queries. `ReviewTicketDetail` is not changed.
**Files:**
- Create: `frontend/src/features/tickets/components/TicketPublicationActions.tsx`,
  `frontend/src/features/tickets/components/TicketPublicationActions.test.tsx`
- Modify: `frontend/src/features/tickets/pages/TicketDetailPage.tsx`
- Test: `TicketPublicationActions.test.tsx` (AC-009.8 button, MSG21, cancel sends nothing, confirm → request + MSG22;
  AC-009.9 the same for Re-publish with MSG23 / MSG24; no button for a Ticket Resolver, the PM of another Project or
  another status; AC-009.10 a 409 shows the error and refetches the detail)
**Dependencies:** Task 26 (Task 27 only for a live run)
**Estimated size:** small

## Task 29: One `ticket_decision` table

**Story:** STORY-010
**Feature:** ticket-decision-table
**Description:** KAN-137, master design "Change 2026-11-15 (2)" (data model, changeset steps 1–2, code, reads).
Preconditions (risk review): `DashboardRepository.java` and `DashboardOutcomesIT.java` are listed in this module's
`paths` (design E6); #234, #235, #236 and #241 are merged (done); the work follows #248 (KAN-136, changeset 037, merged)
and is one pull request of its own. New changeset renames `review_decision` to
`ticket_decision`, copies the import decisions in with `CASE decision WHEN 'APPROVE' THEN 'APPROVED' ELSE decision
END` (an unknown value must fail on the CHECK) and drops `ticket_import_decision` (AC-010.1,
AC-010.2, AC-010.6). One entity `TicketDecision` and one `TicketDecisionRepository`; imports write
`approvedByImport` (AC-010.3), review writes the reviewer id (AC-010.4). Review History, the writer's email and the
dashboard `decisions` query also require `ticket.source = 'SOLUTION_FORM'` (AC-010.5). After rebasing on `main`,
grep `backend/src` for `review_decision`, `ticket_import_decision`, `ReviewDecisionRecord` and
`TicketReviewDecision`: only applied changesets may still name them (design E2).
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/NNN-ticket-decision.sql` (next free number),
  `T/entity/TicketDecision.java`, `T/repository/TicketDecisionRepository.java`
- Delete: `T/entity/ReviewDecisionRecord.java`, `T/entity/TicketReviewDecision.java`, `T/entity/ReviewDecision.java`,
  `T/repository/ReviewDecisionRecordRepository.java`, `T/repository/TicketReviewDecisionRepository.java`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `T/repository/TicketRepository.java`,
  `T/service/impl/ImportConfirmServiceImpl.java`, `T/service/impl/ManualTicketServiceImpl.java`,
  `T/service/impl/TicketDecisionServiceImpl.java`, `T/service/impl/TicketReviewReadServiceImpl.java`,
  `T/service/impl/ReviewNotificationServiceImpl.java`, `T/event/ReviewFeedbackDecidedEvent.java` (javadoc),
  `backend/src/main/java/vn/tsolve/analytics/repository/DashboardRepository.java`
- Test: new `TT/repository/TicketDecisionMigrationIT.java` (AC-010.1; AC-010.2 seeded review and import rows keep
  ticket, time, feedback, id / reviewer id / sign-in name, import value APPROVED; AC-010.6 both rejections) and
  `TT/repository/TicketDecisionReadsIT.java` (AC-010.4 through `TicketDecisionService`; AC-010.5: Review History,
  writer email and dashboard figures with one import decision present); AC-010.3 in
  `TT/service/impl/ImportConfirmIT.java`, `JiraFinishIT.java` and `TT/controller/ManualTicketControllerIT.java`.
- Test (table and type names only): `TT/service/impl/ImportConfirmServiceImplTest.java`, `JiraFinishTest.java`,
  `ManualTicketDraftTest.java`, `ManualTicketServiceImplTest.java`, `backend/src/test/java/vn/tsolve/review/**`
  (`ReviewDecisionApiIT`, `ReviewExpiryIT`, `ReviewHistoryApiIT`, `ReviewQueueEventsIT`, `ReviewStorageIT`,
  `SendBackApiIT`, `TicketDecisionIT`), `analytics/DashboardOutcomesIT.java`, `search/embedding/TicketEmbeddingIT.java`,
  `search/list/repository/TicketListRepositoryIT.java`, `search/query/repository/TicketRankingRepositoryIT.java`,
  `worker/service/impl/ReviewNotificationIT.java`, and from KAN-134–KAN-136 `TT/controller/ImportHistoryControllerIT.java`,
  `TicketPublicationIT.java`, `TT/service/impl/ImportHistoryDateRangeIT.java`, `ManualTicketEvidenceTest.java`,
  `TicketDetailVisibilityTest.java`, `TicketPublicationTest.java`
**Dependencies:** none
**Estimated size:** large

## Task 30: Drop the unused Solution tables and the `knowledge` package

**Story:** STORY-010
**Feature:** drop-legacy-solution-tables
**Description:** Master design "Change 2026-11-15 (2)" (changeset step 3, dead code). A second new changeset drops
`solution_source`, `solution_approval`, `reuse_record`, `solution` and `resolved_ticket_snapshot` without `CASCADE`;
the package `vn.tsolve.knowledge` is deleted, so nothing answers under `/api/solutions` (AC-010.7). README's four
`/api/solutions` rows go. Before merge, the pull request records the row counts of the five tables in each deployed
database (risk review): the drop cannot be undone.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/NNN-drop-legacy-solution-tables.sql` (next free number)
- Delete: `backend/src/main/java/vn/tsolve/knowledge/**` (6 files)
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `README.md` (shared file)
- Test: extend `TT/repository/TicketDecisionMigrationIT.java` (AC-010.7: none of the five tables exists; no handler
  mapping starts with `/api/solutions`)
**Dependencies:** Task 29 (same test class and changelog order)
**Estimated size:** small

---

## Task 31: The pull reads the Workspace's Jira service account (KAN-345)

**Story:** STORY-001
**Feature:** jira-import-workspace-account
**Description:** `JiraRestIssueSource` takes `JiraServiceAccount` (tracker port, implemented by workspace) instead of the
three `JIRA_*` values; each `resolvedIssues` call reads `current()` once, refuses an empty account with MSG50 before any
call (AC-001.14), and sends the token as Bearer to `https://api.atlassian.com/ex/jira/{cloudId}` with the account's site
URL for the issue links (AC-001.12). Retries, budget and mapping stay (AC-001.7, AC-001.11, AC-001.13). Remove the env
variables from `.env.example` and `infra/staging.env.example`. BUG-308 row → Fixed.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/ticket/client/JiraRestIssueSource.java`, `.env.example`, `infra/staging.env.example`, `docs/bug-log.md`
- Test: `backend/src/test/java/vn/tsolve/ticket/client/JiraRestIssueSourceTest.java` (AC-001.12, AC-001.14, BUG-308)
**Dependencies:** workspace Task 10 (KAN-344, merged)
**Estimated size:** small

---

## Task 32: Symptoms and Scope optional in Fill solution and manual entry (KAN-474)

**Story:** STORY-002, STORY-006
**Feature:** optional-solution-sections
**Description:** AC-002.4, AC-006.3 (2026-11-27). Only Root cause and Resolution steps are required. `ticket.symptoms`
and `ticket.scope` become nullable (new forward-only changeset); a blank Symptoms, Workaround or Scope is stored as
null. `FillSolutionRequest` and `ManualTicketRequest` drop `@NotBlank` on symptoms and scope; OpenAPI marks them
nullable/optional. Web app: Fill solution popup and manual entry require only Root cause and Resolution steps; the
review screen hides an empty section.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/0xx-ticket-optional-sections.sql`
- Modify: `backend/src/main/java/vn/tsolve/ticket/dto/FillSolutionRequest.java`, `ManualTicketRequest.java`, `entity/Ticket.java`, `service/impl/ManualTicketServiceImpl.java`, `service/impl/ImportPreviewServiceImpl.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/ticket-import/components/SolutionFormModal.tsx`, `ManualEntryForm.tsx`, `frontend/src/features/review/components/ReviewTicketContent.tsx`
- Test: `FillSolutionRequestTest`/`ImportPreviewServiceImplTest`, `ManualTicketServiceImplTest`, a migration IT, web tests of the two forms and the review screen
**Dependencies:** none
**Estimated size:** medium

---

# Issue Assist redesign — Solution scope, Needs update, Update Solution (KAN-514, WP-15)

Design: master design section "Change 2026-12-07"; planning decisions T1–T9 are for the PO to decide. Tests of
Tasks 33–38 live under `TT/assist/` (added to module.md `paths`), because `import-ticket-list` uses the same AC ids
011–013. Order: Task 33 first; Tasks 34, 35 and 36 after it, in any order; Task 37 after 34–36; Task 38 after 36 and 37.
ticket-review Tasks 25–30 (WP-16) depend on Task 33 and call Task 36's `onVersionRejected`.

---

## Task 33: Schema and state machine for scope, versions and Needs update

**Story:** STORY-005, STORY-010, STORY-011, STORY-013
**Feature:** issue-assist-ticket-schema
**Description:** Changeset of the design's "Data model" (T1–T3): `solution_scope`, `version`, `replaces_ticket_id`,
`update_assignee_id`, nullable required sections with the Draft CHECK, `uq_ticket_ticket_id_version`, the partial
index of open versions, `import_preview_row.has_security_level`, `ticket_report`, decision values NEEDS_UPDATE and
STILL_RIGHT, audit action `SOLUTION_UPDATE`. `TicketStatus` gains DRAFT and NEEDS_UPDATE with the moves of the design;
`TicketSource.UPDATE`; `TicketDecision.Decision` gains NEEDS_UPDATE and STILL_RIGHT; `AuditAction.SOLUTION_UPDATE`;
`TicketTransitions` publishes `TicketsNeedUpdateEvent`. The "taken" checks keep counting every version (AC-013.2);
the readers by Ticket ID take the highest version (T6). OpenAPI: `TicketStatus` gains DRAFT and NEEDS_UPDATE, the
source gains UPDATE; regenerate the client.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/060-ticket-issue-assist.sql` (next free number at merge), `T/entity/SolutionScope.java`, `T/event/TicketsNeedUpdateEvent.java`
- Modify: `db.changelog-master.xml`, `T/entity/Ticket.java`, `TicketStatus.java`, `TicketSource.java`, `TicketDecision.java`, `ImportPreviewRow.java`, `T/service/impl/TicketTransitions.java`, `T/repository/TicketRepository.java` (`findStatusByTicketId`, `findExistingTicketIds`), `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java`, `frontend/openapi/tsolve-api.yaml`
- Test: `TT/assist/TicketIssueAssistMigrationIT.java` (AC-011.1, AC-013.1: defaults on existing rows, unique per (Ticket ID, version), Draft CHECK), `TT/assist/TicketStatusAssistTest.java` (AC-005.1 new moves, AC-012.8 event), `TT/assist/TicketIdTakenIT.java` (AC-013.2; T6 highest version)
**Dependencies:** none
**Estimated size:** medium

---

## Task 34: Solution scope on import and on Ticket Detail

**Story:** STORY-011
**Feature:** solution-scope
**Description:** A Jira pull asks for the `security` field and stores `has_security_level` on each row (AC-011.2);
Finish saves PROJECT for such a row, DEPARTMENT otherwise; CSV and manual entry save DEPARTMENT (AC-011.3).
`Ticket.widenScope()` refuses a PROJECT Ticket with MSG06 (AC-011.4; ticket-review calls it). Ticket Detail returns
`solutionScope` (AC-011.5) and the web app shows "Department", "Whole company" or "This Project only" (AC-011.6).
Ticket Detail access stays AC-008.1 (T9).
**Files:**
- Modify: `T/client/JiraRestIssueSource.java`, `T/service/JiraIssue.java`, `T/service/impl/JiraImportServiceImpl.java`, `ImportConfirmServiceImpl.java`, `TicketReviewReadServiceImpl.java`, `T/entity/Ticket.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/review/components/ReviewTicketDetail.tsx`
- Create: `frontend/src/features/tickets/components/SolutionScopeTag.tsx`
- Test: `TT/assist/SolutionScopeImportIT.java` (AC-011.2, AC-011.3), `TT/assist/SolutionScopeTicketTest.java` (AC-011.4), `TT/assist/SolutionScopeDetailIT.java` (AC-011.5), `SolutionScopeTag.test.tsx` (AC-011.6)
**Dependencies:** Task 33
**Estimated size:** medium

---

## Task 35: Report outdated or wrong, and Needs update on Ticket Detail

**Story:** STORY-009, STORY-012
**Feature:** needs-update-report
**Description:** `POST /api/v1/tickets/{ticketId}/reports` (roles Ticket Resolver, Project Manager): reason check 400,
404, access 403, status 409, then in one transaction the report, the move to Needs update and a NEEDS_UPDATE
decision; 201 (AC-012.1–012.3). Moves by other modules go through `TicketTransitions` with one decision per Ticket
(AC-012.4). Ticket Detail returns a Needs update Ticket to the same people with its reports (AC-012.5). Unpublish also
takes a Needs update Ticket (AC-009.1). Web: `NeedsUpdateWarning` with the reports (AC-012.6) and
`ReportOutdatedButton` with its dialog (AC-012.7).
**Files:**
- Create: `T/controller/TicketReportController.java`, `T/service/TicketReportService.java`, `T/service/impl/TicketReportServiceImpl.java`, `T/entity/TicketReport.java`, `T/repository/TicketReportRepository.java`, `T/dto/TicketReportRequest.java`, `frontend/src/features/tickets/components/NeedsUpdateWarning.tsx`, `ReportOutdatedButton.tsx`
- Modify: `T/service/impl/TicketDecisionServiceImpl.java` (unpublish from Needs update), `TicketReviewReadServiceImpl.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/review/components/ReviewTicketDetail.tsx`
- Test: `TT/assist/TicketReportApiIT.java` (AC-012.1–AC-012.5, AC-009.1), `TT/assist/TicketReportServiceTest.java` (AC-012.4), `NeedsUpdateWarning.test.tsx` (AC-012.6), `ReportOutdatedButton.test.tsx` (AC-012.7)
**Dependencies:** Task 33
**Estimated size:** medium

---

## Task 36: Update Solution — start, save, submit, abandon, rejected version

**Story:** STORY-009, STORY-013
**Feature:** update-solution-backend
**Description:** `UpdateSolutionController` and `UpdateSolutionService` of the design: start (AC-013.3, 013.4; T2 race
→ 409), save without required sections (AC-013.5), submit with the section check to Pending review (AC-013.6), abandon
deletes the Draft and returns the old Ticket to Needs update (AC-013.7, T4), `onVersionRejected` for ticket-review
(AC-013.8), the replaced Ticket stays Unpublished (AC-013.9), access and wrong-status refusals (AC-013.10, 013.11), one
`SOLUTION_UPDATE` audit entry per operation with both ids and no text (AC-013.17, T5). Re-publish refuses a Ticket
with a Published or open newer version (AC-009.2).
**Files:**
- Create: `T/controller/UpdateSolutionController.java`, `T/service/UpdateSolutionService.java`, `T/service/impl/UpdateSolutionServiceImpl.java`, `T/dto/TicketDraftRequest.java`, `T/dto/TicketVersionCreated.java`
- Modify: `T/entity/Ticket.java` (`newVersion`), `T/repository/TicketRepository.java`, `T/service/impl/TicketDecisionServiceImpl.java` (republish), `frontend/openapi/tsolve-api.yaml`
- Test: `TT/assist/UpdateSolutionApiIT.java` (AC-013.3–AC-013.7, AC-013.10, AC-013.11, AC-013.17), `TT/assist/UpdateSolutionServiceTest.java` (AC-013.8, AC-013.9), `TT/assist/UpdateSolutionRaceIT.java` (AC-013.4 two starts at once), `TT/assist/RepublishReplacedIT.java` (AC-009.2)
**Dependencies:** Task 33
**Estimated size:** large

---

## Task 37: Versions and replaced-by on Ticket Detail

**Story:** STORY-013
**Feature:** solution-versions-detail
**Description:** Ticket Detail returns `version`, `replacesTicketId`, `replacedByTicketId` and `versions` (id, version,
status, writer, created time; oldest first; only those the caller may open) (AC-013.12). Web: `VersionList` and
`VersionCompare` with the word diff of T7 (AC-013.15); `ReplacedByNotice` "Replaced by version N" with its link and no
Re-publish button (AC-013.16).
**Files:**
- Create: `frontend/src/shared/lib/wordDiff.ts`, `frontend/src/features/tickets/components/VersionList.tsx`, `VersionCompare.tsx`, `ReplacedByNotice.tsx`
- Modify: `T/service/impl/TicketReviewReadServiceImpl.java`, `T/repository/TicketRepository.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/review/components/ReviewTicketDetail.tsx`, `frontend/src/features/tickets/components/TicketPublicationActions.tsx`
- Test: `TT/assist/TicketVersionsDetailIT.java` (AC-013.12), `wordDiff.test.ts`, `VersionCompare.test.tsx` (AC-013.15), `ReplacedByNotice.test.tsx` (AC-013.16)
**Dependencies:** Tasks 34, 35, 36
**Estimated size:** medium

---

## Task 38: Update Solution on screen — button and Draft editor

**Story:** STORY-013
**Feature:** update-solution-web
**Description:** `UpdateSolutionButton` on Ticket Detail while the Ticket is in Needs update, the caller is allowed by
D47 and no version is open (AC-013.13); it starts the update and opens `/tickets/:ticketId/edit` (T8) with the copied
fields and, beside them, the old Ticket's reports. The editor offers Save, Submit and Abandon (with confirmation);
after Submit it shows the Ticket as Pending review (AC-013.14). MSW handlers and fixtures for a Draft and a chain of
two versions.
**Files:**
- Create: `frontend/src/features/tickets/components/UpdateSolutionButton.tsx`, `frontend/src/features/tickets/pages/TicketDraftEditorPage.tsx`
- Modify: `frontend/src/features/tickets/routes.ts`, `frontend/src/features/tickets/mocks/handlers.ts`, `ticket-data.ts`, `frontend/src/features/review/components/ReviewTicketDetail.tsx`
- Test: `UpdateSolutionButton.test.tsx` (AC-013.13), `TicketDraftEditorPage.test.tsx` (AC-013.14)
**Dependencies:** Tasks 36, 37
**Estimated size:** medium

---

# Solution uses, scope-aware Ticket Detail, audit action rename (KAN-514, Change 2026-12-08 of the spec)

Design: master design section "Change 2026-12-09"; planning decisions U1–U6 are for the PO to decide. Tests live under
`TT/assist/`. Order: Task 39 first; Task 40 after it; Task 41 after Task 40 and after the tracker publishes
`IssueClosedEvent` (U4).

---

## Task 39: Ticket Detail follows the Solution scope; audit action SOLUTION_VERSION_CHANGE

**Story:** STORY-008, STORY-013
**Feature:** scope-aware-ticket-detail
**Description:** New `TicketOpenAccess.mayOpen(accountId, ticket)` (U1) with the three scope branches of AC-008.1 and
the Department of the Ticket's Project read at every call (D54); `TicketReviewReadServiceImpl.detail` and
`visibleVersions` use it, and so does `TicketReportServiceImpl.report`, whose Department-only copy of the rule goes
(AC-012.1, AC-012.3; Task 35 review). `mayOpen` also lets the writer of an open new version (D49) read the Ticket it
replaces (AC-008.2 of 09/12; Task 38 review): the update assignee then reads the old Ticket's reports in the Draft editor. Changeset of U6 (part of `078-ticket-solution-use.sql`, or its own if Task 40 lands later):
`SOLUTION_UPDATE` → `SOLUTION_VERSION_CHANGE` in the CHECK and in existing audit rows, detail key `operation` → `step`;
`AuditAction` and `UpdateSolutionServiceImpl` follow (CREATE, SAVE, SUBMIT, ABANDON) (AC-013.17). OpenAPI text and the
generated client follow.
**Files:**
- Create: `T/service/TicketOpenAccess.java`, `T/service/impl/TicketOpenAccessImpl.java`, `backend/src/main/resources/db/changelog/changes/078-ticket-solution-use.sql`
- Modify: `db.changelog-master.xml`, `T/service/impl/TicketReviewReadServiceImpl.java`, `T/service/impl/TicketReportServiceImpl.java`, `T/service/impl/UpdateSolutionServiceImpl.java`, `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java`, `frontend/openapi/tsolve-api.yaml`
- Test: `TT/assist/TicketOpenAccessTest.java` (AC-008.1: DEPARTMENT allowed / refused, COMPANY any Department, PROJECT Resolver, PM, outsider), `TT/assist/ScopeTicketDetailIT.java` (AC-008.1 through `GET /tickets/{id}`; AC-008.2: the writer of the open new version reads the old Ticket, and loses it once that version is Published or Rejected), `TT/assist/TicketReportApiIT.java` (AC-012.1 / AC-012.3: COMPANY ticket from another Department → 201, PROJECT ticket by a Department Resolver outside the Project → 403), `SolutionScopeDetailIT.java` (invert or drop `keepsDepartmentAccessRuleForCompanyScopeTicketDetail_AC_011_5`), `TT/assist/UpdateSolutionAuditIT.java` (AC-013.17 action and `step`), `TT/assist/AuditActionRenameMigrationIT.java` (U6: an old row is relabelled)
**Dependencies:** Task 33
**Estimated size:** medium

---

## Task 40: Solution uses — record, read, count, gap link

**Story:** STORY-014
**Feature:** solution-uses
**Description:** Table `solution_use` of the design (AC-014.7). `SolutionUseServiceImpl` implements
`SolutionUseRecorder.recordResolverUse` (Ticket by id or `public_id`, U2; status Published or Needs update else
`SolutionNotUsableException`; `TicketOpenAccess.mayOpen` else `ScopeAccessDeniedException`; upsert of U3) (AC-014.1,
014.2), `SolutionUses.forIssues` (Resolver uses only, `public_id`) (AC-014.4) and `GapSolutionLinks.solution`
(AC-014.6). Ticket Detail returns `useCount` (U5) and the web app shows "Used N times" (AC-014.5). The stand-ins of
dashboard-audit and knowledge-gap give way to these beans (`@ConditionalOnMissingBean` on their side).
**Files:**
- Create: `T/service/SolutionUseRecorder.java`, `T/service/SolutionUses.java`, `T/service/SolutionUse.java`, `T/service/impl/SolutionUseServiceImpl.java` (also implements knowledge-gap's own port `vn.tsolve.knowledgegap.service.GapSolutionLinks`, which it reads through `ObjectProvider`; no second interface — user decision 10/12), `T/entity/SolutionUseEntry.java`, `T/repository/SolutionUseRepository.java`, `T/exception/SolutionNotUsableException.java`
- Modify: `078-ticket-solution-use.sql` (the table), `T/service/impl/TicketReviewReadServiceImpl.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/review/components/ReviewTicketDetail.tsx`
- Test: `TT/assist/SolutionUseRecorderIT.java` (AC-014.1, AC-014.2, U3 replace), `TT/assist/SolutionUsesIT.java` (AC-014.4), `TT/assist/SolutionUseCountIT.java` (AC-014.5), `TT/assist/GapSolutionLinksIT.java` (AC-014.6), `TT/assist/SolutionUseMigrationIT.java` (AC-014.7: columns, unique issue key, no text column), `ReviewTicketDetail.test.tsx` (AC-014.5 "Used N times")
**Dependencies:** Task 39
**Estimated size:** medium

---

## Task 41: Automatic use from the tracker's "issue closed"

**Story:** STORY-014
**Feature:** solution-uses-tracker
**Description:** `SolutionUseTrackerListener` on the tracker's `IssueClosedEvent` (U4), after its commit, in a new
transaction: outcome SOLVED_AUTOMATICALLY with a `bestTicketId` → one use with no Account, `ON CONFLICT DO NOTHING`
(AC-014.3); other outcomes, no `bestTicketId` or a Ticket that no longer exists → nothing stored. Blocked until the
tracker publishes the event (tracker TR8; proposed shared change of this pull request).
**Files:**
- Create: `T/service/impl/SolutionUseTrackerListener.java`
- Modify: `T/service/impl/SolutionUseServiceImpl.java` (automatic insert), `T/repository/SolutionUseRepository.java`
- Test: `TT/assist/SolutionUseTrackerListenerIT.java` (AC-014.3: stored once, an existing Resolver use kept, other outcomes ignored)
**Dependencies:** Task 40; tracker `IssueClosedEvent`
**Estimated size:** small

---

# Solution Form tickets follow the issue's security level (BUG-495, KAN-537, Change 2026-12-16 of the spec)

Design: master design section "Change 2026-12-16" (decisions V1–V5, edge cases W1–W8). Branch
`fix/KAN-537-jira-app-solution-security-level`. Order: Task 42 → jira-app Task 42 → Task 43.

---

## Task 42: Read an issue's security level; the submission carries the scope

**Story:** STORY-011
**Feature:** solution-form-scope
**Description:** The port `IssueSecurityLevels` and its REST client (V1, V2), and `SolutionScope solutionScope` in
`SolutionFormSubmission`, written by the insert and only narrowed by the resubmit `UPDATE` (V3; AC-011.3, AC-011.7).
Until jira-app Task 42, `JiraAppSolutionServiceImpl` passes DEPARTMENT, which is today's behaviour.
**Files:**
- Create: `T/service/IssueSecurityLevels.java`, `T/client/JiraRestIssueSecurityLevels.java`
- Modify: `T/dto/SolutionFormSubmission.java`, `T/repository/TicketRepository.java` (`insertSolutionFormTicket`, `resubmitSolutionFormTicket`), `T/service/impl/SolutionFormTicketServiceImpl.java`, `backend/src/main/java/vn/tsolve/jiraapp/service/impl/JiraAppSolutionServiceImpl.java`
- Test: `TT/client/JiraRestIssueSecurityLevelsTest.java` (level, no level, 401 / 403 / 404 / 429 / 5xx, timeout, no account, body without `fields`, bad key never sent, no token in the log), `TT/assist/SubmittedSolutionScopeIT.java` (AC-011.3 PROJECT and DEPARTMENT stored; AC-011.4 a PROJECT Solution Form ticket is not widened by an approval for the whole company; AC-011.7 narrowed, and W2 never widened), and the callers of the changed signatures: `SolutionFormTicketServiceImplTest`, `SolutionFormTicketIT`, `TicketIdTakenIT`, `NotificationSenderPortsIT`, `JiraAppSolutionServiceImplTest`
**Dependencies:** Task 34
**Estimated size:** medium

---

## Task 43: Correct the scope of the stored tickets once

**Story:** STORY-011
**Feature:** solution-scope-correction
**Description:** The worker job of V4 and V5: for each active Workspace, the Solution Form and Jira-imported tickets
whose issue has a security level become PROJECT with every version of their chain (AC-011.8); an unreadable issue is
listed and left unchanged (AC-011.9); a second run changes nothing more (AC-011.10). Off unless
`TICKET_SCOPE_CORRECTION_ENABLED=true`. After the deployment: set it for one start of the worker, pass the listed keys
to the Project Managers, then unset it.
**Files:**
- Create: `T/dto/SolutionScopeCorrectionRequest.java`, `T/service/impl/SolutionScopeCorrection.java`, `T/service/impl/SolutionScopeCorrectionHandler.java`, `T/service/impl/SolutionScopeCorrectionRegistration.java`
- Modify: `T/repository/TicketRepository.java`, `.env.example`
- Test: `TT/assist/SolutionScopeCorrectionIT.java` (AC-011.8 with W3, W4, W5; AC-011.9 with W6 and the next issue still read; AC-011.10), `TT/service/impl/SolutionScopeCorrectionJobTest.java` (off by default; one job per active Workspace when on; inactive Workspace skipped; the log lists the unreadable keys)
**Dependencies:** Task 42
**Estimated size:** medium

---

# Edit and resubmit a new version after Request Changes (KAN-585, Change 2026-12-18 of the spec)

Spec: STORY-013, D58 (open point A3 of `02-discovery/spec-open-points-2026-12-16.vi.md`). Order: Task 44, then Task 45.
The ticket-review side (no `jiraIssueKey` for a Ticket of source Update) is ticket-review Task 32.

---

## Task 44: Save and submit a new version in Changes requested

**Story:** STORY-013
**Feature:** update-resubmit-api
**Description:** `UpdateSolutionServiceImpl` accepts save and submit for an "editable new version" (source Update in
Draft or Changes requested, D58) instead of a Draft only. Save keeps the status (AC-013.5). Submit checks the Solution
as today, moves Draft or Changes requested to Pending review through the transition step with a new Review Queue entry
time and due date, and clears the change request comment (AC-013.6). Only the writer (AC-013.10); any other status,
for example Expired meanwhile, or another source → 409 MSG06 and nothing changes (AC-013.11). The guard and the write
are one atomic UPDATE, as the Jira resubmit does, so a submit cannot race an expiry. Audit steps SAVE and SUBMIT as
today (AC-013.17). Test first.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/ticket/service/impl/UpdateSolutionServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java`,
  `backend/src/main/java/vn/tsolve/ticket/entity/Ticket.java` (if the status guard lives there)
- Test: `backend/src/test/java/vn/tsolve/ticket/assist/UpdateSolutionApiIT.java` (AC-013.5, AC-013.6, AC-013.10,
  AC-013.11: Changes requested saved and submitted; Expired, Rejected and a Solution Form ticket refused),
  `UpdateSolutionServiceTest.java`, `UpdateSolutionRaceIT.java` (submit against expiry)
**Dependencies:** Task 38 — passing
**Estimated size:** small
**Verification:** tests named with the AC ids; existing Draft tests unchanged; `mvn verify`;
`sdd.ts trace ticket-repository STORY-013`.

---

## Task 45: "Edit and resubmit" on Ticket Detail

**Story:** STORY-013
**Feature:** update-resubmit-web
**Description:** On Ticket Detail of a new version in Changes requested, for its writer only: the Project Manager's
name and change request comment and a button "Edit and resubmit" (AC-013.18). The button opens
`/tickets/:ticketId/edit` (`TicketDraftEditorPage`) filled with the version's current fields, the comment above the
Solution sections, and only Save and Submit (no Abandon). Submit → the Ticket shows Pending review; 409 → MSG06 toast and
the editor keeps its content (AC-013.19). If Ticket Detail does not return the comment and its author yet, add them to
the detail DTO and the OpenAPI. MSW handlers and a fixture for a version in Changes requested.
**Files:**
- Create: `frontend/src/features/tickets/components/ResubmitVersionButton.tsx`
- Modify: `frontend/src/features/tickets/pages/TicketDraftEditorPage.tsx`,
  `frontend/src/features/review/components/ReviewTicketDetail.tsx`, `frontend/src/features/tickets/mocks/handlers.ts`,
  `ticket-data.ts`; if needed `frontend/openapi/tsolve-api.yaml` and the Ticket Detail DTO; generate only:
  `frontend/src/shared/api/generated/**`
- Test: `ResubmitVersionButton.test.tsx` (AC-013.18), `TicketDraftEditorPage.test.tsx` (AC-013.18, AC-013.19)
**Dependencies:** Task 44
**Estimated size:** medium
**Verification:** tests named with the AC ids; the frontend checks of the project rules; `generate:api` with no diff.

---

## Task 46: Download an Evidence file from Ticket Detail

**Story:** STORY-008
**Feature:** evidence-download
**Description:** `GET /tickets/{ticketId}/evidence/{evidenceId}/file` (AC-008.11 to AC-008.14, D59, BUG-625). The service
checks `TicketOpenAccess.mayOpen`, finds the Evidence by its id and ticket id, and reads the file through `FileStorage`
outside a transaction. The file is read into memory: it is at most 10 MB (D19). The content type comes from the file
extension, not from the stored type, which the uploader's browser sent. `TicketReviewMapper` fills `url`; the web app
already shows it as a link.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/ticket/controller/TicketEvidenceController.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/TicketEvidenceService.java` and its implementation,
  `backend/src/main/java/vn/tsolve/ticket/dto/EvidenceFile.java`
- Modify: `EvidenceFiles.java`, `TicketEvidenceRepository.java`, `TicketReviewMapper.java`,
  `frontend/openapi/tsolve-api.yaml`; generate only: `frontend/src/shared/api/generated/**`
- Test: a service test, a controller test and the Ticket Detail tests that read `url`
**Dependencies:** none
**Estimated size:** small
**Verification:** tests named with the AC ids and BUG_625; CI green; `sdd.ts trace ticket-repository STORY-008`.
