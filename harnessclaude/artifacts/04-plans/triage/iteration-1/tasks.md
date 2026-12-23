---
module: triage
date: 2026-11-02
total_tasks: 13
owner: Dev
---

# Tasks: triage iteration 1

Spec: artifacts/03-modules/triage/spec.md
Master: artifacts/04-plans/triage/design.md

## Task 1: Suggestion History list and detail (KAN-149)

**Story:** STORY-001, STORY-002
**Feature:** suggestion-history
**Description:** Deliver the complete frontend-only 10.1 list and 10.2 read-only popup on MSW.
Stage V1: add the proposed list/detail OpenAPI contract and regenerate; write failing tests
for date parsing, managed-Project/Workspace filtering, answer filter, newest-first order,
20-row pagination and direct-request authorization; then implement the mock handlers,
history query and list/filters. Stage V2: write failing tests for popup loading, no-suggestion
state, source visibility, 404/500/retry, changing selected issue, unsafe Jira URL and the
absence of class/routing controls; then implement the detail hook and popup. Cover
AC-001.1–AC-001.12 and AC-002.1–AC-002.8, including all High rows 1–18 of the master
design's Edge Cases & Risks table. Run trace, full frontend checks, deterministic
regeneration and browser verification at 1366 × 768. Report changed files, results and
proposed commit before committing.

**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`
- Generate only: `frontend/src/shared/api/generated/**`
- Modify: `frontend/src/features/triage/pages/TriageHistoryPage.tsx`
- Modify: `frontend/src/features/triage/mocks/handlers.ts`
- Create: `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx`
- Create: `frontend/src/features/triage/components/HistoryFilters.tsx`
- Create: `frontend/src/features/triage/components/TriageResultDetailModal.tsx`
- Create: `frontend/src/features/triage/components/TriageHistory.module.css`
- Create: `frontend/src/features/triage/hooks/useSuggestionHistory.ts`
- Create: `frontend/src/features/triage/hooks/history-filters.ts`
- Test: `frontend/src/features/triage/hooks/history-filters.test.ts`
- Create: `frontend/src/features/triage/mocks/data.ts`
- Test: `frontend/src/features/triage/mocks/handlers.test.ts`

**Dependencies:** Current triage spec approved through `sdd.ts approve triage`; existing
frontend foundation. The real KAN-131 read API is not required for mock mode.
**Estimated size:** medium.
**Verification:** `bun harnessclaude/hooks/sdd.ts trace triage`; in `frontend/`,
`npm run format:check`, `npm run lint`, `npm run typecheck`, `npm run test`,
`npm run build`, and `npm run generate:api` twice with no second-run diff; browser
check as Project Manager and forbidden user. One KAN-149 code commit and one harness
commit only after user agreement.

## Task 2: Align the history contract with the backend (KAN-149)

**Story:** STORY-001, STORY-002
**Feature:** suggestion-history-contract
**Description:** Apply the 04/11 spec change to the FE: the summary's `project` becomes
`{projectId, key}` (ids keep the session's id type), `issueSummary` is removed and
`jiraIssueUrl` is nullable. Update the OpenAPI schemas and regenerate; update the mock data,
handlers, filters, list and popup; update the tests of AC-001.3, AC-001.7, AC-001.11, AC-001.12
and AC-002.1 first so they fail on the old shape.

**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`
- Generate only: `frontend/src/shared/api/generated/**`
- Modify: `frontend/src/features/triage/**`

**Dependencies:** Task 1.
**Estimated size:** small.
**Verification:** `sdd.ts trace triage`; in `frontend/`, `format:check`, `lint`, `typecheck`,
`test`, `build`, and `generate:api` with no diff. One code commit after user agreement.

## Task 3: Backend history and detail API (KAN-149)

**Story:** STORY-003, STORY-004
**Feature:** suggestion-history-api
**Description:** Add `vn.tsolve.triage` per the master design "Backend history API": read-only
mapping of `suggestion_result`, managed-Project scope from `project_membership`, filters, paging,
excerpt, `sources_used` parsing, Jira URL and the `WikiDocumentAccess` port with its all-false
default. Test-first, each test named with its AC id; cover rows 19–24. Point the FE at the real
endpoints (MSW stays for tests).

**Files:**
- Create: `backend/src/main/java/vn/tsolve/triage/**`
- Create: `backend/src/test/java/vn/tsolve/triage/**`

**Dependencies:** none to start (revised 04/11): the managed Projects, the Jira site URL and Wiki
availability come through triage ports with fail-closed stand-ins (master design, "Backend history
API"); their real implementations belong to identity, workspace and wiki.
**Estimated size:** medium.
**Verification:** `sdd.ts trace triage`; in `backend/`, `mvn verify`; FE checks again. One code
commit after user agreement.

## Task 4: Generate the AI Solution Suggestion (KAN-47)

**Story:** STORY-005
**Feature:** suggestion-generation
**Jira:** KAN-47 · branch `feat/KAN-47-triage-ai-suggestion` (after search Task 20)
**Description:** Master design "AI Solution Suggestion — 2026-11-08". Re-planned 08/11: triage implements the
tracker's `SuggestionSearch` instead of its own job. Test-first, each test named with its AC id:
- `TriageProperties` (`tsolve.triage.min-similarity` ← `SUGGESTION_MIN_SIMILARITY`, default 0.7, 0..1 validated),
  its `application.yml` line and `.env.example` entry.
- `WikiSourceRetrieval` + `WikiSource` + stand-in `NoWikiSources`.
- `SuggestionGenerator implements SuggestionSearch`: blank summary → empty; embed (summary + blank line +
  description, cap 8000); retrieve both at the threshold, 5 each; merge to 5 (similarity desc, tickets first on ties);
  none → empty; prompt (tickets as "Solution N" with five sections, Wiki by title + content ≤ 2000, plain text, the
  issue's language, name only Wiki titles); chat; blank → `IllegalStateException`; return `IssueSuggestion`.
- Delete `tracker/service/impl/StubSuggestionSearch.java`, its test, `tsolve.stub.suggestion` and `TSOLVE_STUB_SUGGESTION`.
Cover edge cases 25, 27, 29–31, 34–36.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/common/config/TriageProperties.java` (AGENTS §1: properties records live in `common/config`)
- Create: `backend/src/main/java/vn/tsolve/triage/service/WikiSourceRetrieval.java`, `…/triage/dto/WikiSource.java`
- Create: `backend/src/main/java/vn/tsolve/triage/service/impl/NoWikiSources.java`, `SuggestionGenerator.java`
- Delete: `backend/src/main/java/vn/tsolve/tracker/service/impl/StubSuggestionSearch.java`,
  `backend/src/test/java/vn/tsolve/tracker/service/impl/StubSuggestionSearchTest.java`
- Modify: `backend/src/main/resources/application.yml`, `.env.example`
- Test: `backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java` (fake `EmbeddingClient`,
  `LlmClient`, `SolutionRetrieval`, `WikiSourceRetrieval`: AC-005.3–005.8, 005.12, 005.13),
  `…/common/config/TriagePropertiesTest.java` (AC-005.11); AC-005.14 by a classpath scan in `SuggestionGeneratorTest`
**Dependencies:** search Task 20 (`nearestInProjectDepartment`, `UUID` Project id); tracker suggestion job (on main); ai (done).
**Estimated size:** small
**Verification:** `bun harnessclaude/hooks/sdd.ts trace triage`; in `backend/`, `mvn verify`. Report files, results and the proposed commit before committing.

---

## Task 5: Managed Projects from project_membership (KAN-347)

**Story:** STORY-003, STORY-004
**Feature:** managed-projects
**Jira:** KAN-347 · branch `fix/KAN-347-triage-managed-projects`
**Description:** `MembershipManagedProjects implements ManagedProjects` reads, for the account id in
`Authentication.getName()`, the `ACTIVE` Projects of `ACTIVE` Departments where the account's
`project_membership.role_in_project` is `PROJECT_MANAGER`, the account is `ACTIVE` and holds the PROJECT_MANAGER Role
(the rule of `ticket.repository.ProjectAccessRepository`). A user id that is not a UUID gives no Project. Delete
`NoManagedProjects`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/triage/repository/ManagedProjectRepository.java`,
  `backend/src/main/java/vn/tsolve/triage/service/impl/MembershipManagedProjects.java`
- Delete: `backend/src/main/java/vn/tsolve/triage/service/impl/NoManagedProjects.java`
- Test: `backend/src/test/java/vn/tsolve/triage/repository/ManagedProjectRepositoryIT.java` (AC-003.1: manager,
  non-manager, Removed Project, Deleted Department, inactive account, account without the Role)
**Estimated size:** small
**Verification:** in `backend/`, `mvn verify`.

---

## Task 6: Jira site of the Workspace (KAN-348)

**Story:** STORY-003, STORY-004
**Feature:** jira-site
**Jira:** KAN-348 · branch `fix/KAN-348-triage-jira-site`
**Description:** `WorkspaceJiraSite implements JiraSite` reads the one row of `workspace.jira_site_address` of the
bound Workspace database; null or blank gives empty (`issueUrl` already drops a trailing `/`). Delete `NoJiraSite`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/triage/service/impl/WorkspaceJiraSite.java`
- Delete: `backend/src/main/java/vn/tsolve/triage/service/impl/NoJiraSite.java`
- Test: `backend/src/test/java/vn/tsolve/triage/service/impl/WorkspaceJiraSiteIT.java` (AC-003.5, AC-003.6)
**Estimated size:** small
**Verification:** in `backend/`, `mvn verify`.

---

## Task 7: Confidence, classification and Possible duplicates

**Story:** STORY-005, STORY-006, STORY-007
**Feature:** issue-classification
**Description:** Master design "Issue Assist redesign", sections STORY-006/007 (steps 1–11), TP1. Test-first, each
test named with its AC id:
- Port `AssistSettings` + `AssistSetting` + stand-in `StandInAssistSettings` (`@ConditionalOnMissingBean`, on / no threshold).
- `TriageProperties.duplicateSimilarity` (`TRIAGE_DUPLICATE_SIMILARITY`, default 0.85, 0..1) with its `application.yml`
  line and `.env.example` entry.
- Changeset `NNN-triage-issue-embedding.sql`; `IssueEmbeddingRepository` (upsert, most similar open issue, set open).
- `SuggestionGenerator` on the tracker's new `suggest(projectId, issueKey, summary, description)`: settings first,
  embed, store, duplicate, one retrieval at 0 for the Confidence, classification in T4 order, no chat call for
  ASSIST_OFF / BELOW_THRESHOLD, Wiki and chat otherwise; Confidence rounded only on output.
- `IssueStatusListener` on `IssueClosedEvent` / `IssueReopenedEvent`.
Cover AC-005.4, AC-005.7, AC-005.11, AC-006.1–006.6, AC-007.1–007.9 and edge cases E1–E11.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/triage/service/AssistSettings.java`, `…/triage/dto/AssistSetting.java`,
  `…/triage/service/impl/StandInAssistSettings.java`
- Create: `backend/src/main/java/vn/tsolve/triage/repository/IssueEmbeddingRepository.java`,
  `…/triage/service/impl/IssueStatusListener.java`
- Create: `backend/src/main/resources/db/changelog/changes/NNN-triage-issue-embedding.sql` (+ master changelog include)
- Modify: `backend/src/main/java/vn/tsolve/triage/service/impl/SuggestionGenerator.java`,
  `backend/src/main/java/vn/tsolve/common/config/TriageProperties.java`, `backend/src/main/resources/application.yml`,
  `.env.example`
- Test: `backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java` (fakes for every port),
  `…/triage/repository/IssueEmbeddingRepositoryIT.java` (AC-007.2–007.5, 007.9),
  `…/triage/service/impl/IssueStatusListenerTest.java`, `…/common/config/TriagePropertiesTest.java` (AC-007.7)
**Dependencies:** tracker WP-18 changes `SuggestionSearch` / `IssueSuggestion` and adds the two events (TP1); search's
retrieval task returns `solutionScope` by Solution scope (search AC-011.1–011.3, PR #402).
**Estimated size:** medium
**Verification:** `bun harnessclaude/hooks/sdd.ts trace triage`; in `backend/`, `mvn verify`. Report files, results and
the proposed commit before committing.

## Task 8: Mark a suggestion wrong (backend)

**Story:** STORY-008
**Feature:** suggestion-wrong-mark
**Description:** Master design section STORY-008. Contract first: `markSuggestionWrong` in
`frontend/openapi/tsolve-api.yaml`, then `npm run generate:api`. Changeset `NNN-triage-suggestion-wrong-mark.sql`;
entity and repository; the Ticket-Resolver-member query; the endpoint with the check order of the design; one row and
one `SuggestionMarkedWrongEvent` per Ticket source in one transaction; `SuggestionWrongMarksImpl`. Test-first: AC-008.1–
008.6, edge cases E13–E17; a context test that the only `SuggestionWrongMarks` bean is triage's (AC-008.3).
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`; generate only: `frontend/src/shared/api/generated/**`
- Create: `backend/src/main/resources/db/changelog/changes/NNN-triage-suggestion-wrong-mark.sql` (+ master include)
- Create: `backend/src/main/java/vn/tsolve/triage/entity/SuggestionWrongMark.java`,
  `…/triage/repository/SuggestionWrongMarkRepository.java`, `…/triage/dto/WrongMarkRequest.java`,
  `…/triage/controller/IssueAssistController.java` (this endpoint first), `…/triage/service/WrongMarkService.java`,
  `…/triage/service/impl/WrongMarkServiceImpl.java`, `…/triage/service/impl/SuggestionWrongMarksImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/triage/repository/ManagedProjectRepository.java` (Resolver-member Projects)
- Test: `backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java`,
  `…/triage/service/impl/WrongMarkServiceImplTest.java`, `…/triage/repository/SuggestionWrongMarkRepositoryIT.java`
**Dependencies:** ticket-review Task 27 (`SuggestionWrongMarks`, `SuggestionMarkedWrongEvent`); Task 7 not required.
**Estimated size:** medium
**Verification:** `sdd.ts trace triage`; in `backend/`, `mvn verify`; in `frontend/`, `generate:api` with no diff on a
second run. Report before committing.

## Task 9: Issue Assist list, detail and duplicate action (backend)

**Story:** STORY-009
**Feature:** issue-assist-api
**Description:** Master design section STORY-009, TP2, TP3. Contract first: `listIssueAssist`, `getIssueAssist`,
`decideDuplicate`, then `generate:api`. Extend the read-only `SuggestionResultRecord` with the fields the tracker stores
(TP2); the T7 predicate; filters and paging (reuse `HistoryQuery` date parsing); the detail with visible sources,
`restrictedSourceCount`, wrong marks, timeline through `IssueOutcomes` and `actions`; the duplicate action through
`IssueAssistActions`. Port `SourceTicketAccess` + `OpenableTicket` + stand-in `NoSourceTicketAccess`. Test-first:
AC-009.1–009.8, edge cases E18–E22.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`; generate only: `frontend/src/shared/api/generated/**`
- Modify: `backend/src/main/java/vn/tsolve/triage/entity/SuggestionResultRecord.java`,
  `…/triage/controller/IssueAssistController.java`, `…/triage/repository/SuggestionResultRecordRepository.java`
- Create: `backend/src/main/java/vn/tsolve/triage/dto/IssueAssist*.java` (summary, detail, page, query, decision),
  `…/triage/service/IssueAssistService.java`, `…/triage/service/impl/IssueAssistServiceImpl.java`,
  `…/triage/service/SourceTicketAccess.java`, `…/triage/dto/OpenableTicket.java`,
  `…/triage/service/impl/NoSourceTicketAccess.java`
- Test: `backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java`,
  `…/triage/service/impl/IssueAssistServiceImplTest.java`, `…/triage/repository/IssueAssistQueryIT.java` (T7 predicate,
  filters, order)
**Dependencies:** Task 8 (wrong marks in the detail); tracker WP-18 stored fields, `IssueOutcomes`,
`IssueAssistActions` (TP2).
**Estimated size:** medium
**Verification:** `sdd.ts trace triage`; in `backend/`, `mvn verify`; `generate:api` with no diff. Report before
committing.

## Task 10: Issue Assist screen (frontend)

**Story:** STORY-008, STORY-009
**Feature:** issue-assist-screen
**Description:** Master design section STORY-009 "Frontend" and TP4. `/issue-assist` in `triageRoutes` for EMPLOYEE,
TICKET_RESOLVER and PROJECT_MANAGER; list with URL filters and paging; detail modal by `?issue=`; Mark as wrong
dialog; Confirm / Not a duplicate; MSW handlers and fixtures for the four endpoints. Test-first: AC-008.7,
AC-009.9–009.11, edge cases E23–E24; browser check at 1366 × 768 as each Role.
**Files:**
- Modify: `frontend/src/features/triage/routes.ts`, `frontend/src/features/triage/mocks/handlers.ts`,
  `frontend/src/features/triage/mocks/data.ts`
- Create: `frontend/src/features/triage/pages/IssueAssistPage.tsx` (+ `.test.tsx`),
  `…/components/IssueAssistFilters.tsx`, `…/components/IssueAssistDetailModal.tsx`, `…/components/WrongMarkDialog.tsx`,
  `…/components/IssueAssist.module.css`, `…/hooks/useIssueAssist.ts`, `…/hooks/issue-assist-filters.ts` (+ `.test.ts`),
  `…/lib/issue-assist-labels.ts`
**Dependencies:** Tasks 8 and 9 (contract in `tsolve-api.yaml`); fe-foundation adds `paths.issueAssist` and the menu
entries (TP4).
**Estimated size:** medium
**Verification:** `sdd.ts trace triage`; in `frontend/`, `npm run format:check`, `lint`, `typecheck`, `test`, `build`,
and `generate:api` with no diff. Report before committing.

## Task 11: Suggestion accuracy by threshold (backend)

**Story:** STORY-010
**Feature:** suggestion-accuracy
**Description:** Master design section STORY-010. Contract first: `getSuggestionAccuracy`, then `generate:api`. Managed
Project check; answered rows with a Confidence; fewer than 30 → `enoughData` false; ten `BigDecimal` thresholds; Solved
read from the tracker's answer enum. Test-first: AC-010.1–010.4, edge cases E25–E26.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`; generate only: `frontend/src/shared/api/generated/**`
- Create: `backend/src/main/java/vn/tsolve/triage/controller/SuggestionAccuracyController.java`,
  `…/triage/dto/SuggestionAccuracy.java`, `…/triage/service/SuggestionAccuracyService.java`,
  `…/triage/service/impl/SuggestionAccuracyServiceImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/triage/repository/SuggestionResultRecordRepository.java`
- Test: `backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionAccuracyServiceImplTest.java`,
  `…/triage/controller/SuggestionAccuracyControllerTest.java`
**Dependencies:** tracker WP-18 stores the Confidence (TP2); Task 9's extension of `SuggestionResultRecord` if it lands
first, else this task adds the `confidence` field.
**Estimated size:** small
**Verification:** `sdd.ts trace triage`; in `backend/`, `mvn verify`; `generate:api` with no diff. Report before
committing.

## Task 12: `IssueAssistPanel` for the Jira App — part 1 (backend; built by jira-app KAN-554)

**Story:** STORY-012
**Feature:** issue-assist-panel-service
**Description:** Design: `artifacts/04-plans/jira-app/iteration-3/design.md`, "triage `IssueAssistPanel`" (user
14/12: written in KAN-554, reviewed by the module owner). Part 1 builds the Spring bean `IssueAssistPanel` with
`detail(issueKey, accountId)` → `Optional<PanelDetail>` and `detailPath(issueKey)` only; the duplicate and
wrong-mark methods of AC-012.1 come with KAN-554 parts 2 and 3. `PanelDetail(commentedAt, commentId, confidence,
bestTicketId, askedFirst)`: `commentedAt` = time of the tracker's COMMENTED event (`IssueOutcomes.timeline`),
`commentId` = `suggestion_result.jira_comment_id`, `bestTicketId` only when `SourceTicketAccess.openable` lists it,
`askedFirst` = `asked_before` (tracker KAN-543; false until it is on `main`). The impl loads the active Account
(`AccountDirectory`) and reuses `IssueAssistServiceImpl`'s visibility through an extracted package-private method;
empty when the Account may not see the issue (AC-009.5). **Spec note:** these fields go beyond triage AC-012.1 — the
jira-app spec lists them as a change asked of triage (KAN-554 part 1); agree the AC-012.1 wording with Trần Hải Anh
before code. The web endpoints behave as before. Test first.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/triage/service/IssueAssistPanel.java`,
  `…/triage/service/impl/IssueAssistPanelImpl.java`, `…/triage/dto/PanelDetail.java`
- Modify: `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistServiceImpl.java` (extract only),
  `…/triage/repository/SuggestionResultRecordRepository.java` / `SuggestionResultRecord` (map `best_ticket_id`,
  `jira_comment_id` if missing)
- Test: `backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java`
**Covers:** AC-012.1 (`detail`, `detailPath`), AC-012.2 (`detail` check), AC-012.3
**Dependencies:** none (Tasks 8 and 9 are passing)
**Estimated size:** small
**Verification:** tests named AC-012.x; `IssueAssistControllerTest` unchanged and green; `sdd.ts trace triage STORY-012`.

## Task 13: Knowledge gap event for an issue without a suggestion (KAN-569)

**Story:** STORY-011
**Feature:** knowledge-gap-event
**Description:** `SuggestionGenerator.suggest` with an issue key: embed, retrieve the best Ticket (Confidence), then
store the `issue_embedding` row in one triage transaction that also publishes `TriageKnowledgeGapEvent` when the row
was inserted (not updated, AC-011.2) and the Confidence is null or below the Project's threshold, Assist on or off
(AC-011.1). The listener (`knowledge-gap` `TriageGapListener`) runs after commit. The event carries the issue key,
the Project `public_id`, the Project's Department as a list (empty when none), the summary, the issue vector and the
time; no description, Reporter or source (AC-011.3). The duplicate check (AC-007.x) and the returned
`IssueSuggestion` behave as before. Test first.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/triage/service/impl/SuggestionGenerator.java`,
  `backend/src/main/java/vn/tsolve/triage/repository/IssueEmbeddingRepository.java` (upsert reports an insert)
- Create if needed: a triage repository or method for the Project's Department ids
- Test: `backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java`,
  `backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java`
**Covers:** AC-011.1, AC-011.2, AC-011.3
**Dependencies:** Task 7 (passing)
**Estimated size:** small
**Verification:** `bun harnessclaude/hooks/sdd.ts trace triage STORY-011`; CI on the PR.

## Task 14: Project filter options of the Suggestion History (KAN-580, BUG-321)

**Story:** STORY-001, STORY-003
**Feature:** history-project-options
**Description:** Contract first: add `GET /api/v1/suggestion-results/projects` (`getSuggestionResultProjects`, tag
`triage`) returning `SuggestionResultProject[]` (`projectId`, `key`) to `frontend/openapi/tsolve-api.yaml` and
regenerate the client (`npm run generate:api`). Backend: the endpoint answers `ManagedProjects.of(user)` — the same
rule as AC-003.1 — as `projectId` (`publicId`) and `key`, ordered by key; 401/MSG07 without a session, 403/MSG08
without PROJECT_MANAGER (AC-003.7). Frontend: `HistoryFilters` reads its Project options from that API (a query hook,
MSW handler in the triage mocks) instead of `session.projects`, labelled by key after All managed Projects
(AC-001.3). Tests named with the AC ids, plus BUG-321 for the Removed Project case. Test first.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (generated),
  `backend/src/main/java/vn/tsolve/triage/controller/SuggestionResultController.java`,
  the triage `SuggestionResultService` and its impl, `frontend/src/features/triage/components/HistoryFilters.tsx`,
  `frontend/src/features/triage/mocks/handlers.ts`, a triage api/hook file for the query
- Create if needed: a triage DTO for `SuggestionResultProject`
- Test: `SuggestionResultControllerTest` / `SuggestionResultServiceImplTest` (backend),
  the Suggestion History page test (frontend)
**Covers:** AC-001.3, AC-003.7
**Dependencies:** Task 3 (passing)
**Estimated size:** small
**Verification:** `bun harnessclaude/hooks/sdd.ts trace triage STORY-001 STORY-003`; CI on the PR.

## Task 15: Keep restricted Solutions out of the answer (BUG-485, BUG-486)

**Story:** STORY-005, STORY-009
**Feature:** restricted-sources
**Description:** `SuggestionGenerator` leaves PROJECT-scope Tickets out of the sources unless the best Ticket is of
scope PROJECT (AC-005.15). The Issue Assist detail returns a null suggested solution to a viewer who is neither a
Resolver nor a Project Manager of the Project when a source is of scope PROJECT (AC-009.12). The contract and the
screen do not change: the field is already nullable and shows "—". Test first.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/triage/service/impl/SuggestionGenerator.java`,
  `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistServiceImpl.java`,
  `backend/src/main/java/vn/tsolve/triage/repository/SuggestionResultRecordRepository.java`
- Test: `SuggestionGeneratorTest`, `IssueAssistServiceImplTest`, `IssueAssistQueryIT`
**Covers:** AC-005.15, AC-009.12
**Dependencies:** Task 7, Task 9 (passing)
**Estimated size:** small
**Verification:** `bun harnessclaude/hooks/sdd.ts trace triage`; in `backend/`, `mvn verify`.

---

## Task 16: Reassign the Resolver on the web (KAN-544)

**Story:** STORY-009
**Feature:** issue-assist-reassign
**Description:** AC-009.13, AC-009.14. `ReassignResolverDialog` on the Issue Assist detail, over the tracker's existing
`reassignIssueResolver` and project-integration's `listProjectMembers`; no backend change.
**Files:** `frontend/src/features/triage/{components/ReassignResolverDialog.tsx,components/IssueAssistDetail.tsx,hooks/useIssueAssist.ts,mocks/handlers.ts}` and tests
**Dependencies:** tracker Task 28
**Estimated size:** small
