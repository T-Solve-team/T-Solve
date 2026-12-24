---
module: triage
date: 2026-11-02
owner: BA
---

# Spec: triage

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-11-02 | STORY-001..STORY-002 | Initial frontend-only spec for 10.1 Suggestion History and read-only 10.2 Triage Result Detail on MSW | KAN-149, current module map and tracker record; the 01/11 Jira update removed the obsolete class/routing behavior |
| 2026-11-04 | STORY-003..STORY-004 | Add the backend history and detail APIs; ids become BIGINT, the issue summary is dropped and the Project is shown by its Jira project key; define the `sources_used` JSON shape and Wiki availability through a wiki port; reword AC-001.7, AC-001.12 and AC-002.1 | KAN-149 is done only with FE and BE (user, 04/11); BIGINT ids per "T-Solve Database Tables" 31/10 and the tables on main; no table stores an issue summary or Project name |
| 2026-11-04 | STORY-001..STORY-004 | Ids in the API follow the team's shared id type (today the session `ProjectMembership.projectId`) instead of int64 | The session `/me` contract still uses UUID; a triage-only int64 would not match the Project filter. The team decides the id type for all tables and APIs (user, 04/11) |
| 2026-11-04 | STORY-003..STORY-004 | "Required from other modules" names the triage ports `ManagedProjects`, `WikiDocumentAccess` and `JiraSite` and their fail-closed stand-ins; the backend no longer waits for KAN-117 | User chose on 04/11 to build the backend now with ports; neither `main` nor KAN-117 has `project_membership` or `jira_site_url`. No acceptance criterion changes |
| 2026-11-07 | STORY-005 (new) | **Backend.** New STORY-005: a `triage-suggestion` tenant job, queued when the tracker records a new issue, embeds the issue summary and description, retrieves the Published tickets of the Project's Department (search STORY-011) and Company-wide Wiki documents (port `WikiSourceRetrieval`, stand-in `NoWikiSources`), keeps at most 5 sources at or above `SUGGESTION_MIN_SIMILARITY` (default 0.7) and fills the existing `suggestion_result` row. Builder check: issue text capped at 8000 characters, AC-005.6/005.9 worded on what a test can see, single-Workspace queueing until Jira App requests are bound to a Workspace (user, 07/11). Functional 5, Non-Functional 4 and 5, Out of Scope, Interface Contracts and Required from other modules follow | KAN-47 backend service only (user, 07/11): API-06 is in tracker (KAN-22); tuning the threshold on KAN-49 data is a later round; on AI failure JobRunr retries and the row stays NULL/[] with a log, no status column |
| 2026-11-08 | STORY-005 | **Triage builds the suggestion; the tracker runs the job.** Triage implements the tracker's port `SuggestionSearch.suggest(projectId, summary, description)` and returns an `IssueSuggestion`; it queues, reads and writes nothing. Removed AC-005.1, AC-005.2, AC-005.9 and AC-005.10 (covered by tracker AC-011.1, 011.2, 011.6, 011.7, 011.9). Reworded AC-005.3 to AC-005.8 to the port (`projectId` is the Project's `public_id`; sources as `SuggestionSource`; failures throw without text). Added AC-005.13 (blank summary, no model call) and AC-005.14 (the only `SuggestionSearch` bean; the tracker's stand-in `StubSuggestionSearch` and `TSOLVE_STUB_SUGGESTION` are deleted). Functional 5, Non-Functional 4 and 5, Out of Scope, Interface Contracts, Required from other modules and Definition of Done follow | main already has the job (KAN-22, #160): it stores the issue text, queues the job on the worker, stores the answer and posts it (KAN-131), and declares `SuggestionSearch` for KAN-47 with a stand-in; the planned `IssueRecordedEvent` and triage job would duplicate it (user, 08/11) |
| 2026-11-17 | STORY-003, STORY-004 | AC-003.1 narrowed: only Projects that are `ACTIVE`, in an `ACTIVE` Department, managed by an `ACTIVE` account that holds the PROJECT_MANAGER Role (the import access rule). "Required from other modules": `ManagedProjects` and `JiraSite` are now read from `project_membership` and the Workspace's `jira_site_address`; the stand-ins `NoManagedProjects` and `NoJiraSite` are deleted (KAN-347, KAN-348) | User 17/11: a Removed Project's results leave the history; `project_membership` (identity) and `workspace.jira_site_address` (KAN-344/349) are on main |
| 2026-12-05 | STORY-005, new STORY-006..010 | **Issue Assist redesign.** AC-005.4, AC-005.7 and AC-005.11 reworded: only Published Tickets within their Solution scope are sources; the threshold is the Project's confidence threshold (default `SUGGESTION_MIN_SIMILARITY`); with no Ticket at or above it there is no suggestion, Wiki or not. New STORY-006 (Confidence and the Project settings, AC-006.1–006.6), STORY-007 (Simple or Complex, Possible duplicate, AC-007.1–007.9), STORY-008 (mark a suggestion wrong, AC-008.1–008.7), STORY-009 (Issue Assist list and detail, AC-009.1–009.11), STORY-010 (accuracy by threshold, AC-010.1–010.4). Decisions T1–T9; Requirements 6–9, Non-Functional 4, Out of Scope, Interface Contracts follow | Grill session 05/12/2026 (Q6, Q14, Q16, Q21, Q29–Q31), change brief `02-discovery/issue-assist-redesign.md`, ticket-repository STORY-011 (Solution scope) and ticket-review D-R5 (`SuggestionWrongMarks`); user decision 05/12: the suggestion keeps using Wiki pages, while the Confidence counts Tickets only |
| 2026-12-08 | STORY-005, STORY-007, STORY-008, STORY-009, new STORY-011, STORY-012 | T4: new Complex reason ASKED_BEFORE (an Issue created from Ask T-Solve), checked after ASSIST_OFF; the Possible duplicate and the Knowledge gap event whatever the reason. AC-005.3: `suggest` gains `askedBefore`; new AC-007.10. T6, AC-008.1, AC-008.6, AC-009.8: a Resolver of the Project is `ProjectRoles.isResolver`, as in identity and jira-app. New STORY-011 (AC-011.1–011.3) publishes `TriageKnowledgeGapEvent`; new STORY-012 (AC-012.1–012.3) the `IssueAssistPanel` service for jira-app. Interface Contracts and Required from other modules follow | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A5, D5, B4, B5; fixes F5, F-B). The brief runs duplicate detection for every new Issue; triage and identity read "Resolver of the Project" two ways; knowledge-gap and jira-app named ports triage did not offer. Recommended options taken (user, 08/12: fix them all) |
| 2026-12-15 | STORY-011 | AC-011.1: the event is published in the transaction that stores the issue's `issue_embedding` row, not the one that stores the suggestion result | The suggestion result is stored by the tracker's job (`fillSuggestion`), and triage's `SuggestionGenerator` runs outside a transaction, so the old wording needs a tracker change. The embedding row is triage's and is what AC-011.2 checks (user, 15/12, KAN-569) |
| 2026-12-16 | STORY-005, STORY-009 | T4 and T9 completed; new AC-005.15: a Ticket of scope PROJECT is left out of the sources unless the best Ticket itself is of scope PROJECT, so the Automatic comment never holds its text; new AC-009.12: a suggested solution built from a Ticket of scope PROJECT is shown only to a Resolver or a Project Manager of the issue's Project | Spec review 16/12: T4 looked only at the best Ticket, so a lower-ranked restricted Solution still reached the chat model and the public Jira comment, against the brief ("Security-Level Solutions are never used for the Automatic comment"); Issue Assist hid the restricted source but showed the Reporter the text built from it. User decision 16/12 (Đặng Nhật Minh) |
| 2026-12-18 | STORY-001, STORY-003 | AC-001.3 reworded: the Project filter offers the Projects of the new `GET /api/v1/suggestion-results/projects` instead of the session's managed Projects. New AC-003.7 serves that list with the AC-003.1 rule. Interface Contracts follow | BUG-321 (KAN-580): the session's Projects carry no Project or Department status, so a Removed Project was offered and then refused with 403 MSG08. User 18/12: a new triage endpoint, path `/suggestion-results/projects` |
| 2026-12-18 | STORY-007 | T5: "no close recorded by the tracker" now covers an issue a person closes in Jira, because the tracker publishes "issue closed" for every move into the Done category and "issue reopened" for every move out (tracker AC-019.6, AC-019.7). AC-007.5 is unchanged; its listener must be idempotent, since one close can arrive twice | Open point A4, user decision 18/12 (design E12): an issue closed by a person stayed a duplicate candidate |
| 2026-12-24 | STORY-009 | New AC-009.13 and AC-009.14: a Project Manager reassigns the Resolver on the web Issue Assist detail | tracker AC-021.3 (endpoint since 09/12) and jira-app Out of Scope place this on the web detail, but no web criterion or screen existed. System audit, under the user's delegation of 23/12 |
| 2026-12-24 | STORY-009 | AC-009.7: an already decided Possible duplicate is refused with 409 | With the buttons in the Jira panel too (KAN-554), a page opened earlier could send the opposite decision after a colleague decided. Independent review of PR #709, under the user's delegation of 23/12 |
| 2026-12-24 | STORY-009 | AC-009.2 and AC-009.10: the Issue Assist list and detail show the issue's title | Independent system review: people could not recognise an issue by its key alone. User decision 24/12 |

## Decisions of the Issue Assist redesign (2026-12-05)

| # | Question | Decision |
|---|----------|----------|
| T1 | Confidence | The highest cosine similarity between the issue and a Published Ticket within scope (T2). No LLM confirmation (Q6). Wiki pages never count toward it. |
| T2 | Tickets within scope for a Project | Published Tickets of scope DEPARTMENT in the Project's Department, of scope COMPANY in any Department, and of scope PROJECT in this Project only (ticket-repository D52). |
| T3 | The threshold | Per Project, from the port `AssistSettings` (`project-integration`, Project Detail); a Project with no value, and every Project while the stand-in is in place, uses `SUGGESTION_MIN_SIMILARITY` (default 0.7). Below it: no suggestion at all (Q16). At or above it, Tickets and Company-wide Wiki pages at or above the same threshold are the sources, at most 5 (user decision 2026-12-05). |
| T4 | Simple | Assist is on for the Project, the Confidence reaches the threshold, the best Ticket's scope is not PROJECT (a Jira security level is never sent automatically, Q30; a lower-ranked Ticket of scope PROJECT is left out of the sources, AC-005.15), and there is no Possible duplicate (Q14). The tracker did not say the Reporter already asked T-Solve (label `tsolve-asked`). Otherwise Complex, with the first reason that applies: ASSIST_OFF, ASKED_BEFORE, BELOW_THRESHOLD, RESTRICTED_SOURCE, POSSIBLE_DUPLICATE. Whatever the reason, the Possible duplicate is computed and returned (AC-007.3) and the Knowledge gap event of STORY-011 is published (decision 08/12). |
| T5 | Possible duplicate | An issue of the same Project that is still open (no close recorded by the tracker) whose stored embedding has similarity at or above `TRIAGE_DUPLICATE_SIMILARITY` (default 0.85) with the new issue; the most similar one is reported. Triage stores each new issue's embedding for this (table `issue_embedding`) and marks it closed on the tracker's "issue closed" event, which the tracker publishes for every move into the Done category, whoever made it (tracker AC-019.7). |
| T6 | Who marks a suggestion wrong, confirms or dismisses a duplicate, and the reasons | A Resolver of the issue's Project: `ProjectRoles.isResolver(account, project)` (identity ID18, AC-015.1; a Project Manager of that Project is not one, decision 08/12), the same rule as jira-app's "Resolver member". A wrong mark: once per issue, with one reason NOT_RELEVANT, OUTDATED, INCORRECT or OTHER (OTHER needs a text of at most 500 characters). Stored in `suggestion_wrong_mark` and served to `ticket-review` through `SuggestionWrongMarks` (one mark per Ticket of the suggestion). |
| T7 | Who sees the Issue Assist screen | A Project Manager: the issues of the Projects they manage; a Ticket Resolver: the issues of the Projects they are a member of; an Employee: the issues they reported (their account's email equals the reporter's Jira email). |
| T8 | Outcome of an issue | Read from the tracker (port `IssueOutcomes`): WAITING_FOR_REPORTER, SOLVED_AUTOMATICALLY, CLOSED_NO_RESPONSE, HANDED_TO_PERSON, REOPENED or NO_SUGGESTION, and its timeline. Triage only shows them. |
| T9 | Sources a viewer may not see | A Ticket the viewer may not open (ticket-repository AC-008.1/008.2) or a Wiki page not available to them is not listed; the screen shows "N restricted sources" instead. The suggested solution itself is hidden only when a Ticket of scope PROJECT is among its sources and the viewer is neither a Resolver nor a Project Manager of the issue's Project (AC-009.12). |

## Requirements

### Functional
1. A Project Manager views the AI Solution Suggestion results of Projects they manage in screen 10.1.
2. A Project Manager opens a result in the read-only 10.2 detail popup, including its suggested solution, source summary and reporter answer.
3. History and detail use the existing Workspace site and role model. The server decides Project access; the web app never supplies a Workspace selector.
4. The backend serves the history and detail from the tenant `suggestion_result` table, scoped to the Projects the signed-in user manages.
5. When the tracker's suggestion job asks for the AI Solution Suggestion of a new Jira issue (tracker STORY-011), the backend builds it from the Published tickets of the Project's Department and Company-wide Wiki documents that pass the relevance threshold and returns it for the tracker to store; otherwise it returns none (STORY-005).
6. The suggestion carries a Confidence: the best Published Ticket within its Solution scope; below the Project's threshold there is no suggestion (STORY-006).
7. Every new issue is classified Simple or Complex with a reason, and a Possible duplicate among the open issues of its Project is reported (STORY-007).
8. A Ticket Resolver marks a suggestion wrong with a reason; the marks feed the Needs update signal of `ticket-review` (STORY-008).
9. The Issue Assist screen shows, to Project Managers, Resolvers and Reporters, what T-Solve did with each issue, and Project Detail shows the suggestion accuracy at each threshold (STORY-009, STORY-010).

### Non-Functional
1. Each acceptance criterion has a test named with its id, and `sdd.ts trace triage` passes.
2. The frontend checks `format:check`, `lint`, `typecheck`, `test`, `build` and deterministic `generate:api` pass; the backend `mvn verify` (tests and `spotless:check`) passes.
3. Use the existing UI kit, generated API client, TanStack Query and MSW; add no npm dependency or shared/app source edit.
4. The backend code lives in `vn.tsolve.triage` and adds no Maven dependency. It never changes the tracker's entity or table. STORY-005 returns the suggestion and the tracker stores it; triage writes only its own tables `issue_embedding` (STORY-007) and `suggestion_wrong_mark` (STORY-008).
5. STORY-005 calls the embedding and chat models outside any database transaction, runs only inside the tracker's suggestion job, and never logs, or puts in an exception message, the issue text, source text or suggested solution.

## User Stories

### STORY-001: View suggestion history
- As a Project Manager, I want to review suggestion results of my Projects so that I can see which suggestions helped reporters.
- Acceptance:
  - AC-001.1: WHEN a Project Manager opens `/triage-history`, THE frontend SHALL show screen 10.1 with columns Issue, Sources, Suggested solution and Reporter's answer, ordered by newest result first.
  - AC-001.2: WHEN the list first opens, THE frontend SHALL request page 0, size 20 and newest-first order from the proposed history API without a Project, answer or date filter.
  - AC-001.3: THE Project filter SHALL offer exactly the Projects returned by `GET /api/v1/suggestion-results/projects` (AC-003.7), labelled by their Jira project key, after All managed Projects; THE answer filter SHALL offer All answers, Solved, Not solved and No answer; THE date filter SHALL offer a paired inclusive calendar-day range.
  - AC-001.4: WHEN the user changes a filter, THE frontend SHALL combine the selected filters, return to page 1 and retain them in the URL across reload and browser Back navigation.
  - AC-001.5: IF the date range in the URL is incomplete, malformed or reversed, THEN THE frontend SHALL show MSG39 beside the date filter and prevent a request with that range.
  - AC-001.6: WHEN more than 20 results match, THE frontend SHALL show Total N items and paginate by 20 while retaining the current filters.
  - AC-001.7: THE Issue cell SHALL show the Jira issue key and its Project's Jira project key; a safe HTTPS issue link SHALL open Jira, and a separate View details action SHALL open the 10.2 popup.
  - AC-001.8: THE Sources cell SHALL show the count of Ticket and Wiki sources used; THE Suggested solution cell SHALL show a plain-text excerpt or a dash when no suggestion was posted; THE Reporter's answer SHALL show Solved, Not solved or No answer.
  - AC-001.9: WHILE the list loads, THE frontend SHALL show LoadingState; IF no results match, THEN THE frontend SHALL show MSG04; IF the list request fails, THEN THE frontend SHALL show ErrorState with retry that retains the filters.
  - AC-001.10: IF the user lacks Project Manager, THEN THE existing route guard SHALL deny the page and the mock history API SHALL refuse a direct request without returning results.
  - AC-001.11: WHEN the mock history API receives a Project filter outside the user's managed Projects, THE mock API SHALL return 403/MSG08 rather than widening the list; THE mock API SHALL exclude results of another Workspace before filtering, ordering and pagination.
  - AC-001.12: THE frontend SHALL render issue keys, Project keys, solution excerpts and all other API text as plain text, never as HTML, and SHALL reject non-HTTPS Jira URLs.

### STORY-002: View one suggestion result
- As a Project Manager, I want to open a suggestion result so that I can read its full suggestion and the reporter's answer.
- Acceptance:
  - AC-002.1: WHEN View details is chosen on a result, THE frontend SHALL open the read-only 10.2 Triage Result Detail popup for that Jira issue, showing issue key, Project key, date, full suggested solution, source summary and reporter's answer.
  - AC-002.2: WHEN the result has no suggested solution, THE popup SHALL show a dash for that field and No answer when the reporter has not answered.
  - AC-002.3: THE popup SHALL show the number of Ticket sources without linking or exposing their details; THE popup SHALL link only available Wiki sources through the existing Wiki Document route.
  - AC-002.4: IF a Wiki source is no longer available to the viewer, THEN THE popup SHALL show MSG110 for that source without a usable link.
  - AC-002.5: WHILE the detail request loads, THE popup SHALL show LoadingState; IF it fails, THEN THE popup SHALL show ErrorState with retry; IF the result no longer exists, THEN THE popup SHALL show MSG04.
  - AC-002.6: WHEN the popup closes and another result is opened, THE frontend SHALL show only the newly selected issue's detail, with no stale suggestion or source data.
  - AC-002.7: IF the requested issue belongs to a Project the user does not manage or another Workspace, THEN THE mock detail API SHALL return 404/MSG04 without revealing whether a suggestion exists.
  - AC-002.8: THE popup SHALL provide no class correction, routing or other mutation controls.

### STORY-003: Serve the suggestion history from the backend
- As a Project Manager, I want the history list to come from the real results of my Projects so that the 10.1 screen shows what the AI actually posted.
- Acceptance:
  - AC-003.1: WHEN a signed-in user holding PROJECT_MANAGER calls `GET /api/v1/suggestion-results`, THE backend SHALL return only the `suggestion_result` rows of `ACTIVE` Projects in an `ACTIVE` Department where that user's `project_membership.role_in_project` is `PROJECT_MANAGER` and the user is `ACTIVE` and holds the PROJECT_MANAGER Role, newest `created_at` first, as a paged list with page 0 and size 20 by default.
  - AC-003.2: WHEN `projectId`, `answer` or a `from`/`to` pair is given, THE backend SHALL combine them with AND; `answer=NONE` SHALL match rows with no reporter answer; `from` and `to` SHALL include both whole calendar days in Asia/Ho_Chi_Minh.
  - AC-003.3: IF the caller has no session, THEN THE backend SHALL return 401/MSG07; IF the caller lacks PROJECT_MANAGER or `projectId` is a Project they do not manage, THEN THE backend SHALL return 403/MSG08 without returning results.
  - AC-003.4: IF `answer` is not `YES`, `NO` or `NONE`, `page` is negative or `size` is outside 1..100, THEN THE backend SHALL return 400/MSG06; IF only one of `from`/`to` is given, either is not a calendar date, or `from` is after `to`, THEN THE backend SHALL return 400/MSG39.
  - AC-003.5: THE backend SHALL return for each row the issue key, `jiraIssueUrl` built as the Workspace `jira_site_address` (without a trailing `/`) plus `/browse/` and the key, the Project id and Jira project key, `createdAt`, the Ticket and Wiki source counts from `sources_used`, the reporter answer, and a plain-text excerpt of at most 200 characters of `suggested_solution` (null when none was posted).
  - AC-003.6: IF the Workspace has no `jira_site_address`, THEN THE backend SHALL return `jiraIssueUrl` as null and still return the row.
  - AC-003.7: WHEN a signed-in user holding PROJECT_MANAGER calls `GET /api/v1/suggestion-results/projects`, THE backend SHALL return, ordered by Jira project key, the `projectId` and `key` of exactly the Projects whose results AC-003.1 would return to that user; IF the caller has no session, THEN 401/MSG07; IF the caller lacks PROJECT_MANAGER, THEN 403/MSG08.

### STORY-004: Serve one suggestion result from the backend
- As a Project Manager, I want the detail popup to load the full result from the backend so that I read the posted suggestion and its Wiki sources.
- Acceptance:
  - AC-004.1: WHEN a Project Manager calls `GET /api/v1/suggestion-results/{issueKey}` for an issue of a Project they manage, THE backend SHALL return the AC-003.5 fields plus the full `suggested_solution` and one `wikiSources` entry (`documentId`, `title`, `isAvailable`) per `WIKI` item in `sources_used`, and no Ticket source details.
  - AC-004.2: IF the issue has no result, belongs to a Project the caller does not manage, or the caller lacks PROJECT_MANAGER, THEN THE backend SHALL return 404/MSG04 without revealing whether a result exists.
  - AC-004.3: THE backend SHALL set `isAvailable` from the wiki module's document-access port for the caller; WHILE the wiki module provides no implementation, THE default SHALL answer false for every document.
  - AC-004.4: IF `sources_used` holds an item it cannot read (unknown `type` or missing `id`), THEN THE backend SHALL skip that item in the counts and the list and still return the result.

### STORY-005: Generate the suggestion for a new issue
- As a reporter, I want T-Solve to prepare a suggested solution from the knowledge of my Department when I create an issue, so that I may solve it without waiting for Staff (KAN-47, UC-36).
- Acceptance:
  - AC-005.3: WHEN the tracker asks `SuggestionSearch.suggest(projectId, summary, description, askedBefore)` with a non-blank summary, THE backend SHALL embed the issue text: the summary, a blank line and the description (summary alone when the description is blank), cut to its first 8000 characters.
  - AC-005.4: WHEN the issue is embedded, THE backend SHALL retrieve the Published Tickets within scope of the Project whose `public_id` is `projectId` (T2) and the Company-wide Wiki documents through `WikiSourceRetrieval`, each at or above the Project's threshold (T3), and SHALL keep at most 5 of them together, most similar first.
  - AC-005.5: WHEN at least one source is kept, THE backend SHALL ask the chat model for a plain-text suggested solution built only from the issue text of AC-005.3 and the kept sources, and SHALL return the kept sources and that text as the `IssueSuggestion`.
  - AC-005.6: THE backend SHALL return each kept ticket as `SuggestionSource("TICKET", <ticket public_id>, null, <s>)` and each kept Wiki document as `SuggestionSource("WIKI", <document id>, <title>, <s>)`, and SHALL give the chat model no ticket id, ticket Jira key or ticket title (only the five Solution sections), and Wiki documents by title only.
  - AC-005.7: IF no Ticket within scope reaches the Project's threshold, THEN THE backend SHALL call no chat model and return no suggestion, even when Wiki documents reach it (T3).
  - AC-005.8: IF the embedding or chat model fails or answers a blank text, THEN THE backend SHALL throw an exception whose message holds no issue, source or model text, so that the tracker's job fails and is retried (tracker AC-011.6).
  - AC-005.11: THE backend SHALL read `SUGGESTION_MIN_SIMILARITY` (default 0.7) as the threshold of every Project that has none (T3); IF it is not a number from 0 to 1, THEN THE backend SHALL fail to start.
  - AC-005.12: WHILE the wiki module provides no `WikiSourceRetrieval`, THE stand-in `NoWikiSources` SHALL return no document, so the sources are tickets only.
  - AC-005.13: IF the summary is blank (a result recorded before the issue text was stored), THEN THE backend SHALL call no model and return no suggestion.
  - AC-005.14: THE backend SHALL provide the only `SuggestionSearch` bean; the tracker's stand-in `StubSuggestionSearch` and its setting `TSOLVE_STUB_SUGGESTION` SHALL no longer exist.
  - AC-005.15: WHEN the best Ticket's scope is not PROJECT, THE backend SHALL leave every Ticket of scope PROJECT out of the kept sources, so that neither the chat model nor the `IssueSuggestion` gets it; WHEN the best Ticket's scope is PROJECT, THE backend SHALL keep such Tickets as sources, because the issue is then never answered automatically (T4).

### STORY-006: Confidence and the Project settings
- As a Project Manager, I want each suggestion to carry how close the best approved Solution is, judged against my Project's threshold, so that only confident answers go out.
- Acceptance:
  - AC-006.1: WHEN the backend builds a suggestion, THE backend SHALL return as its Confidence the highest similarity between the issue and a Published Ticket within scope (T1, T2), rounded to 3 decimals, and the id and scope of that Ticket.
  - AC-006.2: THE backend SHALL read the Project's Assist switch and confidence threshold through `AssistSettings(projectId)`; WHILE `project-integration` provides none, THE stand-in SHALL answer Assist on and no threshold, so that `SUGGESTION_MIN_SIMILARITY` applies (T3).
  - AC-006.3: WHEN a Ticket is in Needs update, Unpublished, Draft or any status other than Published, THE backend SHALL not use it as a source nor count it toward the Confidence.
  - AC-006.4: WHEN the best Ticket's scope is PROJECT, THE backend SHALL use it only for an issue of that same Project.
  - AC-006.5: IF `AssistSettings` fails, THEN THE backend SHALL throw as in AC-005.8, so that the tracker's job retries.
  - AC-006.6: IF the Project's threshold is not a number from 0 to 1, THEN THE backend SHALL use `SUGGESTION_MIN_SIMILARITY` and log a warning with the Project id only.

### STORY-007: Simple or Complex, and Possible duplicates
- As a Resolver, I want each new issue classified, and warned when it resembles an issue that is still open, so that T-Solve answers only safe repeats and two people do not handle one incident.
- Acceptance:
  - AC-007.1: WHEN the backend builds a suggestion, THE backend SHALL return a classification SIMPLE or COMPLEX and, for COMPLEX, the first reason of T4 that applies.
  - AC-007.2: WHEN a new issue is embedded (AC-005.3), THE backend SHALL store its issue key, Project and embedding in `issue_embedding`, open, before it searches for duplicates.
  - AC-007.3: WHEN the backend builds a suggestion, THE backend SHALL compare the issue with the open issues of the same Project in `issue_embedding` and, IF one reaches `TRIAGE_DUPLICATE_SIMILARITY`, return the key and similarity of the most similar one as the Possible duplicate (T5).
  - AC-007.4: THE backend SHALL never report the issue itself, an issue of another Project, or a closed issue as a Possible duplicate.
  - AC-007.5: WHEN the tracker publishes an "issue closed" event for an issue key, THE backend SHALL mark that issue closed in `issue_embedding`; WHEN it publishes "issue reopened", THE backend SHALL mark it open again.
  - AC-007.6: WHEN the Confidence is below the threshold, THE backend SHALL still return the classification COMPLEX with reason BELOW_THRESHOLD and the Possible duplicate, with no suggestion.
  - AC-007.7: THE backend SHALL read `TRIAGE_DUPLICATE_SIMILARITY` (default 0.85); IF it is not a number from 0 to 1, THEN THE backend SHALL fail to start.
  - AC-007.8: IF storing the embedding fails, THEN THE backend SHALL throw as in AC-005.8 and return nothing.
  - AC-007.9: IF the issue key already has a row in `issue_embedding` (a retried job), THEN THE backend SHALL replace its embedding instead of adding a second row.
  - AC-007.10: WHEN the tracker calls `suggest` with `askedBefore` true and Assist is on for the Project, THE backend SHALL return the classification COMPLEX with reason ASKED_BEFORE, the Confidence, the sources and suggested solution as usual, and the Possible duplicate (T4); the tracker posts no Automatic comment for it (tracker AC-011.8).

### STORY-008: Mark a suggestion wrong
- As a Resolver, I want to mark a suggestion as wrong with a reason, so that its quality is measured and a wrong Solution gets updated.
- Acceptance:
  - AC-008.1: WHEN a Resolver of the issue's Project (T6) marks the suggestion of an issue wrong with a reason (T6), THE backend SHALL store one mark per Ticket source of that suggestion with the issue key, the Ticket id, the Resolver, the reason, its text and the time, and return HTTP 201.
  - AC-008.2: WHEN a mark is stored, THE backend SHALL publish one "suggestion marked wrong" event per Ticket, for `ticket-review` to check its signal (ticket-review AC-017.2).
  - AC-008.3: THE backend SHALL implement `SuggestionWrongMarks`, answering for a Ticket the distinct Resolvers who marked it wrong since a given time, and SHALL replace the `ticket-review` stand-in (D-R5).
  - AC-008.4: IF the Resolver already marked this issue's suggestion wrong, THEN THE backend SHALL refuse with 409 (MSG06) and store nothing.
  - AC-008.5: IF the issue has no suggestion, THEN THE backend SHALL refuse with 409 (MSG06); IF the reason is not one of T6, or OTHER comes without a text or with more than 500 characters, THEN with 400 (MSG01 or MSG02).
  - AC-008.6: IF the caller is not a Resolver of the issue's Project (T6), THEN THE backend SHALL refuse with 403 (MSG08) and store nothing.
  - AC-008.7: WHEN the Issue Assist detail shows an issue with a suggestion to a Resolver allowed by AC-008.1 who has not marked it, THE frontend SHALL offer "Mark as wrong" with the reasons of T6; WHEN it succeeds, THE frontend SHALL show the mark and hide the action.

### STORY-009: The Issue Assist screen
- As a Reporter, a Resolver or a Project Manager, I want to see what T-Solve did with each issue, so that I know which issues it answered, closed or handed over, and why.
- Acceptance:
  - AC-009.1: WHEN a signed-in user calls `GET /api/v1/issue-assist`, THE backend SHALL return the issues the user may see under T7, newest first, paged with page 0 and size 20 by default.
  - AC-009.2: WHEN the backend returns an issue in the list, THE backend SHALL include its key, its title (the Jira summary stored when the issue was recorded, null without one), Jira link (as AC-003.5), Project key, created time, classification and reason, Confidence, Possible duplicate key, outcome (T8) and the Resolver's name when the tracker has one.
  - AC-009.3: WHEN `outcome`, `classification`, `projectId` or a `from`/`to` pair is given, THE backend SHALL combine them with AND, with the date rules of AC-003.2.
  - AC-009.4: WHEN a user may see an issue and calls `GET /api/v1/issue-assist/{issueKey}`, THE backend SHALL return the fields of AC-009.2 plus the full suggested solution, the sources the user may see with their similarity, the number of restricted sources (T9), the Possible duplicate with its similarity, the wrong marks, and the timeline from the tracker (T8).
  - AC-009.5: IF the user may not see the issue, or it has no result, THEN THE backend SHALL return 404 (MSG04) without saying whether it exists.
  - AC-009.6: IF the caller has no session, THEN THE backend SHALL return 401 (MSG07); IF a filter is malformed, THEN 400 (MSG06 or MSG39 as AC-003.4); IF `projectId` names a Project the user may not see, THEN 403 (MSG08).
  - AC-009.7: WHEN a Resolver of the Project confirms the Possible duplicate on the detail, THE backend SHALL ask the tracker to link the two issues as Duplicate (port `IssueAssistActions.confirmDuplicate`); WHEN they choose "Not a duplicate", THE backend SHALL ask the tracker to send the Automatic comment as for a Simple issue (`dismissDuplicate`) when the Confidence reaches the threshold (Q21). IF somebody has already decided the Possible duplicate, THEN THE backend SHALL answer 409 (MSG06) and change nothing, except that a repeated "Not a duplicate" SHALL be passed on so a failed Automatic comment can be sent again.
  - AC-009.8: IF the duplicate action is asked by someone who is not a Resolver of the Project (T6), or the issue has no Possible duplicate, THEN THE backend SHALL refuse with 403 (MSG08) or 409 (MSG06) and ask the tracker nothing.
  - AC-009.9: WHEN the web app opens Issue Assist, THE frontend SHALL show the list with the filters Outcome, Classification, Project (the Projects the user may see) and Date, keep them in the URL, and render every text as plain text.
  - AC-009.10: THE frontend SHALL show each issue by its title with the key beside it, or by its key when it has no title. WHEN the user opens an issue, THE frontend SHALL show its detail with the classification reason in words, the Confidence as a percentage, the sources, "N restricted sources" when N > 0, the duplicate warning with Confirm and Not a duplicate for a Resolver, the wrong marks, and the timeline oldest first.
  - AC-009.11: WHILE the list or detail loads, THE frontend SHALL show LoadingState; IF none match, THEN MSG04; IF a request fails, THEN ErrorState with retry.
  - AC-009.12: IF a Ticket of scope PROJECT is among the sources of the suggested solution and the viewer is neither a Resolver nor a Project Manager of the issue's Project, THEN THE backend SHALL return the detail of AC-009.4 with a null suggested solution and that Ticket counted as a restricted source; every other viewer of AC-009.4 SHALL get the full suggested solution.
  - AC-009.13: WHILE the Issue Assist detail shows a classified issue to a Project Manager of its Project, THE web app SHALL show a button "Reassign" beside the Resolver; to anyone else it SHALL show none.
  - AC-009.14: WHEN the user clicks "Reassign", THE web app SHALL open the dialog "Reassign Resolver" with a required Resolver list (the Project's Resolvers, by name, else email), and on "Reassign" SHALL call `PUT /api/v1/issue-assist/{issueKey}/resolver` (tracker AC-021.3); on success it SHALL show MSG05, close the dialog and reload the detail and the list; IF the call fails, THEN it SHALL keep the dialog open and show the message the server answered.

### STORY-010: Accuracy by threshold
- As a Project Manager, I want to see how accurate suggestions would have been at each threshold, so that I choose my Project's threshold on evidence (Q31).
- Acceptance:
  - AC-010.1: WHEN a Project Manager calls `GET /api/v1/projects/{projectId}/suggestion-accuracy` for a Project they manage, THE backend SHALL return, for each threshold from 0.50 to 0.95 in steps of 0.05, the number of issues with a Reporter answer whose Confidence reached it, and the share of them answered Solved.
  - AC-010.2: IF the Project has fewer than 30 issues with a Reporter answer, THEN THE backend SHALL return `enoughData` false and no figures.
  - AC-010.3: IF the caller does not manage the Project, THEN THE backend SHALL return 403 (MSG08).
  - AC-010.4: WHEN the figures are returned, THE backend SHALL count only issues whose Confidence was recorded (results before this change have none).

### STORY-011: Tell knowledge-gap about an Issue without a suggestion
- As a Knowledge Manager, I want every new Issue that T-Solve could not answer to become a Knowledge gap signal, so that missing knowledge is found (knowledge-gap KG1, brief stories 55, 56).
- Acceptance:
  - AC-011.1: WHEN the backend builds the suggestion of a new issue whose Confidence is null or below its Project's threshold, Assist on or off, THE backend SHALL publish one `TriageKnowledgeGapEvent` (issue key, Project `public_id`, the Project's Department as a list, empty when none, the summary, the issue vector of AC-005.3 and the time) in the transaction that stores the issue's `issue_embedding` row (knowledge-gap KG1).
  - AC-011.2: IF the issue key already had an `issue_embedding` row (a retried job, AC-007.9), THEN THE backend SHALL publish no second event.
  - AC-011.3: THE event SHALL carry no description, no Reporter and no source.

### STORY-012: The Issue Assist service for the Jira App
- As the Jira App, I want the Issue Assist detail and actions as a Java service, so that the issue panel shows them with the same checks as the web app (jira-app STORY-015).
- Acceptance:
  - AC-012.1: THE backend SHALL offer the Spring bean `IssueAssistPanel` with `detail(issueKey, accountId)` (the AC-009.4 result for that Account, plus `duplicateOpen` — the Possible duplicate neither confirmed nor dismissed — and `markedWrong` — the Account marked this suggestion wrong), `confirmDuplicate(issueKey, accountId)`, `dismissDuplicate(issueKey, accountId)`, `markWrong(issueKey, accountId, reason, text)`, `wrongReasons()` and `detailPath(issueKey)`.
  - AC-012.2: THE service SHALL apply the checks of the web endpoints: AC-009.5 for `detail` (empty when the Account may not see the issue), AC-009.7 and AC-009.8 for the duplicate actions, AC-008.1 and AC-008.4 to AC-008.6 for `markWrong`, and SHALL throw `IssueAssistRefusedException` with the HTTP status and message code of the refusal.
  - AC-012.3: `detailPath(issueKey)` SHALL return the path of the Issue Assist detail on the Workspace site (`/issue-assist/<issueKey>`, path-encoded).

## Out of Scope
- Queueing, running, retrying and storing the suggestion job, posting the MSG80 comment, the Issue Panel, recomputing suggestions (API-06) and recording the reporter answer: the tracker (KAN-22, KAN-131).
- Tuning `SUGGESTION_MIN_SIMILARITY` on the KAN-49 data: a later round; until then the default 0.7 stands.
- Wiki retrieval itself (the wiki module) and a retry limit other than JobRunr's default (`worker`, KAN-162).
- Generating a suggestion for an issue recorded before the issue text was stored (blank summary), or regenerating one.
- The users, roles and `project_membership` tables and the method security that back PROJECT_MANAGER (KAN-117).
- The Jira issue summary and a Project display name: no table stores them.
- The old SRS class, reason, Sensitive, route-to-handler and correction controls, removed by the current AI Suggestion decision on 29/10 and the KAN-149 update on 01/11.
- Linking to or showing the text of Published tickets used as AI sources.
- Editing the existing `/triage-history` route title or application shell.
- Retiring screen 10.1 (STORY-001 to STORY-004) once Issue Assist ships — a later Change.
- Posting or not posting the Automatic comment, the answer page, the countdown, closing, reopening, the Duplicate link in Jira, reassigning the Resolver and the timeline records — `tracker`; the Issue Panel — `jira-app`; the Project Detail fields for Assist and the threshold — `project-integration`.
- An AI summary of the issue on Issue Assist (the issue text itself is shown).

## Interface Contracts

### Exposed by this module
The existing Project Manager route `/triage-history` renders 10.1; 10.2 is a popup without its own route.

The backend (`vn.tsolve.triage`) provides these two endpoints; the MSW handler mirrors them for frontend tests:

- `GET /api/v1/suggestion-results` (`getSuggestionResults`, tag `triage`) accepts optional `projectId`, `answer` (`YES`, `NO`, `NONE`), paired inclusive `from`/`to` dates, zero-based `page`, `size` and `sort=createdAt,desc`. It returns `SuggestionResultPage` with `content` and shared `PageMetadata`. Each summary has `issueKey`, nullable `jiraIssueUrl`, `project` (`projectId`, `key`), `createdAt`, `ticketSourceCount`, `wikiSourceCount`, nullable `suggestedSolutionExcerpt` and nullable `reporterAnswer` (`YES`/`NO`). One Workspace has at most one result per issue key; the issue key is the detail lookup key and is not coerced to a numeric database id.
- `GET /api/v1/suggestion-results/projects` (`getSuggestionResultProjects`, tag `triage`) returns `SuggestionResultProject[]` (`projectId`, `key`), the Project filter options of AC-001.3 (AC-003.7). A Jira issue key always contains `-`, so `projects` never matches `{issueKey}`.
- `GET /api/v1/suggestion-results/{issueKey}` (`getSuggestionResult`, tag `triage`) returns the same identity fields plus nullable full `suggestedSolution` and `wikiSources[]` (`documentId`, `title`, `isAvailable`). It does not return Ticket source details. A no-suggestion row is still a result with null suggestion and no answer.

Both endpoints use same-origin relative paths with no Workspace query or header. The backend resolves Workspace from the host and Project access from the signed-in user. 401 returns MSG07, non-Project Manager list access returns 403/MSG08, inaccessible detail returns 404/MSG04, malformed filters return 400/MSG39 or MSG06, and unexpected failure is shown with MSG06.

`projectId` and `documentId` use the team's shared id type, the same as the session `ProjectMembership.projectId`; the team decides it for all tables and APIs, and triage follows.

`suggestion_result.sources_used` is a JSON array; each item is `{"type": "TICKET" | "WIKI", "id": <id>, "title": "<text>", "similarity": <0..1>}`. `title` is required for `WIKI` items only. The writer (STORY-005) follows this shape (AC-005.6).

In-process (STORY-005), in `vn.tsolve.triage`:

```java
// implements the tracker's port vn.tsolve.tracker.service.SuggestionSearch (service/impl/SuggestionGenerator), the only bean
// port in service/, implemented later by the wiki module; stand-in service/impl/NoWikiSources returns List.of()
public interface WikiSourceRetrieval {
    /** Company-wide Wiki documents nearest to queryVector (cosine, 0..1, same scale as tickets), most similar first. */
    List<WikiSource> nearest(float[] queryVector, double minSimilarity, int limit);
}
// triage/dto: documentId in the team's shared id type as a string; content is plain text
public record WikiSource(String documentId, String title, String content, double similarity) {}
```

Configuration: `tsolve.triage.min-similarity` from `SUGGESTION_MIN_SIMILARITY`, default 0.7 (the threshold of a Project with none); `TRIAGE_DUPLICATE_SIMILARITY`, default 0.85; at most 5 sources (fixed).

Change 2026-12-05: `IssueSuggestion` gains `confidence` (0..1), `bestTicketId`, `classification` (SIMPLE, COMPLEX), `complexReason` (ASSIST_OFF, ASKED_BEFORE (08/12), BELOW_THRESHOLD, RESTRICTED_SOURCE, POSSIBLE_DUPLICATE, nullable) and `possibleDuplicate` (`issueKey`, `similarity`, nullable); a Complex issue below the threshold returns these with no suggestion. New endpoints: `GET /api/v1/issue-assist` (query `outcome`, `classification`, `projectId`, `from`, `to`, `page`, `size`) → `IssueAssistPage`; `GET /api/v1/issue-assist/{issueKey}` → `IssueAssistDetail`; `POST /api/v1/issue-assist/{issueKey}/wrong-mark` `{reason, text?}` → 201; `POST /api/v1/issue-assist/{issueKey}/duplicate` `{decision: CONFIRM | DISMISS}` → 204; `GET /api/v1/projects/{projectId}/suggestion-accuracy` → `{enoughData, points[{threshold, answered, solvedShare}]}`. New tables `issue_embedding` (issue key unique, project, vector, open flag) and `suggestion_wrong_mark`.

### Required from other modules
- fe-foundation: route/role guard, session managed Projects, URL state, UI kit, message catalog, generated transport and MSW registration.
- tracker: the port `SuggestionSearch` with `IssueSuggestion` and `SuggestionSource`, called by its suggestion job with the result's Project `public_id`, summary, description and `askedBefore` (the label `tsolve-asked`, tracker AC-011.8; 08/12); the job stores the answer, retries on an exception and posts the comment (tracker STORY-011, STORY-012).
- search: `SolutionRetrieval.nearestInProjectDepartment` (search STORY-011).
- ai: `EmbeddingClient` (bge-m3), `LlmClient` and `AiUnavailableException`.
- wiki: `WikiSourceRetrieval`; until the wiki module implements it, `NoWikiSources` answers none (AC-005.12).
- identity: the signed-in user and the PROJECT_MANAGER role (KAN-117), and the Projects the user manages in `project_membership`, through the triage port `ManagedProjects`, implemented in triage by reading `project_membership`, `project`, `department`, `app_user` and `user_role` (KAN-347).
- wiki: the triage port `WikiDocumentAccess`, answering for the caller whether a Wiki document id is available; until the wiki module implements it, `NoWikiDocumentAccess` answers none (AC-004.3).
- workspace: the Workspace's Jira site through the triage port `JiraSite`, read from the one row of `workspace.jira_site_address`; none or blank gives `jiraIssueUrl` null (AC-003.6, KAN-348).

- Change 2026-12-05: `project-integration` — `AssistSettings(projectId)` → Assist on/off and the confidence threshold (stand-in: on, none); `tracker` — `IssueOutcomes` (outcome, Resolver and timeline of an issue key), `IssueAssistActions` (`confirmDuplicate`, `dismissDuplicate`), the "issue closed" and "issue reopened" events, and the reporter's Jira email on the result; `ticket-repository` — the Solution scope and status of a Ticket and whether a viewer may open it; `ticket-review` — the port `SuggestionWrongMarks` this module implements.
- Change 2026-12-08: `identity` — `ProjectRoles.isResolver` (T6); `knowledge-gap` — listens to `TriageKnowledgeGapEvent` (STORY-011, record declared in knowledge-gap's Interface Contracts, package `vn.tsolve.triage.event`); `jira-app` — calls `IssueAssistPanel` (STORY-012).

## Definition of Done
- [ ] The current spec is approved through `sdd.ts approve triage` before code is written.
- [ ] Every acceptance criterion has a behavior test whose name starts with its id; `sdd.ts trace triage` passes.
- [ ] All required frontend checks and deterministic API generation pass, and the backend `mvn verify` passes.
- [ ] The frontend calls the real backend endpoints; the MSW handler matches the backend contract.
- [ ] STORY-005 is tested with fake models and retrieval.
- [ ] A browser check at 1366 × 768 covers filters, a suggestion detail and a no-suggestion detail.
- [ ] The feature, changed files, checks and proposed Jira commit message are reported before the feature commit.
