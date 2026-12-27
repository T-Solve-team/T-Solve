---
module: search
date: 2026-10-25
owner: BA
---

# Spec: search

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-27 | STORY-012 | AC-012.1 names every own Department of a Project Manager, as identity AC-011.2 now grants them (KAN-676) | A person in two mapped Jira groups got no Department and lost their access. User decision 27/12 (KAN-676): several Departments, all equal |
| 2026-12-26 | STORY-001 | **KAN-670.** AC-001.3 reworded: Review due shows the date without a time. No criterion added or removed | The same date on every screen (ticket-review AC-001.10): the API sends it as 00:00, so with a time the ticket reads as already late. User decision 26/12 |
| 2026-12-24 | STORY-001, STORY-002 | AC-001.1, AC-001.3, AC-001.8 and AC-001.12 reworded: the table keeps Title, Project, Visible to, Status, Helpful, Review due and Updated (No., Department and Source go; both stay as filters and on Ticket Detail). New AC-001.21: Department, Visible to and Source sit behind "More filters". AC-002.12 reworded and new AC-002.18: an empty search names the query and offers the next step. The filter "Solution scope" is now labelled "Visible to" | UI review of 24/12: the table was wider than a 1366 px screen, and an empty result was a dead end. User decision 24/12 |
| 2026-10-25 | STORY-001..STORY-004 | Initial spec of the web app part: 6.2 Ticket List (UC-27), 6.1 Search (UC-26), 8.1 Give Feedback (UC-28) on MSW mocks; ids are UUID strings | Plan the search module's screens (KAN-147, KAN-145, KAN-148) from the 25/10 baseline (UC list, SRS_Delta §6, Report3 §III 6.1, 6.2, 8.1) and Figma; Hải Anh 25/10: the popup is a component that 5.5 mounts (Q1), UUID ids now without waiting for fe-foundation Task 10 (Q2), no search before a query (Q3), no helpful rate without Feedback (Q4); 24/10: Keyword on Enter, Ticket List sorted by Updated newest first |
| 2026-10-25 | STORY-003, STORY-004 | AC-003.5, AC-003.8, AC-003.11, AC-004.4 and the contract: the Feedback field `helpful` is named `isHelpful` and the popup prop `open` is named `isOpen`; no behaviour changes | Builder check of the plan: guideline 03 (booleans start with `is`; glossary row "Feedback: `isHelpful`"), backend `AGENTS.md` (boolean `is` prefix) and `FormModal`'s `isOpen` |
| 2026-11-05 | STORY-005..STORY-009 (new) | **Backend change.** New STORY-005 embedding pipeline (KAN-141), STORY-006 Ticket List API (KAN-147), STORY-007 search API with Ollama fallback and Search Log (KAN-144), STORY-008 Feedback API (KAN-148), STORY-009 similar-ticket suggestions (KAN-146). The backend items leave Out of Scope; Requirements 5–7, NFR 1 (Java test names), NFR 4 (contract drift found by the backend may change the feature's hooks and components), NFR 7–10, Interface Contracts (new `POST /api/v1/search/suggestions`, the search tables, the `VisibleScope` port) and Definition of Done updated. STORY-001..STORY-004 criteria unchanged; AC-001.3 and AC-002.7 may be reworded once the open questions on `project.name`, `reviewDueDate` and `resolvedAt` are answered | A task is done only with real backend and frontend (user, 05/11). User decisions of 05/11: bge-m3 query embedding ranked by cosine distance on pgvector, keyword fallback when Ollama fails or times out, a `search_log` row per search; one Feedback per user per ticket, a new one replaces the old; suggestions reuse the search ranking on the web session (Forge token out of scope); search adds its own changesets only (`ticket_embedding`, `search_log`, `ticket_feedback`, `public_id` UUID on `ticket`, `project`, `department`, `updated_at` on `ticket`); visibility through a fail-closed port until identity and project-integration provide membership. No table holds a Project name, a review due date or a resolved time, so those are open questions |
| 2026-11-05 | STORY-002, STORY-006, STORY-007 | Open questions answered: AC-006.6 `project.name` is the Project's `jira_project_key` (a stand-in until project-integration adds a name column; list, search and suggestions); AC-006.7 `reviewDueDate` is always null and its sort key falls back to the tie-breaker; AC-007.5 `resolvedAt` is the start of `resolved_date` in Asia/Ho_Chi_Minh, null without one, and becomes nullable in the contract (`TicketSearchResult`). New AC-002.15 (the card shows "Resolved —" for a null `resolvedAt`). AC-006.2 reworded and new AC-006.11, AC-006.12: a dev-only stand-in `DevAllVisibleScope`, used only when `SEARCH_DEV_SCOPE=all`; otherwise the fail-closed `NoVisibleScope`. Interface Contracts, Out of Scope and Required from other modules follow | User answers of 05/11 (Q1 A, Q2 A, Q3 A) and the user's request for a local demo path like ticket's `StubProjectAccess` |
| 2026-11-06 | STORY-005, STORY-006, STORY-007 | Builder check (CAUTION) fixes: AC-005.3 reworded (rollback by the count of search changesets; the `vector` extension stays; rollbacks that drop data are for development databases only); AC-005.7 reworded (batch `SEARCH_EMBED_BATCH`, default 4, one batch at a time, so embedding never holds more than one Ollama slot); new AC-005.9 (a ticket id that fails 3 times in a row is skipped until the backend restarts); AC-007.7 reworded (dates only as `yyyy-MM-dd`, BUG-106); `GET /api/v1/tickets` declares `400` in the contract (AC-006.9). Out of Scope: retention and access of `search_log`. No other criterion changes | Fresh builder check of 06/11; user decisions of 06/11: `SEARCH_MIN_SIMILARITY` 0.5 accepted as a tunable default; `search_log` privacy deferred to the dashboard (KAN-150) |
| 2026-11-06 | STORY-010 (new) | New STORY-010: the in-process `SolutionRetrieval` service the `chatbot` module calls for the Solutions nearest to a query vector, over every Published ticket of the Workspace with an ACTIVE Department (no Department scope, chatbot Requirement 2). Terms gain **Workspace Solution**; Interface Contracts gain the service; Definition of Done covers STORY-010. No other criterion changes | Plan of the chatbot backend (KAN-179): `backend/AGENTS.md` lets `chatbot` use search only through a `service/` interface, never its tables |
| 2026-11-07 | STORY-011 (new) | New STORY-011: `SolutionRetrieval.nearestInProjectDepartment`, the in-process retrieval the `triage` module calls for the Published tickets of the Department that owns a Project, nearest to a query vector, with the ticket's `public_id`. Terms gain **Department Solution**; Interface Contracts gain the method and `RetrievedTicketSolution`; the KAN-38 Out of Scope line now excludes only Wiki retrieval; Definition of Done covers STORY-011. No other criterion changes | Plan of the AI Solution Suggestion backend (triage STORY-005, KAN-47): sources are the Published tickets of the issue's Department (user, 07/11); `triage` may use search only through a `service/` interface |
| 2026-11-08 | STORY-011 | AC-011.1, AC-011.3 and the Interface Contract: `projectId` is the Project's `public_id` (`UUID`), not its internal id; AC-011.4 also rejects a null `projectId` | Review of Task 20 (attempt 1): after main's changeset 019 (KAN-22), the only Project id `triage` holds is `suggestion_result.project_id`, a UUID referencing `project.public_id`, and no service maps it to the internal id; `backend/AGENTS.md` makes a reference a `UUID` (user, 08/11) |
| 2026-11-17 | STORY-001 | AC-001.1, AC-001.3 and AC-001.8 reworded, Requirement 1 follows: the Ticket List table drops the Ticket ID column and starts with a "No." column (the row's position across pages, not sortable); the Title, not the Ticket ID, is the link to 5.5 Ticket Detail; Ticket ID is no longer a sortable column. The keyword still matches the Ticket ID (AC-001.4 unchanged) | KAN-360: ids are noise in the table, users open a ticket from its title (user, 17/11) |
| 2026-11-17 | STORY-006, STORY-012 (new) | New STORY-012: `MembershipVisibleScope`, the real `VisibleScope` built from the Workspace database, replaces the fail-closed `NoVisibleScope`, which is removed. The user's Departments are the ACTIVE Departments identity's `ScopeAccessService` grants (a Project Manager's own Department and the Departments of the Projects the user is a member of); the managed Projects are the user's `PROJECT_MANAGER` memberships (`ProjectMembershipLookup`); the writer is the user's account id matched against `ticket.writer_id` instead of the `ticket.writer` name. AC-006.1, AC-006.2, AC-006.11 and AC-006.12 reworded; the Visible scope term, Out of Scope, Interface Contracts (`Scope.writerId` is a `UUID`), Required from other modules and Definition of Done follow | KAN-354: on staging the Ticket List was empty for every user because no module implemented `VisibleScope`. User decisions of 17/11: Departments are the union of `app_user.department_id` and the Departments of the user's Projects; match the writer by `writer_id` |
| 2026-11-22 | STORY-005, STORY-006, STORY-007 | **Backend change.** AC-005.4: the embedded text adds the ticket's description, rows carry `text_version` 2. New AC-005.10: the catch-up job embeds again the rows of `text_version` 1 after the tickets with no row; the old vector serves until then; `ticket_embedding` gains `text_version`. AC-006.4 (Ticket List keyword) and AC-007.2 (search keyword fallback) also match the description. Interface Contracts follow | KAN-380 (the user, 22/11): find tickets by their description too, wherever `ticket_embedding` is used (chatbot, search, suggestions); re-embed without a gap in search (decision log of KAN-380) |
| 2026-11-22 | STORY-002 | 6.1 Search gets two layouts: AC-002.2 reworded (before a query the start state shows the heading "Find a Solution", one line on what is searched, and the Search box and filters centred; still no API call and no result message), AC-002.4 adds the Search box placeholder, new AC-002.16 (a query moves the Search box and filters to the top, above the results, with the focus kept in the box; removing it brings the start state back). No other criterion changes | KAN-383: the screen looked bare before a search; design option C "Search first" chosen by the user (22/11) |
| 2026-11-25 | STORY-010 | AC-010.2 reworded: each hit also carries the ticket's `public_id` (`ticketId`) for the server side; the chatbot still returns no ticket id to a client (chatbot AC-006.3). Interface Contracts: `RetrievedSolution` gains `ticketId` | chatbot STORY-014 and STORY-015 (RAG measurement) need to know which ticket a source is; decisions logged in `04-plans/chatbot/rag-eval-decisions.md` |
| 2026-11-25 | STORY-007, STORY-009 | **Backend change.** AC-007.1, AC-007.2: tickets with the same Solution count and appear once, as their best-ranked copy; suggestions (AC-009.1) rank with AC-007.1, so they follow (KAN-447) | BUG-372: 25 copies of one CSV sample Solution filled page 1 and pushed a matching ticket to rank 26; user 25/11 chose to collapse exact duplicates |
| 2026-11-25 | STORY-006 | **Backend change.** AC-006.7: `reviewDueDate` is the start of `ticket.review_due_date` in Asia/Ho_Chi_Minh while the ticket is Pending review or Changes requested, null otherwise, and its sort key sorts by it (KAN-454) | BUG-401: ticket-review now stores the due date, so the Ticket List shows "—" where the Review Queue shows a date |
| 2026-11-25 | STORY-003 | **Frontend change (KAN-389, BUG-361).** New AC-003.12 and AC-003.13: the "Give feedback" button on 5.5 Ticket Detail, shown for a Published ticket to a Ticket Resolver or Project Manager, opens `GiveFeedbackModal`; it is the component `GiveFeedbackButton` of `features/feedback`, which Ticket Detail mounts. Out of Scope no longer lists the button; the screen itself stays `ticket-repository`'s | System test W-2.14 failed (BUG-361): the popup of KAN-148 was never mounted, because ticket-repository and search each left the button out of scope. The user, 25/11: search owns the button as well as the popup, Ticket Detail only mounts it |
| 2026-11-27 | STORY-010, STORY-011 | AC-010.2, AC-011.2 and the retrieval records: Symptoms and Scope of applicability are null when blank, like Workaround. | User decision 2026-11-27 (KAN-474): a Solution requires only Root cause and Resolution steps; Symptoms, Workaround and Scope of applicability may be empty, everywhere a Solution is written. An empty section is stored as null and not shown, as Workaround already was. |
| 2026-12-05 | STORY-001, STORY-002, STORY-004, STORY-006..STORY-012, new STORY-013..STORY-015 | **Issue Assist redesign (WP-04, KAN-503).** One Solutions screen at `/solutions` merges 6.1 Search, 6.2 Ticket List and My Solutions: with no query it is the table of STORY-001, with a query the ranked cards of STORY-002. AC-001.1–001.3, AC-001.6, AC-001.7, AC-001.10, AC-002.1, AC-002.2, AC-002.5, AC-002.7, AC-002.10, AC-002.16, AC-004.1–004.3 reworded; AC-001.4 and AC-001.5 (the Ticket List keyword box) removed; new AC-001.15–001.20, AC-002.17. Searchable tickets become the Published and Needs update Solutions the user may use by Solution scope (Terms, AC-006.1, AC-006.4, AC-006.5, AC-006.9, AC-006.11, AC-007.3, AC-007.4, AC-007.7 reworded; new AC-006.13, AC-006.14, AC-012.7; the suggestions of STORY-009 follow through the searchable tickets); Feedback stays on Published Solutions (AC-008.1, AC-008.3 reworded). Retrieval follows the Solution scope (AC-010.3, AC-011.1–011.3 reworded). New STORY-013 filter options, STORY-014 Feedback event and counts for `ticket-review`, STORY-015 `SimilarSolutions` for `ai`. Requirements, Out of Scope, Interface Contracts, Required from other modules and Definition of Done follow | Brief `02-discovery/issue-assist-redesign.md` stories 44, 45, 95, 104, 105 and the Screens decision; handoff WP-04; ticket-repository STORY-011..013 (Solution scope, Draft and Needs update, version chain), triage T2 (scope of `nearestInProjectDepartment`), ticket-review D-R4 (rating event), ai STORY-007 (`SimilarSolutions`, PR #401). User decision 05/12 (grill): one screen with one search box, table without a query and cards with one; a query matches only Published and Needs update Solutions; visibility by Solution scope (Department: its Department's people, Company: every Ticket Resolver and Project Manager, Project: that Project's members); Needs update ranked as usual with a warning; one row per version chain, the highest version the user may see; "Mine" = Solutions the user wrote; filters Project, Department, Status, Solution scope, Source and Mine, their options from the backend; "% helpful (N)"; an event plus a counting service for `ticket-review`; triage retrieval by Solution scope and the Chatbot retrieval without PROJECT-scope Solutions |
| 2026-12-07 | STORY-010 | Terms "Workspace Solution", AC-010.2 and AC-010.3 reworded: `SolutionRetrieval.nearest` also returns Solutions in Needs update, and each hit carries its `status` (`PUBLISHED` or `NEEDS_UPDATE`); `RetrievedSolution` gains `status`; the Out of Scope line "until then `nearest` returns Published Solutions only" replaced. `nearestInProjectDepartment` unchanged (Published only) | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A2, fix F2): chatbot STORY-019 (KAN-504) needs Needs update sources and could never fire; brief story 95. Asked by the user (Đặng Nhật Minh) 07/12; module owner Trần Hải Anh to be told |
| 2026-12-08 | — | Required from other modules: the ticket-repository AC-008.1 and ticket-review items are no longer proposed changes (both specs now say it). No criterion changed | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` D1, B11) |

| 2026-12-20 | new STORY-016 | New STORY-016 (AC-016.1 to AC-016.5): `SolutionRetrieval.nearestJiraTicketsOfProject` returns the Jira key and similarity of the past tickets of one Project nearest to a vector, for tracker auto-assign; Interface Contracts and "Used by" follow | tracker STORY-023 (KAN-588, decision 20/12): tracker needs the Jira key to read who resolved each ticket, cannot call `ticket` (which depends on tracker), and AC-011.2 returns no Jira key |
## Requirements

### Functional
1. A Ticket Resolver or Project Manager browses the Solutions they may see on the Solutions screen without a query
   (formerly 6.2 Ticket List, UC-27), filtered and sorted, and opens a Solution's 5.5 Ticket Detail (Solution Detail)
   from its Title.
2. On the same screen, a Ticket Resolver or Project Manager searches by meaning the Published and Needs update
   Solutions they may use (formerly 6.1 Search, UC-26) with a query, filters the results, and opens a result's 5.5
   Ticket Detail.
3. A Ticket Resolver or Project Manager marks a Published ticket Helpful or Not helpful, with an optional comment,
   in the 8.1 Give Feedback popup (UC-28); a new Feedback replaces the user's previous one on that ticket.
4. Which tickets a user may see and search (the Published and Needs update Solutions the user may use by Solution
   scope, plus the tickets in other statuses the user wrote or that belong to the Projects the user manages; a query
   only the former), the ranking, the Search Log and the stored Feedback are decided by the backend; the web app
   shows what the API returns and never sends a Workspace (GBR-37).
5. The backend (`vn.tsolve.search`) embeds every Published ticket with bge-m3 and keeps the vector in pgvector
   (KAN-141), and serves the Ticket List (KAN-147), the search with its Search Log (KAN-144) and the stored Feedback
   (KAN-148) behind the contract below.
6. The backend serves the five most similar Published tickets of the user's Departments for a Jira issue's summary
   and description (KAN-146, GBR-02), with the same ranking as the search.
7. AI is optional (GBR-12): when Ollama fails or times out, the search and the suggestions still answer from a
   keyword match, and a ticket left without a vector is embedded later.
8. The Solutions screen replaces 6.1 Search, 6.2 Ticket List and My Solutions (brief, Screens): one search box, the
   filters Project, Department, Status, Solution scope, Source and Mine, one row per version chain, and a warning on
   a Solution in Needs update (brief stories 44, 45, 95, 105).
9. Who may see or use a Published or Needs update Solution follows its Solution scope everywhere in this module:
   the Solutions screen, the suggestions, Feedback, `SimilarSolutions` and the retrieval for `triage` and the
   Chatbot (ticket-repository D52).
10. The backend tells `ticket-review` when a Feedback is stored and counts the Feedback of a Solution since a time,
    so that `ticket-review` checks the helpful-rate signal without reading this module's tables (ticket-review D-R4).
11. The backend implements `ai`'s port `SimilarSolutions`: the closest Published or Needs update Solution a viewer may
    see for a draft (ai STORY-007).

### Non-Functional
1. Every acceptance criterion has a test that names its id: a frontend `it` name starts with it
   (`it('AC-001.1 …')`), a backend test method ends with it (`returnsOnlyVisibleTickets_AC_006_1`);
   `sdd.ts trace search` passes.
2. The PR passes the frontend `verify`: `format:check`, `lint`, `typecheck`, `test`, `build`, and `generate:api`
   leaves no diff.
3. No new npm dependency.
4. The screens depend only on the REST contract below: replacing the MSW mocks with the real backend needs no
   change outside the features' `mocks/` folders, except where the backend changes a contract field (recorded in
   the Changelog); then the feature's hooks and components follow the regenerated types.
5. Every id in the contract below is a UUID string (`type: string`, `format: uuid`), never a number.
6. Changes to `app/`, `shared/`, `mocks/` or `test/` (fe-foundation) are not part of this module; if one is
   needed, it is a quick change or a change request decided by the FE Lead.
7. Each backend PR passes `mvn verify` (unit tests, the Testcontainers `*IT` tests on `pgvector/pgvector:pg16`, and
   `mvn spotless:check`).
8. No new Maven dependency: vectors are written and compared with native SQL on pgvector.
9. Every schema change is a search-owned Liquibase changeset, one per commit, with a `--rollback`; no applied
   changeset is edited; no other module's Java file is changed.
10. No call to Ollama runs inside a database transaction, and no query text or ticket text is written to the
    application log (backend `AGENTS.md` §4, §9).

## User Stories

### STORY-001: Browse Solutions on the Solutions screen
- As a Ticket Resolver or Project Manager, I want one Solutions screen that lists the Solutions I may see, filtered
  by Project, Department, status, Solution scope, source and "mine", so that searching and managing Solutions are
  one place (brief stories 44, 45, 105).
- Acceptance:
  - AC-001.1: WHEN a Ticket Resolver or Project Manager opens `/solutions` with no query, THE web app SHALL show
    the Solutions screen with the Search box of STORY-002, the filters Project, Department, Status,
    Solution scope (labelled "Visible to"), Source and Mine, and a table with the columns Title, Project, Visible to,
    Status, Helpful, Review due and Updated, in that order, that fits a 1366 px wide screen without sideways scroll.
  - AC-001.2: WHEN the screen is opened with no query, filter, page or sort in the URL, THE web app SHALL call
    `GET /api/v1/tickets` with page 0, size 20 and sort `updatedAt,desc`, and no filter.
  - AC-001.3: THE web app SHALL show each row's Title as a link to 5.5 Ticket Detail of that Solution (`ticketId`), the
    Project name, the Solution scope label (Department · Whole company · This Project only), the status as a status tag (Draft ·
    Pending review · Changes requested · Published · Needs update · Rejected · Unpublished · Expired), Helpful as
    "<N>% (<count>)" from `helpfulRate` and `ratingCount`, Review due as a date without a time, and Updated as date and time;
    an empty Review due and a null `helpfulRate` SHALL show "—".
  - AC-001.6: THE Department filter SHALL offer "All Departments" (the default) and each Department of the filter
    options (STORY-013); WHEN the user picks one, THE web app SHALL reload the list from page 1 with that
    Department's id as a string in `departmentId`, and "All Departments" SHALL remove it.
  - AC-001.7: THE Source filter SHALL offer "All" (the default) and the five source labels (Solution Form · Jira import · CSV ·
    Manual · Update); THE Status filter
    SHALL offer "All statuses" (the default) and the eight status labels. WHEN the user picks a value, THE web app
    SHALL reload the list from page 1 with `source` or `status`; the default SHALL remove it.
  - AC-001.8: THE columns Title, Project, Review due and Updated SHALL be sortable; WHEN the user
    clicks a sortable header, THE web app SHALL reload the list with that sort.
  - AC-001.9: THE table SHALL show "Total N items" and pagination of 20 rows per page; WHEN the user picks a page,
    THE web app SHALL load that page with the same filters and sort.
  - AC-001.10: THE Project, Department, Status, Solution scope, Source, Mine, page and sort SHALL be kept in the URL,
    so that a reload or a shared link shows the same list, with the filter controls showing those values.
  - AC-001.11: WHILE the list is loading, THE web app SHALL show the loading state of the table (Figma 6.2 (c)).
  - AC-001.12: WHEN the API returns no ticket, THE web app SHALL show MSG04 ("No results found.") in the table
    (Figma 6.2 (b)), with "Clear filters" WHERE a filter is set; "Clear filters" SHALL remove every filter and the page
    and keep the query and the sort.
  - AC-001.13: IF the request fails with an error other than 401, THEN THE web app SHALL show the error state of
    the table with Try again, and Try again SHALL load the list again.
  - AC-001.14: THE web app SHALL show the title and every text field as plain text, never as HTML.
  - AC-001.15: THE Project filter SHALL offer "All Projects" (the default) and each Project of the filter options
    (STORY-013); WHEN the user picks one, THE web app SHALL reload the list from page 1 with that Project's id as a
    string in `projectId`, and "All Projects" SHALL remove it.
  - AC-001.16: THE Solution scope filter SHALL offer "All scopes" (the default), "Department", "Whole company" and
    "This Project only"; WHEN the user picks one, THE web app SHALL reload the list from page 1 with `scope`
    `DEPARTMENT`, `COMPANY` or `PROJECT`, and "All scopes" SHALL remove it.
  - AC-001.17: THE Mine filter SHALL be a switch "Mine", off by default; WHEN the user turns it on, THE web app SHALL
    reload the list from page 1 with `mine=true`, and turning it off SHALL remove the parameter.
  - AC-001.18: WHEN the user opens `/tickets` or `/search`, THE web app SHALL replace the URL with `/solutions`,
    keeping the parameters the Solutions screen knows (`q`, `projectId`, `departmentId`, `status`, `scope`,
    `source`, `mine`, `page`, `sort`) and dropping the others.
  - AC-001.19: WHEN the Solutions screen opens, THE web app SHALL call `GET /api/v1/tickets/filter-options` once and
    fill the Project and Department filters from its answer, sorted as returned.
  - AC-001.20: IF loading the filter options fails with an error other than 401, THEN THE web app SHALL offer only
    the default value in the Project and Department filters and SHALL still load the list or the search.
  - AC-001.21: THE web app SHALL show the filters Project, Status and Mine at once, and Department, Visible to and
    Source after a click on "More filters"; WHILE some of these three are set, THE button SHALL show how many ("More
    filters (2)"), and a link that sets one SHALL open them.

### STORY-002: Search Solutions on the Solutions screen
- As a Ticket Resolver or Project Manager, I want to search by meaning and keywords the Published and Needs update
  Solutions I may use, from the same Solutions screen, so that I find an existing Solution quickly and see which
  ones may be wrong (brief stories 44, 95).
- Acceptance:
  - AC-002.1: WHEN the URL of `/solutions` has a non-blank query, THE web app SHALL show the Search box and the
    filters of AC-001.1 at the top of the Solutions screen and the results area under them, in place of the table.
  - AC-002.2: WHILE the URL has no query, or only white space, THE web app SHALL not call the search API and SHALL
    show the table of STORY-001 under the Search box and the filters.
  - AC-002.3: WHEN the user presses Enter in the Search box with a non-blank text, THE web app SHALL call
    `GET /api/v1/search/tickets` with the trimmed text as `q`, the current filters, page 0 and size 20;
    pressing Enter with an empty or white-space text SHALL do nothing, and typing without Enter SHALL not
    search.
  - AC-002.4: THE Search box SHALL accept at most 200 characters. The box's placeholder is "For example: VPN drops
    every few minutes".
  - AC-002.5: WHILE the URL has a query, THE web app SHALL send the filters of AC-001.6, AC-001.7, AC-001.15,
    AC-001.16 and AC-001.17 as `departmentId`, `source`, `status`, `projectId`, `scope` and `mine`, and THE Status
    filter SHALL offer only "All statuses", "Published" and "Needs update"; WHEN a query is added while the Status
    filter holds another status, THE web app SHALL remove `status` from the URL.
  - AC-002.6: WHEN the user changes a filter while the URL has a query, THE web app SHALL search again from page
    1 with the new filters; WHILE the URL has no query, a filter change SHALL reload the table of STORY-001.
  - AC-002.7: THE web app SHALL show each result, in the order the API returns them, as a card with the title as
    a link to 5.5 Ticket Detail of that Solution, a line "Project · Department · <Solution scope label> · Resolved
    <date and time>", the helpful rate as "<N>% helpful (<count>)" with a thumbs-up icon, and the excerpt (Figma
    6.1).
  - AC-002.8: IF a result's `helpfulRate` is null (no Feedback yet), THEN THE web app SHALL show no helpful rate
    on that card (decision Q4).
  - AC-002.9: THE results SHALL show "Total N items" and pagination of 20 results per page; WHEN the user picks a
    page, THE web app SHALL load that page with the same query and filters.
  - AC-002.10: THE query, the filters of AC-001.10 and the page SHALL be kept in the URL, so that a reload or a
    shared link runs the same search, with the Search box and the filters showing those values.
  - AC-002.11: WHILE a search is loading, THE web app SHALL show the loading state in the results area (Figma
    6.1 (c)).
  - AC-002.12: WHEN the API returns no result, THE web app SHALL show MSG_NEW_SEARCH_1 ('No Solution matches
    "<query>".') in the results area (Figma 6.1 (b)).
  - AC-002.18: WHILE the search has no result, THE web app SHALL offer "Ask the Chatbot", which opens the Knowledge
    Chatbot, and, WHERE a filter is set, "Clear filters" (AC-001.12).
  - AC-002.13: IF the search fails with an error other than 401, THEN THE web app SHALL show the error state in
    the results area with Try again, and Try again SHALL run the same search again.
  - AC-002.14: THE web app SHALL show the title, the excerpt and every text field as plain text, never as HTML.
  - AC-002.15: IF a result's `resolvedAt` is null (the ticket has no resolved date), THEN THE web app SHALL show
    "Resolved —" in that card's line instead of a date and time.
  - AC-002.16: WHEN the URL gets a query, THE web app SHALL keep the focus in the Search box; WHEN the query is
    removed (the clear icon, or going back in history), THE web app SHALL show the table of STORY-001 with the same
    filters, from page 1.
  - AC-002.17: WHILE a result's `status` is `NEEDS_UPDATE`, THE web app SHALL show on its card a "Needs update"
    status tag and the line "This Solution may be outdated or wrong"; a `PUBLISHED` result SHALL show neither.

### STORY-003: Give Feedback popup
- As a Ticket Resolver or Project Manager, I want to say whether a Published ticket helped me, so that good
  Solutions are recognised and weak ones are improved.
- Acceptance:
  - AC-003.1: WHEN the popup is opened for a ticket, THE web app SHALL show 8.1 Give Feedback with the required
    field "Helpful?" as the two buttons Helpful and Not helpful, none selected, the optional multi-line field
    Comment, empty, and the buttons Cancel and Send (Figma 8.1).
  - AC-003.2: WHEN the user clicks Helpful or Not helpful, THE web app SHALL show that button as selected and the
    other as not selected.
  - AC-003.3: IF the user clicks Send with neither button selected, THEN THE web app SHALL show MSG01 ("The
    Helpful? field is required.") under the field and SHALL send nothing (Figma 8.1 (b)).
  - AC-003.4: IF the user clicks Send with a Comment longer than 500 characters, THEN THE web app SHALL show
    MSG02 ("Comment must not exceed 500 characters.") under the field and SHALL send nothing.
  - AC-003.5: WHEN the user clicks Send with a valid form, THE web app SHALL call
    `PUT /api/v1/tickets/{ticketId}/feedback` with `isHelpful` (true for Helpful) and the trimmed Comment as
    `comment`, or null when it is empty or white space.
  - AC-003.6: WHEN the request succeeds, THE web app SHALL close the popup and show MSG26 ("Thank you for your
    feedback.") as a success toast (Figma 8.1 (c)).
  - AC-003.7: WHILE the request is running, THE web app SHALL show Send as loading and SHALL not send the form a
    second time.
  - AC-003.8: IF the API answers with a field error on `isHelpful` or `comment`, THEN THE web app SHALL show that
    error's message (by its `code`) under the field and SHALL keep the popup open with what the user entered.
  - AC-003.9: IF the request fails with another error than 401 or a field error, THEN THE web app SHALL keep
    the popup open with what the user entered and show the message of the error's `code`, or MSG06 when it
    has none.
  - AC-003.10: WHEN the user clicks Cancel or the close icon, THE web app SHALL close the popup and send
    nothing; the next opening SHALL start empty (AC-003.1).
  - AC-003.11: THE popup SHALL be the component `GiveFeedbackModal` exported by `features/feedback/index.ts`,
    with the props `ticketId` (UUID string), `isOpen` and `onClose`, so that 5.5 Ticket Detail can mount it behind
    its "Give feedback" button (decision Q1).
  - AC-003.12: WHILE Ticket Detail (5.5) shows a `PUBLISHED` ticket, THE web app SHALL show a "Give feedback"
    button on that screen to a user who holds TICKET_RESOLVER or PROJECT_MANAGER, and no such button for any other
    status or role or while the ticket is loading or failed to load (KAN-389, BUG-361).
  - AC-003.13: WHEN the user clicks "Give feedback", THE web app SHALL open the popup of STORY-003 for that ticket's
    id; the button SHALL be the component `GiveFeedbackButton` exported by `features/feedback/index.ts` with the
    prop `ticketId`, reading the ticket with the query 5.5 Ticket Detail already uses, so it adds no request
    (KAN-389).

### STORY-004: Mocks behind the contract
- As a developer, I want realistic mocks behind the contract, so that the three screens can be built and shown
  before the backend exists.
- Acceptance:
  - AC-004.1: WHILE mock mode is on, THE MSW handler of `GET /api/v1/tickets` SHALL return at least 25 tickets
    that cover every status, every source and every Solution scope, spread over the Departments of the fixture users
    with their ids as strings, with UUID `ticketId`s, typed with the generated types; THE MSW handler of
    `GET /api/v1/tickets/filter-options` SHALL return the Projects and Departments of those tickets.
  - AC-004.2: THE list mock SHALL apply `departmentId`, `projectId`, `source`, `status`, `scope`, `mine` (the tickets
    of the signed-in fixture user), the sort of AC-001.8 and the paging, and SHALL return `reviewDueDate` only for
    Pending review and Changes requested tickets.
  - AC-004.3: THE MSW handler of `GET /api/v1/search/tickets` SHALL return only the Published and Needs update mock
    tickets whose title or Solution text contains `q` (case-insensitive), apply the filters of AC-004.2 and the
    paging, and SHALL return `helpfulRate` null for at least one ticket and at least one Needs update ticket.
  - AC-004.4: THE MSW handler of `PUT /api/v1/tickets/{ticketId}/feedback` SHALL answer 204 for a valid body,
    400 with field error MSG01 on `isHelpful` when it is missing, 400 with field error MSG02 on `comment` when it is
    longer than 500 characters, and 404 for an unknown or not Published ticket.

### Terms of the backend stories

Used by STORY-005 to STORY-015:
- **Visible scope:** what the search-owned port `VisibleScope` answers for the signed-in user: the user's
  Departments, the Projects the user manages, the Projects the user is a member of, and the user's account id as the
  `ticket.writer_id` of the user's own tickets (Interface Contracts, STORY-012). Request filters only narrow it.
- **Usable by the user (Solution scope):** a ticket of Solution scope `DEPARTMENT` whose Project's Department is one
  of the user's Departments; of scope `COMPANY`, whatever its Department; of scope `PROJECT`, whose Project is one
  the user is a member of or manages (ticket-repository D52; user decision 05/12).
- **Searchable ticket:** a ticket whose status is `PUBLISHED` or `NEEDS_UPDATE`, whose Project's Department has
  status `ACTIVE`, and that is usable by the user (UC-26, GBR-02). An Unpublished ticket, a Draft or a ticket of a
  deleted Department is never searchable; a replaced version is Unpublished (ticket-repository D51), so a version
  chain has at most one searchable ticket.
- **Ranking:** STORY-007's way of ordering searchable tickets for a text (AC-007.1, AC-007.2), reused by STORY-009.
- **Workspace Solution:** the Solution of a ticket whose status is `PUBLISHED` or `NEEDS_UPDATE`, whose Project's
  Department has status `ACTIVE` and whose Solution scope is not `PROJECT`, whatever Department the asking user
  belongs to (chatbot Requirement 2 and STORY-019, GBR-36). Used by STORY-010.
- **Department Solution:** a ticket within scope of a given Project (triage T2): `PUBLISHED`, its Project's
  Department `ACTIVE`, and of Solution scope `DEPARTMENT` in the given Project's Department (`project.department_id`),
  of scope `COMPANY` in any Department, or of scope `PROJECT` in the given Project only. Used by STORY-011.

### STORY-005: Embed Published tickets
- As a Ticket Resolver or Project Manager, I want every Published ticket to carry a meaning vector, so that search
  and suggestions find it by meaning (KAN-141).
- Acceptance:
  - AC-005.1: THE search changesets SHALL add to `ticket`, `project` and `department` a column `public_id UUID NOT
    NULL` with `DEFAULT gen_random_uuid()` and a unique constraint, giving every existing row its own value, and SHALL
    add to `ticket` a column `updated_at TIMESTAMPTZ NOT NULL` set to `created_at` for existing rows, to the insert
    time for new rows, and to the time of the change on every later `UPDATE` of the row (a database trigger).
  - AC-005.2: THE search changesets SHALL create the tables `ticket_embedding`, `search_log` and `ticket_feedback`
    with the columns and constraints of Interface Contracts, each following the tenant-table convention (singular
    name, `<table>_id UUID PRIMARY KEY DEFAULT gen_random_uuid()`, no `workspace_id`, `TIMESTAMPTZ NOT NULL`
    timestamps), and SHALL enable the `vector` extension when it is missing.
  - AC-005.3: THE search changesets SHALL each hold one logical change and a `--rollback` that undoes it, so that
    rolling back all search changesets (by their count) leaves the schema as it was before them, except the `vector`
    extension, which stays; the rollbacks of the changesets that drop data (`public_id`, `search_log`,
    `ticket_feedback`) are for development databases only.
  - AC-005.4: WHEN a `TicketsPublishedEvent` is committed, THE backend SHALL embed, after the commit and on a
    background thread, each listed ticket that is still `PUBLISHED`, from the text "title, description, Symptoms,
    Root cause, Resolution steps, Workaround" (the sections present, one per line; the description added by KAN-380),
    with the `ai` module's `EmbeddingClient` (bge-m3, 1024 dimensions), and SHALL store one `ticket_embedding` row per
    ticket with `text_version` 2, replacing an older row of that ticket.
  - AC-005.5: THE embedding SHALL never run inside a database transaction and SHALL never change the result or the
    response of the import that published the tickets.
  - AC-005.6: IF the `EmbeddingClient` fails or times out (`AiUnavailableException`), THEN THE backend SHALL write
    no `ticket_embedding` row for that batch, log the failure with the internal ticket ids only (no ticket text), and
    leave those tickets to the catch-up job (AC-005.7).
  - AC-005.7: WHILE a `PUBLISHED` ticket has no `ticket_embedding` row, THE catch-up job SHALL embed it, at most
    `SEARCH_EMBED_BATCH` tickets (default 4) per run, lowest internal id first, one run every
    `SEARCH_EMBED_CATCH_UP_DELAY` (default 60 s) after the previous run ends, so that tickets published before this
    change or while Ollama was down get a vector; THE listener and the job SHALL send at most one batch to Ollama at a
    time, in batches of at most `SEARCH_EMBED_BATCH` tickets.
  - AC-005.8: IF an id of the event names no ticket, or a ticket that is no longer `PUBLISHED`, THEN THE backend SHALL
    skip that id and still embed the others.
  - AC-005.9: IF the embedding of a ticket id fails 3 times in a row, THEN THE catch-up job SHALL skip that id until the
    backend restarts and SHALL log the skip with the id only; a success SHALL reset the count, and a later
    `TicketsPublishedEvent` for that id SHALL still embed it.
  - AC-005.10: WHILE a `PUBLISHED` ticket's `ticket_embedding` row has `text_version` 1, THE catch-up job SHALL embed
    it again as in AC-005.4 (now with the description), after every `PUBLISHED` ticket with no row, in the batches of
    AC-005.7 and with the skip of AC-005.9, and SHALL leave its old row in use by the search, the suggestions and the
    chatbot until the new one replaces it (KAN-380; the column comes from a new changeset, 1 for existing rows).

### STORY-006: Serve the Ticket List from the backend
- As a Ticket Resolver or Project Manager, I want 6.2 Ticket List to show the real tickets I may see, so that I
  follow the knowledge of my Departments and Projects (KAN-147, UC-27).
- Acceptance:
  - AC-006.1: WHEN a user holding TICKET_RESOLVER or PROJECT_MANAGER calls `GET /api/v1/tickets`, THE backend SHALL
    return, as `TicketSummaryPage`, only the tickets whose Project's Department has status `ACTIVE` and that are
    either searchable tickets (`PUBLISHED` or `NEEDS_UPDATE` and usable by the user), or in another status and
    written by the user (`ticket.writer_id` equals the visible scope's writer id) or in a Project the user manages
    (UC-27).
  - AC-006.2: THE backend SHALL take the user's Departments, managed Projects and writer id only from the port
    `VisibleScope`, answered by `MembershipVisibleScope` (STORY-012) unless the dev scope of AC-006.11 is on.
  - AC-006.3: WHEN no page, size or sort is given, THE backend SHALL return page 0 of 20 rows sorted by `updatedAt`
    descending; THE sort keys `sourceTicketId`, `title`, `project`, `reviewDueDate` and `updatedAt` SHALL sort in the
    asked direction, with the internal ticket id descending as the last tie-breaker.
  - AC-006.4: WHEN filters are given, THE backend SHALL combine `keyword`, `departmentId`, `projectId`, `source`,
    `status`, `scope` and `mine=true`, those given, with AND inside the AC-006.1 scope: the trimmed keyword SHALL match,
    case-insensitively and with `%` and `_` taken literally, a part of the Ticket ID, the title, the description
    (KAN-380) or a Solution section (Symptoms, Root cause, Resolution steps, Workaround, Scope); a blank keyword SHALL
    be ignored; `departmentId` and `projectId` SHALL match the `public_id` of the ticket's Department and Project;
    `scope` SHALL match the ticket's Solution scope; `mine=true` SHALL keep only the tickets whose `writer_id` is the
    visible scope's writer id; a value that matches no ticket of the AC-006.1 scope SHALL give an empty page.
  - AC-006.5: THE backend SHALL return each row's `ticketId`, `project.projectId` and `department.departmentId` as
    the `public_id` of the ticket, Project and Department; `sourceTicketId` as `ticket.ticket_id`; the Department's
    `name`; `source`, `status` and `solutionScope` as stored; `helpfulRate` as in AC-007.4 and `ratingCount` as the
    number of the ticket's `ticket_feedback` rows; and `updatedAt` as `ticket.updated_at`.
  - AC-006.6: THE backend SHALL return `project.name` as the Project's `jira_project_key` (e.g. ITSUP) in every
    `TicketProject` it answers (Ticket List, search, suggestions), and the `project` sort key SHALL sort by it; this
    is a stand-in until project-integration adds a Project name column.
  - AC-006.7: WHILE a ticket is `PENDING_REVIEW` or `CHANGES_REQUESTED`, THE backend SHALL return `reviewDueDate`
    as the start of `ticket.review_due_date` in Asia/Ho_Chi_Minh (null without one), and null in any other status;
    THE sort key `reviewDueDate` SHALL sort by that value, then by the tie-breaker of AC-006.3 (BUG-401).
  - AC-006.8: IF the caller has no session, THEN THE backend SHALL answer 401 with MSG07; IF the caller holds neither
    TICKET_RESOLVER nor PROJECT_MANAGER, THEN THE backend SHALL answer 403 with MSG08 and return no ticket.
  - AC-006.9: IF `keyword` is longer than 100 characters, THEN THE backend SHALL answer 400 with field error MSG02 on
    `keyword`; IF `departmentId` or `projectId` is not a UUID, `source`, `status` or `scope` is not a contract value,
    `mine` is not `true` or `false`, `page` is negative, `size` is outside 1..100, or the sort key is not one of
    AC-006.3, THEN THE backend SHALL answer 400 with MSG06.
  - AC-006.10: THE endpoints of STORY-006 to STORY-009 SHALL accept no Workspace parameter, header or body field and
    SHALL answer for the Workspace of the request's host only (GBR-37); an unknown query parameter such as
    `workspaceId` SHALL change nothing in the answer.

  - AC-006.11: WHERE `SEARCH_DEV_SCOPE` is exactly `all` (local demo only), THE backend SHALL use the dev stand-in
    `DevAllVisibleScope` instead of `MembershipVisibleScope`: every user's Departments SHALL be every Department with status
    `ACTIVE`, the managed and member Projects every Project, and the writer none; THE backend SHALL log one warning at
    startup that the dev scope is on.
  - AC-006.12: IF `SEARCH_DEV_SCOPE` is unset, empty or any other value than `all`, THEN THE backend SHALL use
    `MembershipVisibleScope` (AC-006.2, STORY-012) and SHALL not create `DevAllVisibleScope`, so that every deployed
    environment answers from Workspace membership.
  - AC-006.13: WHEN several versions of a chain are in scope, THE backend SHALL keep (for tickets linked by
    `replaces`, ticket-repository AC-013.1, in the AC-006.1 scope) the one with the highest version number and only
    then apply the filters of AC-006.4, so that each chain is at most one row, counted once in the total (brief
    story 105; user decision 05/12).
  - AC-006.14: IF no version of a chain is in the AC-006.1 scope, THEN THE backend SHALL return no row for that chain,
    even when the user may open another version through Ticket Detail.

### STORY-007: Search Published tickets on the backend
- As a Ticket Resolver or Project Manager, I want my query ranked by meaning over the Published tickets of my
  Departments, and still answered when the AI is down, so that I find an existing Solution (KAN-144, UC-26).
- Acceptance:
  - AC-007.1: WHEN a TICKET_RESOLVER or PROJECT_MANAGER sends `q`, THE backend SHALL embed the trimmed `q`
    (`GET /api/v1/search/tickets`) with the `EmbeddingClient` and return, as `TicketSearchResultPage`, only
    searchable tickets with a `ticket_embedding` row whose cosine similarity to the query (1 − cosine distance) is at
    least `SEARCH_MIN_SIMILARITY` (default 0.5), most similar first, the internal ticket id as the tie-breaker; page 0
    of 20 results when no page or size is given. Tickets with the same Solution (identical Symptoms, Root cause,
    Resolution steps, Workaround and Scope) SHALL count and appear once, as their first copy in this order (BUG-372).
  - AC-007.2: IF the query embedding fails or times out (`AiUnavailableException`), THEN THE backend SHALL answer
    200 from a keyword match instead: searchable tickets whose title, description (KAN-380), Symptoms or Resolution
    steps contain the trimmed
    `q` (case-insensitive, `%` and `_` taken literally), newest `resolved_date` first with tickets without one last,
    the internal ticket id descending as the tie-breaker, with the same filters and paging and the same one copy per
    Solution as AC-007.1.
  - AC-007.3: WHEN filters are given, THE backend SHALL combine `departmentId`, `projectId`, `source`, `status`,
    `scope`, `mine=true`, `resolvedFrom` and `resolvedTo`, those given, with AND inside the searchable tickets, matching
    `departmentId`, `projectId`, `scope` and `mine` as in AC-006.4 and `status` as stored; `resolvedFrom` and
    `resolvedTo` SHALL include both days and SHALL not match a ticket without a `resolved_date`; a value that matches
    no searchable ticket SHALL give an empty page.
  - AC-007.4: THE backend SHALL return each result's `ticketId`, `project` and `department` as in AC-006.5 and
    AC-006.6, the `title`, its `status` (`PUBLISHED` or `NEEDS_UPDATE`) and `solutionScope`, an `excerpt` of the
    Symptoms followed by the Resolution steps with white space collapsed to single spaces and cut to at most 200
    characters, `helpfulRate` as the rounded percent (half up) of the ticket's `ticket_feedback` rows rated
    `HELPFUL`, or null when the ticket has none, and `ratingCount` as the number of those rows.
  - AC-007.5: THE backend SHALL return `resolvedAt` as the start (00:00) of the ticket's `resolved_date` in
    Asia/Ho_Chi_Minh, as a date-time with its offset (e.g. `2026-10-01T00:00:00+07:00`), and as null when the ticket
    has no `resolved_date`.
  - AC-007.6: WHEN a search of page 0 is answered, THE backend SHALL write one `search_log` row with the user's id,
    the Department of `departmentId` (null when none was given), the trimmed `q`, channel `WEB`, `result_count` equal
    to the total number of matching results, `is_fallback` true when AC-007.2 answered, and the time; a request for
    another page SHALL write no row.
  - AC-007.7: IF `q` is missing or blank, THEN THE backend SHALL answer 400 with field error MSG01 on `q`; IF `q` is
    longer than 200 characters, THEN 400 with field error MSG02 on `q`; IF `resolvedFrom` is after `resolvedTo`, THEN
    400 with MSG39; IF `departmentId`, `projectId`, `source`, `scope`, `mine`, `page` or `size` is not valid (AC-006.9
    rules), `status` is not `PUBLISHED` or `NEEDS_UPDATE`, or a date is not
    `yyyy-MM-dd` with a four-digit year (BUG-106), THEN 400 with MSG06; in each case THE backend SHALL call no
    embedding and write no `search_log` row.
  - AC-007.8: IF the caller has no session, THEN THE backend SHALL answer 401 with MSG07; IF the caller holds neither
    TICKET_RESOLVER nor PROJECT_MANAGER, THEN THE backend SHALL answer 403 with MSG08, call no embedding and write no
    `search_log` row.
  - AC-007.9: THE backend SHALL send only the query text to Ollama for a search and SHALL write neither the query
    nor any ticket text to the application log.

### STORY-008: Store Feedback on the backend
- As a Ticket Resolver or Project Manager, I want my Helpful or Not helpful answer kept, so that the helpful rate of
  a Solution reflects what users found (KAN-148, UC-28).
- Acceptance:
  - AC-008.1: WHEN a TICKET_RESOLVER or PROJECT_MANAGER sends Feedback, THE backend SHALL store it: on
    `PUT /api/v1/tickets/{ticketId}/feedback` with a valid body for a `PUBLISHED` searchable ticket (by its
    `public_id`), the
    user's Feedback with rating `HELPFUL` when `isHelpful` is true and `NOT_HELPFUL` when it is false, the trimmed
    `comment` (null when it is null, empty or white space) and channel `WEB`, and SHALL answer 204 with no body.
  - AC-008.2: WHEN the user already has Feedback on that ticket, THE backend SHALL replace its rating, comment,
    channel and `updated_at`, so that a user has at most one `ticket_feedback` row per ticket, also when two requests
    of the same user arrive at the same time.
  - AC-008.3: IF `ticketId` is not the `public_id` of a `PUBLISHED` searchable ticket, THEN THE backend SHALL answer
    404 with MSG04 and store nothing (unknown id, not `PUBLISHED` (a ticket in Needs update included), a Department
    that is not `ACTIVE`, or not usable by the user).
  - AC-008.4: IF `isHelpful` is missing or null, THEN THE backend SHALL answer 400 with field error MSG01 on
    `isHelpful`; IF `comment` is longer than 500 characters, THEN 400 with field error MSG02 on `comment`; IF
    `ticketId` is not a UUID, THEN 400 with MSG06; in each case nothing is stored.
  - AC-008.5: IF the caller has no session, THEN THE backend SHALL answer 401 with MSG07; IF the caller holds neither
    TICKET_RESOLVER nor PROJECT_MANAGER, THEN THE backend SHALL answer 403 with MSG08 and store nothing.

### STORY-009: Suggest similar tickets for a Jira issue
- As a Ticket Resolver, I want the five Published tickets most like an issue's summary and description, so that the
  Issue Panel can show me a known Solution (KAN-146, UC-26, GBR-02).
- Acceptance:
  - AC-009.1: WHEN a TICKET_RESOLVER or PROJECT_MANAGER asks for suggestions, THE backend SHALL rank
    (`POST /api/v1/search/suggestions`, valid body) the searchable tickets with AC-007.1 for the text "trimmed
    summary, a blank line, trimmed description" (the summary alone when the description is null or blank) and return
    at most 5 `TicketSearchResult` items with the fields of AC-007.4 and AC-007.5, most similar first.
  - AC-009.2: IF the embedding fails or times out, THEN THE backend SHALL answer 200 from the keyword match of
    AC-007.2 on the trimmed summary, at most 5 items.
  - AC-009.3: WHEN suggestions are answered, THE backend SHALL write one `search_log` row with the user's id, no
    Department, the trimmed summary as the query, channel `ISSUE_PANEL`, `result_count` equal to the number of items
    returned, and `is_fallback` true when AC-009.2 answered.
  - AC-009.4: IF `summary` is missing or blank, THEN THE backend SHALL answer 400 with field error MSG01 on
    `summary`; IF `summary` is longer than 255 characters or `description` longer than 32767 characters (the Jira
    field limits), THEN 400 with field error MSG02 on that field; in each case THE backend SHALL call no embedding and
    write no `search_log` row.
  - AC-009.5: IF the request has no web session, THEN THE backend SHALL answer 401 with MSG07 (a Forge Invocation
    Token alone does not count); IF the caller holds neither TICKET_RESOLVER nor PROJECT_MANAGER, THEN 403 with MSG08.

### STORY-010: Retrieve Solutions for the Chatbot
- As the `chatbot` module, I want the Workspace Solutions nearest in meaning to a question, so that the Knowledge
  Chatbot answers only from Published knowledge and from Solutions in Needs update, which it shows with a warning
  (KAN-179, chatbot STORY-005, STORY-019).
- Acceptance:
  - AC-010.1: WHEN `SolutionRetrieval.nearest(queryVector, minSimilarity, limit)` is called, THE backend SHALL return
    at most `limit` Workspace Solutions that have a `ticket_embedding` row whose cosine similarity to `queryVector`
    is at least `minSimilarity`, most similar first, the internal ticket id as the tie-breaker.
  - AC-010.2: THE backend SHALL return each hit with the ticket's `public_id` as `ticketId`, its Symptoms, Root
    cause, Resolution steps, Workaround and Scope of applicability (Symptoms, Workaround and Scope null when blank), its
    `status` (`PUBLISHED` or `NEEDS_UPDATE`) and its similarity; it SHALL
    return no title, Project, Department, writer, snapshot or Evidence, and the `ticketId` is for the server side
    only (chatbot AC-006.3, GBR-36).
  - AC-010.3: IF a ticket is unpublished, inactive, restricted to its Project or too far, THEN THE backend SHALL
    leave it out (neither `PUBLISHED` nor `NEEDS_UPDATE`, its Department not `ACTIVE`, its Solution scope `PROJECT`,
    or its similarity below `minSimilarity`) and SHALL return an empty list when none is left.
  - AC-010.5: IF an argument is out of range, THEN THE service SHALL throw `IllegalArgumentException` and SHALL run
    no query (`queryVector` without 1024 dimensions, `minSimilarity` outside 0 to 1, or `limit` below 1).
  - AC-010.4: THE service SHALL take no user, Workspace or Department argument and SHALL call no `EmbeddingClient`
    (the caller embeds the question), write no `search_log` row and log no Solution text.

### STORY-011: Retrieve the Solutions within scope of a Project for the AI Solution Suggestion
- As the `triage` module, I want the Published Solutions within scope of the issue's Project nearest in meaning to a
  new Jira issue, so that the AI Solution Suggestion uses only knowledge it may use there (KAN-47, triage STORY-005,
  triage T2).
- Acceptance:
  - AC-011.1: WHEN `nearestInProjectDepartment(projectId, queryVector, minSimilarity, limit)` is called, THE backend SHALL return at most `limit` Department Solutions of the Project whose `public_id` is `projectId`
    (Solution scope `DEPARTMENT` in its Department, `COMPANY` anywhere, `PROJECT` in this Project only)
    that have a `ticket_embedding` row whose cosine similarity to `queryVector` is at least `minSimilarity`, most
    similar first, the internal ticket id as the tie-breaker.
  - AC-011.2: THE backend SHALL return each hit with the ticket's `public_id`, Symptoms, Root cause, Resolution steps,
    Workaround, Scope of applicability (Symptoms, Workaround and Scope null when blank), its Solution scope
    (`DEPARTMENT`, `COMPANY` or `PROJECT`) and similarity; it SHALL return no title, Jira key, Project, Department,
    writer, snapshot or Evidence.
  - AC-011.3: IF a ticket is not `PUBLISHED` (Needs update included), of an inactive Department, outside the scope of AC-011.1 (scope `DEPARTMENT` of another Department, scope `PROJECT` of another Project) or below `minSimilarity`, THEN THE backend SHALL leave it out, and SHALL return an empty list when no Project has `public_id` `projectId`.
  - AC-011.4: IF an argument is out of range, THEN THE service SHALL throw `IllegalArgumentException` and SHALL run
    no query (`projectId` null, `queryVector` without 1024 dimensions, `minSimilarity` outside 0 to 1, or `limit` below 1).
  - AC-011.5: THE service SHALL take no user argument and SHALL call no `EmbeddingClient`, write no `search_log`
    row and log no Solution text.

### STORY-012: Visible scope from Workspace membership
- As a Ticket Resolver or Project Manager, I want the Ticket List, search, suggestions and Feedback to know my
  Departments, my managed Projects and my own tickets, so that I see the real tickets I may see instead of nothing
  (KAN-354, UC-26, UC-27).
- Acceptance:
  - AC-012.1: WHEN `MembershipVisibleScope.of(user)` is called, THE backend SHALL answer as the user's Departments, by
    internal id, every Department with status `ACTIVE` for which identity's
    `ScopeAccessService.canAccessDepartment(user.id, department.public_id)` is true (a Project Manager's own
    Departments, and the Departments of the Projects the user is a counted member of).
  - AC-012.2: THE backend SHALL answer as the user's managed Projects, by internal id, the Projects of
    `ProjectMembershipLookup.findProjects(user.id)` whose `roleInProject` is `PROJECT_MANAGER`.
  - AC-012.3: THE backend SHALL answer as the writer id the user's account id (`TSolveUser.id`), and the Ticket List
    SHALL match it against `ticket.writer_id`; a ticket without a `writer_id` (an imported ticket) SHALL never match
    by writer.
  - AC-012.4: IF identity grants the user no Department and the user manages no Project, THEN THE backend SHALL
    answer no Department and no managed Project, so that the Ticket List holds only the user's own tickets that are
    not `PUBLISHED`, and search and suggestions find nothing and Feedback answers 404.
  - AC-012.5: THE backend SHALL read the scope from the Workspace database of the request on every call, with no
    cache, so that a membership or Department change applies from the next request.
  - AC-012.6: WHILE `SEARCH_DEV_SCOPE` is not `all`, THE backend SHALL have `MembershipVisibleScope` as its only
    `VisibleScope` bean; the class `NoVisibleScope` SHALL no longer exist.
  - AC-012.7: THE backend SHALL answer as the user's member Projects, by internal id, every Project of
    `ProjectMembershipLookup.findProjects(user.id)`, whatever its `roleInProject`, so that a Solution of scope
    `PROJECT` is usable by the members and the Project Managers of its Project.

### STORY-013: Filter options of the Solutions screen
- As a Ticket Resolver or Project Manager, I want the Project and Department filters to offer the Projects and
  Departments of the Solutions I may see, so that I can narrow the list to a whole-company Solution of another
  Department too (brief story 44; user decision 05/12).
- Acceptance:
  - AC-013.1: WHEN a Ticket Resolver or Project Manager asks for filter options, THE backend SHALL return
    (`GET /api/v1/tickets/filter-options`) as `SolutionFilterOptions` each Project and each Department of the tickets of the
    AC-006.1 scope once, as `TicketProject` and `TicketDepartment` (AC-006.5, AC-006.6), each list sorted by name.
  - AC-013.2: IF the caller has no session, THEN THE backend SHALL answer 401 with MSG07; IF the caller holds neither
    TICKET_RESOLVER nor PROJECT_MANAGER, THEN THE backend SHALL answer 403 with MSG08 and return no option.
  - AC-013.3: IF the user may see no ticket, THEN THE backend SHALL answer 200 with two empty lists.

### STORY-014: Tell `ticket-review` about Feedback
- As the `ticket-review` module, I want to know when a Feedback is stored and how many Helpful and Not helpful
  Feedback a Solution got since a time, so that I check the helpful-rate signal of Needs update without reading the
  tables of `search` (ticket-review D-R3, D-R4, AC-017.1).
- Acceptance:
  - AC-014.1: WHEN a Feedback is stored or replaced (AC-008.1, AC-008.2), THE backend SHALL publish one
    `TicketFeedbackChangedEvent` with the ticket's `public_id`, delivered to listeners only after the transaction
    commits.
  - AC-014.2: IF storing the Feedback fails or is rejected (AC-008.3, AC-008.4, AC-008.5), THEN THE backend SHALL
    publish no `TicketFeedbackChangedEvent`.
  - AC-014.3: WHEN `TicketFeedbackCounts.since(ticketId, since)` is called, THE backend SHALL return as
    `FeedbackCounts` the number of `HELPFUL` and of `NOT_HELPFUL` `ticket_feedback` rows of the ticket whose
    `public_id` is `ticketId` with `updated_at` after `since`, or of all its rows when `since` is null.
  - AC-014.4: IF no ticket has `public_id` `ticketId`, THEN THE service SHALL return zero for both counts; IF
    `ticketId` is null, THEN it SHALL throw `IllegalArgumentException` and run no query.
  - AC-014.5: THE service SHALL take no user argument, SHALL return no comment and no user, and SHALL log no Feedback
    text.

### STORY-015: Find the Solution closest to a draft for `ai`
- As the `ai` module, I want the Published or Needs update Solution a viewer may see that is closest in meaning to a
  draft, so that the Resolver is told before sending a near-duplicate (ai STORY-007, brief story 32).
- Acceptance:
  - AC-015.1: WHEN `SimilarSolutions.closest(viewerUserId, content)` is called, THE backend SHALL embed with the
    `EmbeddingClient` the text built from `content` as in AC-005.4 (the summary in place of the title, then the
    description, Symptoms, Root cause, Resolution steps and Workaround, the parts present, one per line), and SHALL
    return the searchable ticket of the account whose id is `viewerUserId` (Visible scope of STORY-012) with a
    `ticket_embedding` row of the highest cosine similarity, as `SimilarSolution` with its `public_id`, its title and
    that similarity; the internal ticket id SHALL be the tie-breaker.
  - AC-015.2: IF there is no candidate, THEN THE service SHALL return an empty `Optional` (the viewer has no
    searchable ticket with a `ticket_embedding` row, or no account has id `viewerUserId`).
  - AC-015.3: IF the embedding fails or times out (`AiUnavailableException`), THEN THE service SHALL throw it on and
    run no query, so that `ai` returns no merge suggestion (ai AC-007.3).
  - AC-015.4: IF `viewerUserId` or `content` is null, THEN THE service SHALL throw `IllegalArgumentException` and call
    no embedding.
  - AC-015.5: THE service SHALL call the embedding outside any database transaction, write no `search_log` row and
    log no text of `content` or of a Solution.
  - AC-015.6: THE backend SHALL provide the only `SimilarSolutions` bean, so that `ai`'s stand-in that returns no
    Solution is no longer used.

### STORY-016: Find the Jira tickets of a Project nearest to an issue for tracker auto-assign
- As the `tracker` module, I want the Jira keys of the past tickets of a Project nearest in meaning to a new issue, so
  that it can read from Jira who resolved each one and assign the issue to that Resolver (tracker STORY-023, KAN-588).
- Acceptance:
  - AC-016.1: WHEN `nearestJiraTicketsOfProject(projectId, queryVector, minSimilarity, limit)` is called, THE backend SHALL return at most `limit` tickets of the Project whose `public_id` is `projectId`, of source `JIRA_IMPORT`, `SOLUTION_FORM` or `UPDATE`, with status `PUBLISHED` or `NEEDS_UPDATE` and a `ticket_embedding` row whose cosine similarity to `queryVector` is at least `minSimilarity`, most similar first, the internal ticket id as the tie-breaker.
  - AC-016.2: THE backend SHALL return each hit as `SimilarJiraTicket` with the ticket's Ticket ID (`source_ticket_id`, the Jira key) and the similarity only; it SHALL return no title, Solution text, writer or Solution scope.
  - AC-016.3: IF a ticket is of another Project, of another source, in any other status or below `minSimilarity`, THEN THE backend SHALL leave it out, and SHALL return an empty list when no Project has `public_id` `projectId`.
  - AC-016.4: IF an argument is out of range, THEN THE service SHALL throw `IllegalArgumentException` and SHALL run no query (`projectId` null, `queryVector` without 1024 dimensions, `minSimilarity` outside 0 to 1, or `limit` below 1).
  - AC-016.5: THE service SHALL take no user argument and SHALL call no `EmbeddingClient`, write no `search_log` row and log no ticket key or text.

## Out of Scope
- Changing who belongs to a Department or Project: `MembershipVisibleScope` only reads identity's rule (STORY-012);
  the dev stand-in of AC-006.11 is for a local demo only and is never set in a deployed environment.
- Privacy of `search_log` (user, 06/11): no retention period yet; it is decided with the dashboard (KAN-150) by
  Hải Anh with the BA. Until then only Admin may read the table (no API of this module returns it), and the
  application log never holds the query (AC-007.9).
- A dev-only signed-in user for the local demo: no such path exists in the backend today; the web session principal
  `TSolveUser` comes with `identity` (sign-in on Keycloak).
- The Forge Invocation Token for `POST /api/v1/search/suggestions`, the Issue Panel UI and its call from Jira
  (`jira-app`, `platform`); the endpoint uses the web session for now (AC-009.5).
- Removing a ticket's vector when it is Unpublished or its Department is deleted: no such event exists today; the
  queries filter on `PUBLISHED` and an `ACTIVE` Department instead (searchable ticket). A later event may delete it.
- An approximate-nearest-neighbour index (HNSW, IVFFlat) on `ticket_embedding`; the search compares every candidate
  vector exactly until the volume needs one.
- Binding the background embedding to a Workspace (`TenantContext`, JobRunr jobs of `worker`): today the backend
  has one tenant database; the binding comes with `platform` STORY-002 and `worker`.
- The row policy of the tenant row guard (platform AC-001.29) on the three search tables, unless the guard is on
  `main` when the changesets are written; then they follow it.
- Retrieval of Wiki documents (KAN-38); the ticket retrieval for the Chatbot and triage is STORY-010 and STORY-011.
- Converting or dropping the legacy table `reuse_record` (platform AC-001.21).
- 5.5 Ticket Detail itself (`ticket-repository`); it only mounts `GiveFeedbackButton` (AC-003.13).
- Showing the user's previous Feedback in the popup; a new Feedback replaces it on the backend (UC-28).
- Row actions, row selection, export and polling of the Solutions table.
- A keyword search of the Solutions in other statuses than Published and Needs update: a query matches only those two
  (user decision 05/12), and the Ticket List keyword box (formerly AC-001.4, AC-001.5) is gone; `GET /api/v1/tickets`
  keeps its `keyword` parameter, which the web app no longer sends.
- The Resolved date filter on the web app: `GET /api/v1/search/tickets` keeps `resolvedFrom` and `resolvedTo`, which
  the web app no longer sends.
- The warning on a Chatbot source in Needs update (`chatbot` STORY-019); this module only returns its `status`
  (AC-010.2). `nearestInProjectDepartment` keeps Published Solutions only (AC-011.3), so a Solution in Needs update
  is never sent in the Automatic comment (triage AC-006.3).
- The use count of a Solution (how often it answered an Issue; `triage`, `tracker`): the Solutions screen shows the
  helpful rate and its number of ratings only (user decision 05/12).
- Feedback on a Solution in Needs update: Give feedback stays on Published Solutions (AC-003.12, AC-008.3).
- Solution Detail and its list of versions with the changes between them (ticket-repository AC-013.12, AC-013.15).
- My Solutions on My Profile (retired by `identity` on 2026-12-23): the Mine filter of the Solutions screen replaces
  it, and My Profile links to it (`identity` AC-003.25).
- The navigation menu entry "Solutions" in place of "Search" and "Ticket List" (`fe-foundation`).
- Checking the helpful-rate signal and moving a Solution to Needs update (`ticket-review` AC-017.1); this module only
  publishes the event and counts (STORY-014).
- Changing the ids of `DepartmentRef`, `ProjectRef` or the session (`fe-foundation` Task 10, `ticket-review`).

## Interface Contracts

### Exposed by this module
REST, in `frontend/openapi/tsolve-api.yaml`, served by the backend `vn.tsolve.search` (STORY-006 to STORY-009,
STORY-013).
Every id is a UUID string: the `public_id` of the ticket, Project or Department, never the internal BIGINT key.
401 answers MSG07, 403 MSG08, 404 MSG04; a field error carries its MSG code (MSG01, MSG02) on the field.

```yaml
GET /api/v1/tickets?keyword=&departmentId=&projectId=&source=&status=&scope=&mine=&page=&size=&sort=   # tag tickets, operationId getTickets
  keyword:      string, optional, maxLength 100   # Ticket ID, title or Solution text (not sent by the web app)
  departmentId: string (uuid), optional           # omitted = every Department the user may see
  projectId:    string (uuid), optional
  source:       TicketSource, optional
  status:       TicketStatus, optional
  scope:        SolutionScope, optional
  mine:         boolean, optional, default false  # true = written by the user
  # one row per version chain, its highest version the user may see (AC-006.13)
  page, size, sort: the shared Page, Size, Sort parameters; default sort updatedAt,desc
  200:      TicketSummaryPage
  400:      ProblemDetail (field error MSG02 on keyword; MSG06 for a bad value, paging or sort)   # AC-006.9
  401, 403: ProblemDetail
  # sort keys: sourceTicketId, title, project, reviewDueDate, updatedAt

GET /api/v1/tickets/filter-options                # tag tickets, operationId getSolutionFilterOptions (STORY-013)
  200:      SolutionFilterOptions
  401, 403: ProblemDetail

GET /api/v1/search/tickets?q=&departmentId=&projectId=&source=&status=&scope=&mine=&resolvedFrom=&resolvedTo=&page=&size=   # tag search, operationId searchTickets
  q:            string, required, minLength 1, maxLength 200
  departmentId: string (uuid), optional
  projectId:    string (uuid), optional
  source:       TicketSource, optional
  status:       PUBLISHED | NEEDS_UPDATE, optional
  scope:        SolutionScope, optional
  mine:         boolean, optional, default false
  resolvedFrom: string (date), optional          # day included
  resolvedTo:   string (date), optional          # day included
  page, size:   the shared Page and Size parameters (ranked by relevance, no sort)
  200:      TicketSearchResultPage
  400, 401, 403: ProblemDetail

PUT /api/v1/tickets/{ticketId}/feedback          # tag feedback, operationId giveFeedback
  ticketId: string (uuid)
  body:     TicketFeedbackRequest
  204:      no body                              # the user's Feedback on this ticket, replacing any previous one
  400:      ProblemDetail (field errors: MSG01 on isHelpful, MSG02 on comment)
  401, 403, 404: ProblemDetail

POST /api/v1/search/suggestions                  # tag search, operationId suggestTickets (KAN-146)
  body:     TicketSuggestionRequest
  200:      TicketSearchResult[]                 # at most 5, most similar first; empty array when none
  400:      ProblemDetail (field errors: MSG01 on summary, MSG02 on summary or description)
  401, 403: ProblemDetail
TicketSuggestionRequest:
  required: [summary]
  summary:     string, minLength 1, maxLength 255     # the Jira issue summary
  description: string | null, maxLength 32767        # the Jira issue description as plain text

TicketStatus: DRAFT | PENDING_REVIEW | CHANGES_REQUESTED | PUBLISHED | NEEDS_UPDATE | REJECTED | UNPUBLISHED | EXPIRED   # DRAFT, NEEDS_UPDATE: ticket-repository
TicketSource: SOLUTION_FORM | JIRA_IMPORT | CSV | MANUAL | UPDATE   # UPDATE: a new version (ticket-repository D46)
SolutionScope: DEPARTMENT | COMPANY | PROJECT                       # ticket-repository D52
TicketProject:    { required: [projectId, name],    projectId: uuid,    name: string }   # name = jira_project_key for now (AC-006.6)
TicketDepartment: { required: [departmentId, name], departmentId: uuid, name: string }
SolutionFilterOptions: { required: [projects, departments], projects: TicketProject[], departments: TicketDepartment[] }   # each sorted by name
TicketSummary:
  required: [ticketId, sourceTicketId, title, project, department, source, status, solutionScope, helpfulRate, ratingCount, reviewDueDate, updatedAt]
  ticketId:       uuid
  sourceTicketId: string                 # the Ticket ID shown, e.g. ITSUP-1031
  title:          string
  project:        TicketProject
  department:     TicketDepartment
  source:         TicketSource
  status:         TicketStatus
  solutionScope:  SolutionScope
  helpfulRate:    integer 0–100 | null   # as TicketSearchResult
  ratingCount:    integer >= 0           # number of Feedback rows
  reviewDueDate:  date-time | null       # only while Pending review or Changes requested
  updatedAt:      date-time
TicketSummaryPage:      { required: [content, page], content: TicketSummary[],      page: PageMetadata }
TicketSearchResult:
  required: [ticketId, title, project, department, status, solutionScope, excerpt, helpfulRate, ratingCount, resolvedAt]
  ticketId:      uuid
  title:         string
  project:       TicketProject
  department:    TicketDepartment
  status:        PUBLISHED | NEEDS_UPDATE
  solutionScope: SolutionScope
  excerpt:       string                  # short excerpt of the Symptoms and Resolution steps, plain text
  helpfulRate:   integer 0–100 | null    # rounded percent of Helpful Feedback; null = no Feedback yet
  ratingCount:   integer >= 0            # number of Feedback rows
  resolvedAt:    date-time | null        # start of resolved_date in Asia/Ho_Chi_Minh; null = no resolved date
TicketSearchResultPage: { required: [content, page], content: TicketSearchResult[], page: PageMetadata }
TicketFeedbackRequest:
  required: [isHelpful]
  isHelpful: boolean
  comment: string | null, maxLength 500
```

Web app component, exported by `frontend/src/features/feedback/index.ts`:

```ts
GiveFeedbackModal(props: { ticketId: string; isOpen: boolean; onClose: () => void })
```

Search tables (tenant changelog, search-owned changesets; AC-005.1, AC-005.2):

```sql
ticket      + public_id UUID NOT NULL DEFAULT gen_random_uuid() UNIQUE, + updated_at TIMESTAMPTZ NOT NULL (trigger)
project     + public_id UUID NOT NULL DEFAULT gen_random_uuid() UNIQUE
department  + public_id UUID NOT NULL DEFAULT gen_random_uuid() UNIQUE

ticket_embedding
  ticket_embedding_id UUID PK DEFAULT gen_random_uuid()
  ticket_id           BIGINT NOT NULL UNIQUE  FK ticket(id) ON DELETE CASCADE
  embedding           vector(1024) NOT NULL
  model               VARCHAR(50) NOT NULL    -- e.g. bge-m3
  text_version        SMALLINT NOT NULL       -- 1: title + Solution; 2: title + description + Solution (KAN-380)
  created_at, updated_at TIMESTAMPTZ NOT NULL DEFAULT now()

search_log                                     -- append-only (baseline T-Solve_Database_Tables §search_log)
  search_log_id  UUID PK DEFAULT gen_random_uuid()
  user_id        UUID NOT NULL                 FK app_user(id)
  department_id  BIGINT NULL                   FK department(department_id)   -- the departmentId filter
  query          TEXT NOT NULL
  channel        VARCHAR(20) NOT NULL CHECK IN ('WEB', 'ISSUE_PANEL', 'CHATBOT')
  result_count   INTEGER NOT NULL CHECK >= 0
  is_fallback    BOOLEAN NOT NULL              -- the keyword fallback answered (AC-007.2)
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()

ticket_feedback                                -- one row per (ticket, user); a new Feedback replaces it
  ticket_feedback_id UUID PK DEFAULT gen_random_uuid()
  ticket_id      BIGINT NOT NULL               FK ticket(id)
  user_id        UUID NOT NULL                 FK app_user(id)
  rating         VARCHAR(20) NOT NULL CHECK IN ('HELPFUL', 'NOT_HELPFUL')
  comment        TEXT NULL CHECK char_length <= 500
  channel        VARCHAR(20) NOT NULL CHECK IN ('WEB', 'ISSUE_PANEL')
  created_at, updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
  UNIQUE (ticket_id, user_id)
```

Search-owned port (AC-006.2, STORY-012):

```java
package vn.tsolve.search.scope.service;
public interface VisibleScope {
    Scope of(TSolveUser user);
    /** Internal ids; writerId is the ticket.writer_id of the user's own tickets (the account id), empty when none.
     *  memberProjectIds: every Project of the user's memberships, managed ones included (AC-012.7). */
    record Scope(Set<Long> departmentIds, Set<Long> managedProjectIds, Set<Long> memberProjectIds,
                 Optional<UUID> writerId) {}
}
// vn.tsolve.search.scope.service.impl.MembershipVisibleScope: from identity's ScopeAccessService and
//   ProjectMembershipLookup (the default; STORY-012)
// vn.tsolve.search.scope.service.impl.DevAllVisibleScope: only when SEARCH_DEV_SCOPE=all (local demo; AC-006.11)
```

In-process service for the `chatbot` module (STORY-010):

```java
package vn.tsolve.search.retrieval.service;
public interface SolutionRetrieval {
    /** Workspace Solutions nearest to queryVector (bge-m3, 1024 dims), most similar first; AC-010.1 to AC-010.5. */
    List<RetrievedSolution> nearest(float[] queryVector, double minSimilarity, int limit);
}
// vn.tsolve.search.retrieval.dto
public record RetrievedSolution(
        UUID ticketId, // ticket.public_id, server side only (AC-010.2)
        String symptoms, String rootCause, String resolutionSteps, String workaround, String scopeOfApplicability,
        TicketStatus status, // PUBLISHED or NEEDS_UPDATE (AC-010.2, chatbot STORY-019)
        double similarity) {} // symptoms, workaround and scopeOfApplicability null when blank
```

Same service, for the `triage` module (STORY-011):

```java
// vn.tsolve.search.retrieval.service.SolutionRetrieval
    /** Department Solutions of the Project's Department nearest to queryVector, most similar first; AC-011.1 to AC-011.5. */
    List<RetrievedTicketSolution> nearestInProjectDepartment(
            UUID projectId, float[] queryVector, double minSimilarity, int limit); // projectId = project.public_id
// vn.tsolve.search.retrieval.dto
public record RetrievedTicketSolution(
        UUID ticketId, String symptoms, String rootCause, String resolutionSteps, String workaround,
        String scopeOfApplicability, String solutionScope, double similarity) {}
// ticketId = ticket.public_id; symptoms, workaround, scopeOfApplicability null when blank;
// solutionScope = DEPARTMENT, COMPANY or PROJECT (AC-011.2)
```

For the `tracker` module (STORY-016):

```java
// vn.tsolve.search.retrieval.service.SolutionRetrieval
    /** Jira tickets of one Project nearest to queryVector, most similar first; AC-016.1 to AC-016.5. */
    List<SimilarJiraTicket> nearestJiraTicketsOfProject(
            UUID projectId, float[] queryVector, double minSimilarity, int limit); // projectId = project.public_id
// vn.tsolve.search.retrieval.dto
public record SimilarJiraTicket(String issueKey, double similarity) {} // issueKey = ticket.source_ticket_id
```

For the `ticket-review` module (STORY-014):

```java
// vn.tsolve.search.feedback.event
public record TicketFeedbackChangedEvent(UUID ticketId) {} // ticket.public_id; listeners run after commit (AC-014.1)

// vn.tsolve.search.feedback.service
public interface TicketFeedbackCounts {
    /** Feedback of the ticket with updated_at after since (all when since is null); AC-014.3 to AC-014.5. */
    FeedbackCounts since(UUID ticketId, Instant since);
    record FeedbackCounts(long helpful, long notHelpful) {}
}
```

For the `ai` module (STORY-015): `search` implements `ai`'s port as declared there (ai STORY-007), unchanged:

```java
public interface SimilarSolutions {
    /** The closest Solution to the content among the Published and Needs update Solutions the viewer may see. */
    Optional<SimilarSolution> closest(UUID viewerUserId, SolutionContent content);
}
public record SimilarSolution(UUID solutionId, String title, double similarity) {} // cosine similarity, 0–1
// SolutionContent(String summary, String description, SolutionSections sections): ai's record
// vn.tsolve.search.retrieval.service.impl.SearchSimilarSolutions: the only bean (AC-015.6)
```

### Required from other modules
- `fe-foundation` (done): routes `/search` and `/tickets` for Ticket Resolver and Project Manager,
  `paths.ticketDetail`, the session `departments`, `DataTable` (loading, error with Try again, empty MSG04,
  pagination, sort), `EmptyState`, `ErrorState`, `LoadingState`, `FormModal`, `StatusTag`, `TICKET_SOURCE_LABELS`,
  `useListSearchParams`, `PAGE_SIZE`, the MSG catalog (MSG01, MSG02, MSG04, MSG06, MSG26), the fixture users.
- `ticket-repository` (later): the tickets and Solutions that are listed and searched; 5.5 Ticket Detail mounts
  `GiveFeedbackModal`; its `GET /api/v1/tickets/{ticketId}` takes the same `ticket.public_id` as these APIs.
- `ticket` (done): the `ticket` table and `vn.tsolve.ticket.event.TicketsPublishedEvent` (internal ticket ids),
  published inside the import transaction.
- `ai` (done): `vn.tsolve.ai.client.EmbeddingClient` (bge-m3, 1024 dimensions) and `AiUnavailableException` on a
  failure or timeout (`AI_EMBED_TIMEOUT`).
- `identity` (done): `ScopeAccessService.canAccessDepartment` and `ProjectMembershipLookup.findProjects`, which
  `MembershipVisibleScope` reads (STORY-012); the session principal `TSolveUser` (its `id` is `app_user.id`).
- `project-integration` / `workspace`: the `project` and `department` tables of changeset `002` (search adds only
  `public_id`); the session `departments` of the web app carry `department.public_id` as `departmentId`.
- `ticket-review` (done): `ticket.review_due_date`, set when a ticket enters review (AC-006.7).
- `project-integration` (later): a Project name column; until then `project.name` is `jira_project_key` (AC-006.6),
  changed in one mapping line (the `project_name` expression).
- `platform`: `TenantContext` and the tenant row guard; the search tables follow them when they reach `main`.
- Change 2026-12-05 (Issue Assist redesign):
  - `ticket-repository` STORY-011 to STORY-013: the `ticket.scope` column (Solution scope), the statuses `DRAFT` and
    `NEEDS_UPDATE`, the source `UPDATE`, and `version` and `replaces` on `ticket` (AC-006.13).
  - `ticket-repository` AC-008.1: Ticket Detail opens every Solution this module lists, a `COMPANY` Solution of
    another Department and a `PROJECT` Solution for a member of its Project included (ticket-repository AC-008.1,
    08/12).
  - `ai` STORY-007: the port `SimilarSolutions`, `SimilarSolution`, `SolutionContent` and `SolutionSections`
    (STORY-015).
  - `ticket-review` D-R4: listens to `TicketFeedbackChangedEvent` and calls `TicketFeedbackCounts` (STORY-014)
    (named in its "Required from other modules", 08/12).
  - `triage` T2: reads the Solution scope of each hit of `nearestInProjectDepartment` (AC-011.2).
  - `tracker` STORY-023: `nearestJiraTicketsOfProject` for auto-assign (STORY-016, 20/12).
  - `identity`: `ProjectMembershipLookup.findProjects` for every role (AC-012.7); removing My Solutions from My
    Profile (Proposed shared change).
  - `fe-foundation`: one menu entry "Solutions" (`/solutions`) for Ticket Resolver and Project Manager in place of
    "Search" and "Ticket List" (Proposed shared change).

## Definition of Done
- [ ] Every acceptance criterion of STORY-001 to STORY-015 has a test that names its AC id;
      `sdd.ts trace search` passes
- [ ] The frontend `verify` passes on each frontend PR; `mvn verify` passes on each backend PR
- [ ] Each screen runs against the real backend (mock mode off) with the generated client pulled from it
- [ ] The search changesets apply on an empty database and on a copy of `main`'s schema, and roll back
- [ ] Each PR is reviewed by the FE Lead
- [ ] Minh (`ticket-repository`) is told how to mount `GiveFeedbackModal` on 5.5
- [ ] The `ticket-review`, `triage`, `ai`, `identity` and `fe-foundation` owners are told about
      `TicketFeedbackChangedEvent`, `TicketFeedbackCounts`, the Solution scope of `nearestInProjectDepartment`,
      `SimilarSolutions`, the Mine filter and the `/solutions` route

<!-- ACCEPTANCE CRITERIA: one testable statement per item, id AC-<story>.<n> (never reuse a
     removed id), in EARS form: THE <system> SHALL <response>, optionally led by
     WHEN <trigger>, WHILE <state>, IF <unwanted condition> THEN, or WHERE <feature is included>.
     A story with a WHEN criterion also gets an IF … THEN criterion for its failure path.
     OUT OF SCOPE: name what is excluded, so it is not built by accident; adding it later is a
     spec change (Changelog row, re-approval).
     OPEN QUESTIONS: where the answer is missing, write [NEEDS CLARIFICATION: <question>] and ask
     the user — never fill the gap with a guess. `bun harnessclaude/hooks/sdd.ts check <module>`
     fails while any remain.
     SPEC EDIT RULE: Any edit to this file that changes business logic, requirements, stories, or
     acceptance criteria MUST add a new row to the Changelog table above (Date, Story if
     applicable, Change summary, Reason). Once the user has approved the spec, any edit locks the
     module's code until they approve the new version (`sdd.ts approve <module>`). -->
