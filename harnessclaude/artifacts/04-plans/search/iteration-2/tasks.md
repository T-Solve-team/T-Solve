---
module: search
date: 2026-12-08
iteration: 2
total_tasks: 10
owner: Dev
---

# Tasks: search — iteration 2 (Issue Assist redesign, KAN-503)

Spec: `artifacts/03-modules/search/spec.md` · Design: `artifacts/04-plans/search/design.md`, section "Change
2026-12-05: Solutions screen and Issue Assist (KAN-503)"

Order agreed with the user (08/12): Tasks 28–32 need no new column and start now; Tasks 33–36 start after
ticket-repository Task 33 (`issue-assist-ticket-schema`) is on `main`; Task 37 also needs `ai`'s port
`SimilarSolutions` (ai KAN-501). One branch per Jira issue from an up-to-date `main`, one commit per task (plus its
harness commit). Paths: `B/` is `backend/src/main/java/vn/tsolve/search/`, `BT/` is
`backend/src/test/java/vn/tsolve/search/`, `F/` is `frontend/src/features/search/`. Backend tests end with the AC id
(`..._AC_014_1`); frontend `it` names start with it. Verification: `bun harnessclaude/hooks/sdd.ts trace search`, then
the backend `mvn verify` or the frontend `format:check`, `lint`, `typecheck`, `test`, `build`, and `generate:api` with
no diff; report before committing.

---

## Task 28: Feedback event and counts for ticket-review

**Story:** STORY-014
**Feature:** feedback-event-counts
**Jira:** KAN-503 · branch `feat/KAN-503-search-feedback-event`
**Description:**
- `TicketFeedbackServiceImpl.give` publishes `TicketFeedbackChangedEvent(ticket.public_id)` after the upsert, inside
  its transaction; nothing is published when the request is rejected (AC-014.1, AC-014.2).
- `TicketFeedbackCounts.since(ticketId, since)` and `FeedbackCounts`: one count query on `ticket_feedback` joined to
  `ticket.public_id`, `updated_at > since` unless `since` is null; unknown ticket → zero counts; null `ticketId` →
  `IllegalArgumentException`, no query; no user argument, no comment returned, no text logged (AC-014.3–014.5).
**Files:**
- Create: `B/feedback/event/TicketFeedbackChangedEvent.java`, `B/feedback/service/TicketFeedbackCounts.java`,
  `B/feedback/service/impl/TicketFeedbackCountsImpl.java`
- Modify: `B/feedback/service/impl/TicketFeedbackServiceImpl.java`, `B/feedback/repository/TicketFeedbackRepository.java`
- Test: `BT/feedback/TicketFeedbackServiceImplTest.java` (AC-014.1, AC-014.2), `BT/feedback/TicketFeedbackEventIT.java`
  (AC-014.1 after commit, not on rollback), `BT/feedback/TicketFeedbackCountsIT.java` (AC-014.3, AC-014.4),
  `BT/feedback/TicketFeedbackCountsImplTest.java` (AC-014.4 null id, AC-014.5)
**Dependencies:** none
**Estimated size:** small

---

## Task 29: Member Projects in the visible scope

**Story:** STORY-012, STORY-006
**Feature:** member-project-scope
**Jira:** KAN-503 · branch `feat/KAN-503-search-member-projects`
**Description:**
- `VisibleScope.Scope` gains `memberProjectIds`; `isEmpty()` counts it. `MembershipVisibleScope` maps every row of
  `ProjectMembershipLookup.findProjects` (any role) to internal ids (AC-012.7); `DevAllVisibleScope` answers every
  Project (AC-006.11). Callers compile with the new field; no query uses it yet (Tasks 33–35 do).
**Files:**
- Modify: `B/scope/service/VisibleScope.java`, `B/scope/service/impl/MembershipVisibleScope.java`,
  `B/scope/service/impl/DevAllVisibleScope.java`, callers building `Scope` in tests
- Test: `BT/scope/MembershipVisibleScopeTest.java` (AC-012.7), `BT/scope/DevAllVisibleScopeTest.java` (AC-006.11)
**Dependencies:** none
**Estimated size:** small

---

## Task 30: Contract and mocks of the Solutions screen

**Story:** STORY-004
**Feature:** solutions-contract-mocks
**Jira:** KAN-503 · branch `feat/KAN-503-search-solutions-screen`
**Description:**
- `frontend/openapi/tsolve-api.yaml` as the spec's Interface Contracts: `SolutionScope`; `getTickets` gains
  `projectId`, `scope`, `mine`; `TicketSummary` gains `solutionScope`, `helpfulRate`, `ratingCount`; `searchTickets`
  gains `projectId`, `scope`, `mine`, `status` limited to `PUBLISHED | NEEDS_UPDATE`; `TicketSearchResult` gains
  `status`, `solutionScope`, `ratingCount`; new `getSolutionFilterOptions` and `SolutionFilterOptions`. `TicketStatus`
  `DRAFT`, `NEEDS_UPDATE` and `TicketSource` `UPDATE` only if ticket-repository Task 33 has not added them (design,
  Contract). Run `npm run generate:api`.
- Mocks (moved into `F/mocks/`): at least 25 tickets over every status, source and Solution scope; list handler applies
  `departmentId`, `projectId`, `source`, `status`, `scope`, `mine` (the signed-in fixture user's tickets), sort and
  paging, `reviewDueDate` only for Pending review and Changes requested; filter-options handler; search handler on
  Published and Needs update only, `helpfulRate` null on at least one, at least one Needs update (AC-004.1–004.3).
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`, `F/mocks/handlers.ts`, `F/mocks/search-data.ts` (absorbs
  `features/tickets/mocks/ticket-data.ts` list data), `features/tickets/mocks/handlers.ts` (drops the list handler)
- Test: `F/mocks/handlers.test.ts` (AC-004.1, AC-004.2, AC-004.3)
**Dependencies:** none (see ticket-repository Task 33 for the enum values)
**Estimated size:** medium

---

## Task 31: Solutions screen without a query

**Story:** STORY-001
**Feature:** solutions-table
**Jira:** KAN-503 · branch `feat/KAN-503-search-solutions-screen`
**Description:**
- `F/pages/SolutionsPage.tsx` at `paths.solutions`: Search box, `SolutionFilters` (Project, Department, Status,
  Solution scope, Source, Mine) and, with no query, `SolutionsTable` with No., Title, Project, Department, Scope,
  Source, Status, Helpful, Review due date, Updated (AC-001.1–001.3, AC-001.8–001.14).
- Filters in the URL, reset to page 1 on change (AC-001.6, AC-001.7, AC-001.10, AC-001.15–001.17); options from
  `useSolutionFilterOptions`, default-only on error (AC-001.19, AC-001.20).
- `/tickets` and `/search` redirect to `/solutions` with the nine known parameters (AC-001.18). Remove
  `features/tickets` `TicketListPage`, `TicketListTable`, `TicketListFilters`, `useTicketList` and their test; the
  `tickets` routes keep Ticket Detail only.
**Files:**
- Create: `F/pages/SolutionsPage.tsx`, `F/pages/SolutionsPage.module.css`, `F/components/SolutionsTable.tsx`,
  `F/components/SolutionFilters.tsx` (from `SearchFilters.tsx`), `F/components/RedirectToSolutions.tsx`,
  `F/hooks/useSolutionList.ts`, `F/hooks/useSolutionFilterOptions.ts`, `F/model.ts` (`SOLUTION_SCOPE_LABELS`)
- Modify: `F/routes.ts`, `features/tickets/routes.ts`; delete the files above and `F/pages/SearchPage.tsx` once
  Task 32 moves its tests
- Test: `F/pages/SolutionsPage.test.tsx` (AC-001.1–001.3, AC-001.6–001.20)
**Dependencies:** Task 30; `fe-foundation` `paths.solutions`, the menu entry "Solutions", status labels for `DRAFT`
and `NEEDS_UPDATE` and the source label `UPDATE` (Proposed shared change; else a quick change agreed with the FE Lead)
**Estimated size:** medium

---

## Task 32: Search mode of the Solutions screen

**Story:** STORY-002
**Feature:** solutions-search
**Jira:** KAN-503 · branch `feat/KAN-503-search-solutions-screen`
**Description:**
- With a query the page shows the results in place of the table, keeping the KAN-383 class switch and focus
  (AC-002.1, AC-002.2, AC-002.16); removing the query shows the table with the same filters from page 1.
- `useTicketSearch` sends `departmentId`, `source`, `status`, `projectId`, `scope`, `mine`; Status offers only All,
  Published, Needs update with a query, and adding a query drops another `status` (AC-002.5, AC-002.6, AC-002.10).
- Card line "Project · Department · <scope label> · Resolved <date>", "N% helpful (count)"; a `NEEDS_UPDATE` card
  shows the "Needs update" tag and "This Solution may be outdated or wrong" (AC-002.7, AC-002.17).
**Files:**
- Modify: `F/hooks/useTicketSearch.ts`, `F/components/SearchResultCard.tsx`, `F/components/SearchResultList.tsx`,
  `F/components/SearchResults.module.css`, `F/pages/SolutionsPage.tsx`
- Delete: `F/pages/SearchPage.tsx`, `F/pages/SearchPage.module.css`, `F/pages/SearchPage.test.tsx` (its cases move)
- Test: `F/pages/SolutionsPage.test.tsx` (AC-002.1–002.17)
**Dependencies:** Task 31
**Estimated size:** medium

---

## Task 33: Ticket List and Feedback by Solution scope and version chain

**Story:** STORY-006, STORY-008
**Feature:** solutions-list-scope
**Jira:** KAN-503 · branch `feat/KAN-503-search-solution-scope`
**Description:**
- `SearchTicket` maps `solution_scope` and `version`. `TicketListSpecs.visible`: searchable (Published or Needs
  update, usable by Solution scope with `memberProjectIds`) or another status written by the user or in a managed
  Project, Department `ACTIVE` (AC-006.1); chain rule `NOT EXISTS` higher visible version before the filters
  (AC-006.13, AC-006.14).
- Filters `projectId`, `scope`, `mine=true` and their 400s (AC-006.4, AC-006.9); rows carry `solutionScope`,
  `helpfulRate`, `ratingCount` (AC-006.5).
- Feedback only on a `PUBLISHED` searchable ticket; Needs update and unusable → 404 (AC-008.1, AC-008.3).
**Files:**
- Modify: `B/scope/entity/SearchTicket.java`, `B/list/service/impl/TicketListSpecs.java`,
  `B/list/service/impl/TicketListServiceImpl.java`, `B/list/dto/TicketListQuery.java`,
  `B/list/controller/TicketListController.java`, `B/list/dto/TicketSummaryResponse.java`,
  `B/list/mapper/TicketSummaryMapper.java`, `B/feedback/service/impl/TicketFeedbackServiceImpl.java`
- Test: `BT/list/TicketListServiceIT.java` (AC-006.1, AC-006.4, AC-006.5, AC-006.13, AC-006.14),
  `BT/list/TicketListControllerTest.java` (AC-006.9), `BT/feedback/TicketFeedbackServiceImplTest.java` (AC-008.1,
  AC-008.3)
**Dependencies:** ticket-repository Task 33; Task 29
**Estimated size:** medium

---

## Task 34: Search and suggestions by Solution scope, with Needs update

**Story:** STORY-007, STORY-009
**Feature:** solutions-search-scope
**Jira:** KAN-503 · branch `feat/KAN-503-search-solution-scope`
**Description:**
- `TicketRankingRepository` `FILTERS`: status `PUBLISHED` or `NEEDS_UPDATE`, usable by Solution scope (the SQL twin of
  `TicketListSpecs`, design "Visibility"); filters `projectId`, `scope`, `mine`, `status` (AC-007.1–007.3, AC-009.1).
- Rows and results carry `status`, `solutionScope`, `ratingCount` (AC-007.4); `status` other than the two → 400 MSG06
  (AC-007.7).
**Files:**
- Modify: `B/query/repository/TicketRankingRepository.java`, `B/query/dto/RankFilter.java`,
  `B/query/dto/TicketSearchQuery.java`, `B/query/controller/TicketSearchController.java`,
  `B/query/dto/TicketSearchResultResponse.java`, `B/query/mapper/TicketSearchResultMapper.java`,
  `B/query/service/impl/TicketRankingServiceImpl.java`, `B/suggestion/service/impl/TicketSuggestionServiceImpl.java`
- Test: `BT/query/TicketRankingRepositoryIT.java` (AC-007.1–007.4), `BT/query/TicketSearchControllerTest.java`
  (AC-007.7), `BT/suggestion/TicketSuggestionServiceIT.java` (AC-009.1)
**Dependencies:** ticket-repository Task 33; Task 29
**Estimated size:** medium

---

## Task 35: Filter options API

**Story:** STORY-013
**Feature:** solutions-filter-options
**Jira:** KAN-503 · branch `feat/KAN-503-search-solution-scope`
**Description:** `GET /api/v1/tickets/filter-options`: distinct Projects and Departments of the AC-006.1 scope (chain
rule included), each sorted by name; empty scope → two empty lists; 401 and 403 as the list (AC-013.1–013.3).
**Files:**
- Create: `B/list/dto/SolutionFilterOptionsResponse.java`
- Modify: `B/list/controller/TicketListController.java`, `B/list/service/TicketListService.java`,
  `B/list/service/impl/TicketListServiceImpl.java`, `B/list/repository/TicketListRepository.java`
- Test: `BT/list/TicketFilterOptionsIT.java` (AC-013.1, AC-013.3), `BT/list/TicketListControllerTest.java` (AC-013.2)
**Dependencies:** Task 33
**Estimated size:** small

---

## Task 36: Retrieval by Solution scope

**Story:** STORY-010, STORY-011
**Feature:** retrieval-solution-scope
**Jira:** KAN-503 · branch `feat/KAN-503-search-solution-scope`
**Description:**
- `nearest` leaves out Solution scope `PROJECT` (AC-010.3; its status part is chatbot Task 31, PR #432).
- `nearestInProjectDepartment`: DEPARTMENT in the Project's Department, COMPANY anywhere, PROJECT only this Project,
  `PUBLISHED` only; `RetrievedTicketSolution.solutionScope` filled (AC-011.1–011.3).
**Files:**
- Modify: `B/retrieval/repository/SolutionRetrievalRepository.java`, `B/retrieval/service/impl/SolutionRetrievalImpl.java`,
  `B/retrieval/dto/RetrievedTicketSolution.java` (if the field is missing)
- Test: `BT/retrieval/SolutionRetrievalIT.java` (AC-010.3, AC-011.1, AC-011.2, AC-011.3)
**Dependencies:** ticket-repository Task 33; chatbot Task 31 merged
**Estimated size:** small

---

## Task 37: SimilarSolutions for ai

**Story:** STORY-015
**Feature:** similar-solutions
**Jira:** KAN-503 · after ai Task 7 (KAN-501, `feat/KAN-501-ai-issue-assist`) is on `main`; no `ai` file changes (ai design Q5)
**Description:** `SearchSimilarSolutions implements SimilarSolutions` (design, "SimilarSolutions for ai"): null
checks, `EmbeddingText` from `SolutionContent`, embedding outside a transaction, viewer through
`AccountLookupService.findActive` and `VisibleScope`, one nearest searchable ticket with a `ticket_embedding` row,
`AiUnavailableException` thrown on, the only bean, nothing of `ai` to remove (AC-015.1–015.6).
**Files:**
- Create: `B/retrieval/service/impl/SearchSimilarSolutions.java`, a native query in
  `B/retrieval/repository/SolutionRetrievalRepository.java`
- Test: `BT/retrieval/SearchSimilarSolutionsTest.java` (AC-015.2–015.5), `BT/retrieval/SearchSimilarSolutionsIT.java`
  (AC-015.1, AC-015.6)
**Dependencies:** ai's port `SimilarSolutions`, `SimilarSolution`, `SolutionContent` on `main` (ai KAN-501); Task 34
**Estimated size:** small

---

## Task 38: Nearest Jira tickets of a Project for tracker auto-assign

**Story:** STORY-016
**Feature:** nearest-jira-tickets
**Description:** `SolutionRetrieval.nearestJiraTicketsOfProject(projectId, vector, minSimilarity, limit)` returning
`List<SimilarJiraTicket(issueKey, similarity)>`: a native query on `ticket_embedding` joined to `ticket` and the
requested `project` (same `public_id` / legacy hex id join as `nearestInProjectDepartment`), `t.source IN
('JIRA_IMPORT', 'SOLUTION_FORM', 'UPDATE')`, `t.status IN ('PUBLISHED', 'NEEDS_UPDATE')`, similarity ≥ min, ordered
by distance then `ticket_id`, `LIMIT :limit`. Argument checks reuse `checkedVector` plus the null `projectId` check.
**Files:**
- Create: `search/retrieval/dto/SimilarJiraTicket.java`
- Modify: `search/retrieval/service/SolutionRetrieval.java`, `search/retrieval/service/impl/SolutionRetrievalImpl.java`, `search/retrieval/repository/SolutionRetrievalRepository.java`
- Test: `test/search/retrieval/service/impl/SolutionRetrievalImplTest.java`, `test/search/retrieval/SolutionRetrievalIT.java` (or the existing retrieval IT)
**Tests:** AC-016.1 order, limit, Project and source filter; AC-016.2 only key and similarity; AC-016.3 other Project,
MANUAL/CSV, DRAFT, below min and unknown Project left out; AC-016.4 bad arguments throw before any query; AC-016.5 no
embedding call, no `search_log`.
**Dependencies:** none
**Estimated size:** small
