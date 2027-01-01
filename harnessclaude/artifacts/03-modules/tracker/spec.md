---
module: tracker
date: 2026-10-21
owner: BA
depth: Deep
---

# Spec: tracker

Server side of the Jira integration (package `vn.tsolve.tracker`). Brief: `artifacts/02-discovery/context-brief.md`.
Messages: SRS `System_Messages.docx` (MSGxx). Database: "T-Solve Database Tables" (31/10) and its
`01_catalog.sql` / `02_tenant.sql` — one tenant database per Workspace, no Workspace ID column in tenant tables.
Terms: **Jira App API** = the endpoints under `/api/v1/jira-app/**` called by the T-Solve Jira App through
Forge Remote; **FIT** = Forge Invocation Token; **site** = a Jira Cloud site, identified by its `cloudId`;
**principal** = the Jira accountId in the FIT of a UI call; **tenant database** = the database of the Workspace
the request belongs to; **discovery** = finding that database from the request (catalog `tenant_workspace`).

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2027-01-01 | STORY-003, STORY-013 | **Only supported issue types reach Issue Assist (KAN-730).** New decision TR13; AC-003.1 reworded; new AC-003.10 to AC-003.12, AC-013.14 and AC-013.15; the "issue created" body carries the issue type; new port `IssueTypeSettings` from `project-integration` | T-Solve commented on and assigned every new Jira issue, also an Epic or a Task that asks for no help (user decision 01/01) |
| 2027-01-01 | STORY-017, STORY-018, STORY-019 | **T-Solve closes an Issue only when it is certain (KAN-729).** New decision TR12; AC-017.1, AC-017.3, AC-017.6, AC-018.2, AC-018.8 and AC-019.7 reworded; new AC-017.7 to AC-017.10; TR2 names the closing note. `POST /api/v1/issue-answers/{token}` also answers `closed` | T-Solve took the first transition to the Done category: it could close an Issue as Cancelled, and a transition with a required field always failed. An Issue the Reporter had confirmed was then counted as handed to a person, and the Reporter still read that it was closed. User decision 01/01 |
| 2026-12-27 | STORY-024 | **Load more, and filters that Jira applies.** AC-024.1, AC-024.2 and AC-024.13 reworded; new AC-024.19 to AC-024.24; new `GET /api/v1/my-tickets/filters`; the list takes `projectId`, `statusId` and `pageToken` and answers `nextPageToken` instead of `truncated`; new message MSG_NEW_MT_6 | A user with more than 100 matching issues saw only the first 100 without being told, and the filters searched only those 100 (user, 27/12) |
| 2026-12-27 | STORY-024 | New AC-024.15 to AC-024.18: an own issue in Done with the user's open Draft shows the link “Write the Solution”, which opens the issue in Jira. The list and the answer to a change say whether there is one (`hasOpenDraft`); new port `OwnOpenDrafts` | Report 3 UC-81* step 7 and section 3.5 have the link; the first version of the story left it out (user, 27/12) |
| 2026-12-27 | STORY-023 | AC-023.14: when nobody is qualified and the workload ties, the highest skill comes before the default Resolver (KAN-678) | Somebody who solved one similar ticket is below the minimum skill, but still knows more than the default Resolver. User decision 27/12, AA19 |
| 2026-12-27 | new STORY-024 | New decision TR11 and STORY-024 (AC-024.1 to AC-024.14): the My Tickets screen, where a Ticket Resolver or Project Manager sees the Jira issues assigned to them and changes their status along the Jira workflow; three web endpoints; Out of Scope says that only the assignee changes a status by hand | Report 3 UC-81* and GBR-01 (user, 27/12): two-way status management from T-Solve |
| 2026-12-27 | STORY-023, TR10 | **Auto-assign by skill, then by urgency and workload (KAN-678).** AC-023.1 to AC-023.6 and AC-023.8 reworded, new AC-023.10 to AC-023.17: only Resolvers with enough skill compete; the urgency of the Issue (the most urgent of its Jira SLA, due date and priority) decides how much their open work counts; open work counts by urgency; when nobody has the skill, the Resolver with the least work gets the Issue instead of the default Resolver | The score knew neither priority nor deadline, and a Project without assignee history sent every Issue to the default Resolver (staging test 27/12: ITS-1053). User decisions 27/12, AA10–AA18 in `04-plans/tracker/auto-assign-decisions.md` |
| 2026-12-27 | STORY-017 | AC-017.4: a used or expired link with no earlier answer says that it has expired, not MSG06 | BUG-679: an Issue closed before anyone answered showed "Something went wrong. Please try again later.", though trying again never helps. The text names the support team because T-Solve does not follow comments on a closed Issue. User decision 27/12 (KAN-677) |
| 2026-12-26 | STORY-019 | New AC-019.8 and AC-019.9: what happens when an Issue leaves Done and the lookup, the recording or the hand-over fails | BUG-557: triage kept the Issue closed and nothing was retried. User decision 26/12 (KAN-660) |
| 2026-12-26 | Non-Functional 1 | The target "within 1 second at the 95th percentile" is removed; the event endpoint keeps Forge's limit of 5 seconds and still calls neither Jira nor any AI service | BUG-408: the 1 second came from the plan of 21/10 with no source in the SRS, and only the whole way from Jira (with Atlassian's delivery) can be measured (user, 26/12) |
| 2026-12-25 | STORY-016 | New AC-016.7: an Issue that is already Done in Jira gets no Automatic comment and is handed to no one; the outcome is NO_SUGGESTION | BUG-637: a suggestion delayed by an AI outage was posted on an Issue closed minutes before, and no rule covered an Issue closed before its first comment (TR5 covers only the countdown). User decision 25/12 (Trần Hải Anh) |
| 2026-12-24 | STORY-018 | AC-018.3 and AC-018.4: a Reporter's own Jira comment hands the Issue to a Resolver also when automatic closing is off, within about 30 minutes | Independent system review: with automatic closing off (the default) nobody was told that the Reporter had replied; it contradicted story 8 of the brief. User decision 24/12 |
| 2026-12-24 | STORY-017 | TR3, AC-017.1 to AC-017.4: opening an answer link records nothing; the Reporter confirms with one button. New `GET /api/v1/issue-answers/{token}`. An unknown link says that it is not valid | Independent system review: one opening, also by a mail scanner, closed the Issue with no way back. User decision 24/12, replaces the one of 14/12 |
| 2026-12-23 | STORY-022 | AC-022.1: issues whose status category changed since then are read too, newest created first. AC-022.2: past 50 pages the oldest issues are left out, with a warning | dashboard-audit AC-007.4 needs the status category change for a Done issue without a resolution date and for a reopened one; the 50 page limit did not say which issues are lost. Independent review of PR #690, under the user's delegation of 23/12 |
| 2026-12-20 | STORY-023 | Term "neighbour": the neighbours come from `SolutionRetrieval.nearestJiraTicketsOfProject` (search STORY-016), which returns the Jira key; Required from other modules follows, the `identity` row is dropped (a neighbour's assignee is matched against the candidates' own linked Jira accounts, `ResolverJiraAccounts`) | Task 49: `nearestInProjectDepartment` returns no Jira key and tracker cannot call `ticket` (cycle); user decision 20/12 |
| 2026-12-20 | STORY-021, new STORY-023 | New decision TR10 and STORY-023 (AC-023.1 to AC-023.9): auto-assign — when an Issue handed over has no assignee, the tracker picks the Resolver who resolved the most similar past tickets of the Project and assigns them in Jira, before falling back to the default Resolver. AC-021.1 reworded to put the recommended Resolver between the current assignee and the default Resolver. Required: `search` `SolutionRetrieval`, `ai` `EmbeddingClient`, `identity` `JiraAccountLinkLookup` | Minh 20/12: auto-assign by resolve history. Decisions AA1–AA9 in `04-plans/tracker/auto-assign-decisions.md` |
| 2026-12-19 | STORY-010 | New AC-010.5–010.7: the Reporter answers Solved / Not solved in the Issue Panel as well as on the answer page; a panel answer has the same effect as the matching token (AC-017.1, AC-017.2, AC-017.6), so it also invalidates both answer tokens. AC-010.4: "already answered" covers both channels. AC-010.1/010.2 stay replaced | KAN-353: PO decision 19/12, the Issue Panel Yes / No stays in scope; user decision 19/12: a panel answer works like the answer page, so both channels end in the same state |
| 2026-12-18 | STORY-019 | New AC-019.7: every move of an Issue into the Done status category in Jira publishes "issue closed" with the new event value CLOSED_IN_JIRA (never stored as an outcome) and no `bestTicketId`. AC-019.6 changed: a move out of Done that AC-019.2 does not handle records nothing but still publishes "issue reopened" with `wrongSuggestion = false`. TR6, TR8 and the Interface Contracts for `IssueClosedEvent`, `IssueReopenedEvent` and `IssueStatusChanges` follow | Open point A4 (`02-discovery/spec-open-points-2026-12-16.vi.md`), user decision 18/12: an Issue a person closed in Jira stayed open for triage (T5), so it kept being reported as a Possible duplicate and made new Issues Complex; both directions are needed, or an Issue reopened after a person closed it would stay closed for triage |
| 2026-12-14 | STORY-011, STORY-016, STORY-017, STORY-019 | Two answer links instead of three: TR3, AC-016.1 and AC-017.2 use SOLVED and NOT_SOLVED (was NEED_PERSON); the REOPEN link is gone, so AC-019.1, AC-019.4 and AC-019.5 are removed and AC-019.2 states the reopen in Jira in full; TR6 follows. AC-017.3: the page records the answer when it opens; only Not solved then asks for an optional one-line reason, Solved just thanks the Reporter. New AC-011.12: the job stores the Reporter's Jira email (null when Jira hides it). Interface Contracts: the two public answer endpoints, `IssueClosedEvent`, `IssueReopenedEvent`, `ReportedIssues`, `IssueStatusChanges` and the new `SuggestionSearch.suggest` overload are listed | WP-18 (KAN-517) planning, user decisions 14/12: the Reporter only says whether it worked; reopening is Jira's own business and T-Solve only records it; one click records the answer (the page itself calls the API, so a Smart Link preview, which runs no script, records nothing); triage (TP2, T7) needs the Reporter's email; ticket-repository (Minh) and triage (Hải Anh) need the event shapes written down |
| 2026-12-09 | STORY-021 | Interface Contracts: new web endpoint `PUT /api/v1/issue-assist/{issueKey}/resolver` (`{resolverId}`, 204, session) through which a Project Manager reassigns the Resolver (AC-021.3, AC-021.4). No criterion changed | AC-021.3 had no entry point in "Exposed by this module" (jira-app spec: reassigning is on the web). KAN-544 plan OD9, user decision 09/12 |
| 2026-12-08 | STORY-003, STORY-011, STORY-015, STORY-016, STORY-020, new STORY-022 | AC-003.1 and AC-011.8: an issue with the label `tsolve-asked` is recorded and triaged like any other (`askedBefore` true), and gets no Automatic comment (AC-020.2 too). AC-016.2: every Complex Issue is handed to a Resolver except reason ASSIST_OFF; ASKED_BEFORE gives HANDED_TO_PERSON. AC-015.1 and `TrackerProjectRef` carry the Jira project category. New STORY-022 (AC-022.1–022.3): `TrackerIssueHistory` for dashboard-audit | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A5, N1, B2, B7; fixes F5, F-B). The brief runs duplicate detection for every new Issue and sends every Complex Issue to a Resolver; AC-016.2 handed over only two reasons, so low-Confidence Issues, those with an open duplicate included, reached nobody. Recommended options taken (user, 08/12: fix them all) |
| 2026-12-05 | STORY-010, 011, 012, 016..021 | Issue Assist redesign (brief `02-discovery/issue-assist-redesign.md`, ADR-0005): decisions TR1–TR9. AC-010.1/010.2 replaced by the answer page (STORY-017); AC-011.4 also stores the Confidence, classification and Possible duplicate; AC-012.1 posts only for a Simple issue, with the three answer links and the Jira issue property mark; new STORY-016 (Automatic comment), 017 (answer page), 018 (reminder and Closed for no response), 019 (reopen), 020 (Possible duplicate actions), 021 (Resolver hand-over, reassign, outcome and timeline). The 21/10 rule "no reminder comment" is replaced | User decisions 05/12 (grill Q1–Q44): at most two automatic comments (the Automatic comment and one reminder, Q43 option 2); T-Solve sets the Jira assignee when it hands an Issue to a Resolver and when a Project Manager reassigns it (Q44 option 2); closing, the Duplicate link, the comments and the assignee are Issue Assist actions, not write-back |
| 2026-12-01 | STORY-003, STORY-011 | AC-011.8 changed: an issue with the label `tsolve-asked` (Jira App Ask T-Solve) gets no suggestion result, no suggestion job and no MSG80 comment; `tsolve-chatbot` and other issues are unchanged. AC-003.1 names the exception | KAN-497 (user, 2026-12-01): the AI must not comment on an issue created from Ask T-Solve; follow-up of jira-app spec (tracker AC-011.8 change). The issue is not shown on triage screen 10.1 (user chose to store nothing) |
| 2026-12-01 | STORY-015 | New STORY-015 (AC-015.1 to AC-015.6): read the projects the Workspace's Jira App can see for the Project module's Add project list; new `TrackerProjectService.listProjects()` and `TicketTrackerClient.searchProjects` | project-integration KAN-495 (user, 2026-12-01): Add project picks from the site's project list |
| 2026-10-21 | STORY-001..010 | Initial spec | — |
| 2026-10-21 | STORY-002, 005, 006, 007, 008, 010 | Aligned with SRS System Messages: site entered by the Admin in Workspace Setup (MSG61); MSG80 suggestion comment for Simple issues only; no reminder comment, Solution Form closes with an empty Solution (MSG70); panel needs sign-in (MSG62); reporter answers MSG81 without sign-in | SRS is the team's contract. The reporter rule interprets MSG62 vs MSG81 — to be confirmed with the SRS author / triage owner |
| 2026-10-21 | STORY-005 | Add AC-005.5: MSG80 without the "Related documents" sentence when there are no links | Edge case found in planning; SRS silent — tell the SRS author |
| 2026-10-21 | STORY-005 | AC-005.2/005.5 say "Wiki document links"; tickets used for the suggestion are never linked | Knowledge has Wiki documents and ticket Solutions; SRS MSG80 links only Wiki ("tickets used are not linked") |
| 2026-10-27 | STORY-003, 004 | Add AC-003.7 (an event belongs to its site's Workspace) and AC-004.9 (processing stays in that Workspace); Non-Functional 8 | Multi-tenancy: Workspace = tenant, Hibernate `@TenantId` (architecture, Cross-Cutting Concerns) |
| 2026-11-01 | STORY-001, 003 | Rewrite for one database per tenant. AC-001.1 no longer checks the cloudId; remove AC-001.6. STORY-003 handles only "issue created": store a `suggestion_result` row (Project + issue key) and respond 202; remove AC-003.2, 003.3, 003.5, 003.7; add AC-003.8 (issue of no T-Solve Project). Non-Functional 3 and 8 replaced | New DB design (31/10): tenant DB per Workspace, no `jira_site` / `issue_event` tables; finding the tenant and refusing unknown sites belong to discovery (user, 2026-11-01) |
| 2026-11-01 | STORY-002, 004, 005, 006, 009 | Removed; moved to Out of Scope | No background job in tracker: the system token is not stored, events are not processed later (user, 2026-11-01). Site → cloudId is in the catalog (discovery / workspace) |
| 2026-11-01 | STORY-007, 010 | AC-007.1 drops "the triage decision" (triage_result removed 29/10); AC-010.1/010.2/010.4 read and record the answer in the issue's `suggestion_result` | DB design 31/10: `suggestion_result` keeps the MSG80 text and the reporter's YES / NO |
| 2026-11-01 | STORY-003 | AC-003.6 answers 400 with the field codes of the team's `GlobalExceptionHandler` (MSG01 / MSG02 / MSG06) instead of always MSG06 | `main` (KAN-25) renders validation errors per field; modules may not add their own handler (backend AGENTS §5) |
| 2026-11-07 | STORY-011 | Add STORY-011 (KAN-22): a recorded new issue gets one suggestion job that asks search (KAN-47) and stores its sources and suggested solution in the issue's `suggestion_result`. Functional 2, Out of Scope and "Required from other modules" updated | Jira KAN-22 asks for the suggestion job. The job uses no Jira token and only calls search, so the 01/11 reason for "no background job" no longer applies. Job runner (JobRunr) = `worker` KAN-161 (Dương), search = KAN-47 (Nhat Minh), MSG80 comment = KAN-131; tracker calls them through ports with stand-ins (user, 2026-11-07) |
| 2026-11-07 | STORY-011 | Run the job on the `worker` module's JobRunr (KAN-102): AC-011.1 stores the issue text in the suggestion result and the job carries only a reference to it; AC-011.6 fails the job so the worker retries it; add AC-011.9 (in-process run while the worker is not enabled). Out of Scope and "Required from other modules" updated | `worker` KAN-102 merged (#139): a job carries only a record UUID and no ticket content, and JobRunr retries a job that fails. User chose retries and, until platform binds the Workspace of a request, a configured dev Workspace (user, 2026-11-07) |
| 2026-11-07 | STORY-012 (new), STORY-011 | Add STORY-012 (KAN-131): after the suggestion job stores a suggestion, the tracker posts it on the issue as the MSG80 comment with the Workspace's Jira service account, once, and records the comment's id and time; AC-011.7 reworded so a rerun posts a comment that is still missing instead of stopping. Functional 2, Non-Functional 9, Out of Scope, Interface Contracts and Required from other modules follow | KAN-131 completes the flow "issue created → AI answers on the issue". User decisions of 07/11: the backend posts with the Workspace's Jira service account (`workspace.service_account_email` / `service_account_token`, created when a tenant is onboarded) rather than a Forge function or the Forge system token; a stand-in reads it from configuration until `workspace` is built; `suggestion_result` gets `jira_comment_id` and `commented_at`; MSG80 is posted without its "Related documents" sentence and names no source, so no Wiki access check or restricted title reaches the comment, which everyone who can see the issue reads — a deviation from SRS MSG80 (`{wiki_links}`) to tell the SRS author |
| 2026-11-12 | STORY-013 | Add the Project module's read-only Jira project lookup, Browse check and deduplicated statuses; expose TrackerProjectService and extend TicketTrackerClient | KAN-127 (project-integration) needs the Browse check and the project's statuses; one Jira client per tracker module boundary, decisions D22, D46 of kan-127-decisions.md |
| 2026-11-12 | STORY-013 | Correct client findProject return type to Optional<String>, empty on project 404; no acceptance criterion changes | Explicit RUN 2 contract, KAN-127 D56 |
| 2026-11-16 | STORY-012, STORY-013 | KAN-344: new AC-012.9 — every `JiraClient` call sends the service account's scoped token as `Authorization: Bearer` to `https://api.atlassian.com/ex/jira/{cloudId}` instead of Basic auth on the site; `JiraAccount` becomes `(siteUrl, cloudId, apiToken)`. AC-013.10, AC-013.12, functional requirement 9, the service account term and Required from other modules follow | RESEARCH-003: a real service account's scoped token gets 401 on the site URL; user decisions of 16/11 (option B, no email, workspace and tracker in one PR) |
| 2026-11-17 | STORY-012, STORY-013 | KAN-349: Jira calls use the T-Solve Jira App's app token held by `workspace` (STORY-014 there) instead of a customer service-account token; Non-Functional 3 and 9 and the service account term reworded; the 01/11 decision "the system token is not stored" is replaced. AC-012.9 and AC-013.10 are unchanged (same gateway and Bearer call, another token) | RESEARCH-005 and its probe; user decision 17/11 (option D) |
| 2026-11-18 | STORY-011 | KAN-370 (BUG-342): AC-011.9 runs in-process only while web jobs are also off; new AC-011.10 (a web process with web jobs enabled queues the suggestion job on the Jobs database for the worker process, in the request's Workspace or the single Active Workspace of the configured list) and AC-011.11 (no single Workspace or a queue failure: no job, a warning, still 202). Out of Scope follows | On staging the in-process job runs with no Workspace bound and the MSG80 comment is never posted (DP-121, 17/11); the Jira App webhook binds no Workspace either. User chose to queue for the worker like the review email (KAN-366, 368, 369), which also gives the retries of AC-011.6 (user, 2026-11-18) |
| 2026-11-27 | STORY-003, 011 | KAN-467 (BUG-403): new AC-003.9 (an "issue created" event from a site with no Workspace, or in a process with no Workspace catalog, answers 202, stores nothing and queues no job); Non-Functional 8 and Out of Scope: the tracker binds the Workspace of the FIT's `cloudId` for that webhook (the configured dev Workspace stand-in is dropped); note on AC-011.10 | The webhook bound no Workspace, so it did not reach the site's tenant database; decision 1A (Hiếu): the tracker binds it, as "issue updated" does |
| 2026-11-27 | STORY-014 | New STORY-014 (AC-014.1 to AC-014.3): read an issue's comments as plain text for the AI Solution draft; new `TrackerIssueService.comments` and `TicketTrackerClient.comments`. | User decision 2026-11-27 (KAN-474): when an issue moves to Done, AI fills the whole Solution form from the issue title, description and comment conversation, and leaves empty what it cannot tell; the job runs in the background so nobody waits for it. |

## Decisions (Issue Assist redesign, 05/12/2026)

| Id | Decision |
|----|----------|
| TR1 | The tracker posts on an Issue only when triage classifies it SIMPLE (triage AC-007.1). It stores the Confidence, the classification and its reason, and the Possible duplicate in the issue's suggestion result. |
| TR2 | **At most two automatic comments per Issue**: the Automatic comment (MSG80 with the answer links) and one reminder comment at X working hours. Each one posted is recorded in the Jira issue property `tsolve.assist` (`{commented, reminded}`), which the tracker reads before posting, so a restored database or a rerun never posts again. The Reporter's reason (AC-017.3) and the closing note for the assignee (AC-017.9) are not counted: they ask the Reporter nothing, and each is posted at most once per Issue. |
| TR3 | **Answer links**: two single-use tokens per Issue — SOLVED and NOT_SOLVED — random (≥ 128 bits), stored only as a SHA-256 hash, scoped to the issue's suggestion result. They open the public answer page `/answer/{token}` on the Workspace site without sign-in; the page shows the Issue and records the answer only when the Reporter confirms it with a button (user decision 24/12, before: as it opens, 14/12). A used or expired token shows the page with the earlier answer and records nothing. Both expire when either is used or when the Issue closes. |
| TR4 | **Countdown** (per Project, port `AutoCloseSettings` from `project-integration`: on/off, default off; X default 8, Y default 16 working hours; X ≥ 2, X + Y ≤ 40). Working hours come from `workspace` (port `WorkingHours`). At X after the Automatic comment the tracker posts the reminder; at Y after the reminder it closes the Issue through a transition to the Done status category as Closed for no response. Each step first reads the Issue from Jira. |
| TR5 | **No countdown, or countdown stopped,** when: the priority is High or Highest (urgent), a Resolver has been assigned by a person or has commented, the Reporter has commented or answered, or the Issue is no longer open in Jira. The countdown pauses while the Workspace is Suspended or its Jira connection is lost, and resumes with the remaining working time. |
| TR6 | **Reopen** is done in Jira, never by T-Solve (user decision 14/12). When an Issue T-Solve closed moves out of the Done category in Jira within Z = `TRACKER_REOPEN_DAYS` (default 7) calendar days of the close, the tracker records it, hands it to a Resolver and publishes "issue reopened". It counts as a wrong suggestion only when the Reporter had answered SOLVED. Whoever moved it, every move into or out of the Done category also publishes "issue closed" or "issue reopened", so that triage knows which Issues are open (AC-019.6, AC-019.7; decision 18/12). |
| TR7 | **Hand-over to a Resolver** (Q44 option 2): T-Solve sets the Jira assignee with the Jira App. The Resolver is the current assignee; when there is none, the Project's default Resolver (port `ProjectResolvers` from `project-integration`); with no default, the Issue stays unassigned and every Resolver of the Project is told. A Project Manager's reassign sets the Jira assignee too. |
| TR8 | **Outcome and timeline**: the tracker keeps one outcome per Issue (WAITING_FOR_REPORTER, SOLVED_AUTOMATICALLY, CLOSED_NO_RESPONSE, HANDED_TO_PERSON, REOPENED, NO_SUGGESTION) and a timeline of events (table `issue_assist_event`), read by triage through `IssueOutcomes`. The "issue closed" event may also carry CLOSED_IN_JIRA (AC-019.7), which is never stored as an outcome. People are told through the `notification` module's port (a log stand-in until it exists). |
| TR9 | **Jira Service Management**: on a service project the Automatic and reminder comments are customer-visible (comment property `sd.public.comment` = `{"internal": false}`). |
| TR10 | **Auto-assign** (20/12, decisions AA1–AA9; 27/12, AA10–AA18): in a hand-over with no current assignee, the tracker first finds the Resolvers of the Project who solved enough similar past tickets (skill), then chooses among them by the urgency of the Issue: the more urgent, the more a low workload counts against skill. Urgency comes from Jira — SLA, due date and priority, whichever is most urgent; T-Solve computes no SLA of its own. When nobody has the skill, the Resolver with the least work gets the Issue. On any failure the default Resolver path of TR7 runs. On/off by `TRACKER_AUTO_ASSIGN_ENABLED` (default off). |
| TR11 | **My Tickets** (27/12, GBR-01, UC-81*): Jira is the only place that holds a status. T-Solve reads the issues and the allowed transitions live, stores no copy and never works out a workflow itself. Only the current assignee changes a status by hand; Jira shows the T-Solve Jira App as the author, so the audit log records the person. |
| TR12 | **When T-Solve closes an Issue** (01/01, KAN-729): the customer's workflow decides. T-Solve makes the **closing transition** only when it is certain: Jira offers exactly one transition to the Done status category now, that transition has no required field without a default value, and the name of its target status does not mean cancelled or rejected (for example Cancelled, Rejected, Declined, Won't do, Duplicate, Đã hủy, Từ chối). In every other case T-Solve changes no status, fills in no field and leaves the closing to a person. “Solved” is the Reporter's word and is kept in both cases. |
| TR13 | **Supported issue types** (01/01, KAN-730): T-Solve handles a new Jira issue only when its Project supports the issue's type (project-integration P19). An issue of another type gets nothing from Issue Assist: no Automatic comment, hand-over, reminder, closing or duplicate check, and it is not shown or counted in Issue Assist. An issue created from T-Solve (label `tsolve-asked` or `tsolve-chatbot`) is always handled, because its Reporter asked T-Solve. The type is read once, when the issue is created: changing the type or the setting later neither starts nor stops anything for an existing issue. The Draft made when an issue moves to Done does not depend on the type. |

## Requirements

### Functional
1. Every Jira App API call is authenticated with a FIT from the T-Solve Forge app (STORY-001).
2. "Issue created" events arrive directly from a Forge trigger; an issue of a T-Solve Project is recorded as a
   suggestion result for that issue, and the event is acknowledged at once (STORY-003). The new issue then gets
   one suggestion job that asks search for a suggestion and stores the answer in that result (STORY-011), then
   posts it on the issue as the MSG80 comment (STORY-012).
3. The Issue Panel gets its data and can recompute suggestions (STORY-007); the Solution Form saves drafts and
   submits (STORY-008); the reporter answers whether the suggestion helped (STORY-010).

### Non-Functional
1. The event endpoint responds within Forge's limit of 5 seconds; it calls neither Jira nor any AI service.
2. Atlassian's JWKS is cached; a token signed with an unknown key id triggers at most one JWKS refresh.
3. Event calls carry no app system token. The app system token reaches the backend only on the token endpoint
   (workspace STORY-014), sent by a scheduled trigger and on install/upgrade; `workspace` keeps it encrypted in Redis
   until it expires, and the tracker reads it through `JiraServiceAccount.current()` for every Jira call (KAN-349;
   this replaces the decision of 01/11 that no system token is stored).
4. Logs and stored error details contain only ids, issue keys, status codes and error types — never ticket
   content, personal data or FITs.
5. Every Jira App API endpoint declares its roles with `@PreAuthorize`.
6. Errors are RFC 9457 `ProblemDetail` responses carrying an SRS message code: 401/403 → MSG08,
   unexpected or unavailable → MSG06, unless a criterion names another code.
7. UI calls (panel, Solution Form) answer within 20 seconds, below Forge's 25-second limit.
8. The tracker runs inside one tenant database: it reads and writes tenant tables without a Workspace ID. The
   "issue created" webhook binds the Workspace of the caller's Jira site — the FIT's `cloudId`; nothing in the request
   body chooses it — through the platform's Workspace catalog and tenant context, as the `jira-app` "issue updated"
   webhook does (AC-003.9). Platform owns how a bound Workspace is routed to its database; discovery stays where it is
   (Out of Scope).
9. The MSG80 comment is posted as the T-Solve Jira App, with the app token read from the `workspace` module for each
   call; the tracker never stores, logs or returns the token. Every call goes to the Atlassian API gateway with the
   token as Bearer (AC-012.9).

## User Stories

### STORY-001: Verify calls from the Jira App
- As the T-Solve server, I want to accept Jira App API calls only from my Forge app so that nobody can forge events or read panel data.
- Acceptance:
  - AC-001.1: WHEN a request to the Jira App API carries a FIT whose signature verifies against Atlassian's JWKS, whose issuer is `forge/invocation-token`, whose audience equals the configured app id, which is within its `nbf`/`exp` window, and which has a `context.cloudId`, THE tracker SHALL pass the request to its handler with the cloudId and the principal (if any).
  - AC-001.2: IF the `Authorization` header is missing or is not a Bearer token, THEN THE tracker SHALL respond 401 with MSG08 without calling the handler.
  - AC-001.3: IF the FIT signature does not verify, or its key id is unknown after one JWKS refresh, THEN THE tracker SHALL respond 401 with MSG08.
  - AC-001.4: IF the FIT issuer is not `forge/invocation-token` or its audience is not the configured app id, THEN THE tracker SHALL respond 401 with MSG08.
  - AC-001.5: IF the FIT is expired or not yet valid, or has no `context.cloudId`, THEN THE tracker SHALL respond 401 with MSG08.
  - AC-001.7: THE tracker SHALL never write a FIT to a log or to an error response.
  - AC-001.8: IF Atlassian's JWKS cannot be fetched and no cached key matches, THEN THE tracker SHALL respond 503 with MSG06 and record the error type.

### STORY-003: Receive "issue created" events
- As the Jira App, I want my "issue created" events accepted within Forge's 5-second limit so that Forge does not retry them and every new issue of a T-Solve Project is known to T-Solve.
- Acceptance:
  - AC-003.1: WHEN an "issue created" event arrives whose `issue.fields.project.key` is the Jira project key of an ACTIVE T-Solve Project that supports the issue (TR13), THE tracker SHALL store a suggestion result with that Project, the issue key, no sources, no suggested solution and no reporter answer, and respond 202.
  - AC-003.4: IF a suggestion result for the event's issue key already exists (Forge delivered the event again), THEN THE tracker SHALL respond 202 without storing a second one or changing the existing one.
  - AC-003.6: IF the event body is not a valid "issue created" event (no issue key, an issue key longer than 50 characters, or no `issue.fields.project.key`), THEN THE tracker SHALL respond 400 with the team's validation message code (missing field MSG01, too long MSG02, unreadable body MSG06) and store nothing.
  - AC-003.8: IF the event's project key is not the Jira project key of an ACTIVE T-Solve Project, THEN THE tracker SHALL respond 202 and store nothing.
  - AC-003.9: IF an "issue created" event arrives and the FIT's cloudId belongs to no Workspace in the platform's catalog, or the process has no Workspace catalog, THEN THE tracker SHALL respond 202, store nothing and queue no suggestion job.
  - AC-003.10: IF `IssueTypeSettings` answers that the Project does not support the event's issue type, and the issue has neither the label `tsolve-asked` nor `tsolve-chatbot`, THEN THE tracker SHALL respond 202, store nothing, queue no suggestion job and log only the issue key and the type's id.
  - AC-003.11: IF the event carries no issue type (an older installed Jira App), or an issue type without an id, THEN THE tracker SHALL treat the issue as supported; an unreadable `hierarchyLevel` counts as absent.
  - AC-003.12: THE Jira App SHALL send with the "issue created" event the issue type it reads from Jira: `issue.fields.issuetype` with `id`, `subtask` and `hierarchyLevel`.

### STORY-007: Serve the Issue Panel
- As Staff, I want the panel to show suggestions and the Solution state for the ticket I am viewing.
- Acceptance:
  - AC-007.1: WHEN a principal linked to an active T-Solve user requests panel data for an issue of a T-Solve Project, THE tracker SHALL return the stored suggestions (as search allows that user, including MSG76 when search is not available to them) and the Solution Form state from the ticket package: AI draft or MSG67, unsubmitted draft (MSG77), submitted and awaiting review (MSG65), or changes requested (MSG64).
  - AC-007.2: IF the principal is not linked to a T-Solve user, THEN THE tracker SHALL return panel data that only asks the user to sign in (MSG62), plus the MSG81 question when STORY-010 applies.
  - AC-007.3: IF the principal is linked to a deactivated T-Solve user, THEN THE tracker SHALL return panel data with MSG10 and nothing else.
  - AC-007.4: IF the issue's project is not a T-Solve Project, THEN THE tracker SHALL return panel data that says the project is not connected, with no suggestions.
  - AC-007.5: WHEN a linked active user asks to search again, THE tracker SHALL read the issue's current summary and description from Jira, ask search to recompute suggestions, and return them.
  - AC-007.6: IF search or Jira does not answer within 20 seconds, THEN THE tracker SHALL respond 503 with MSG06.

### STORY-008: Use the Solution Form
- As Staff, I want to save, submit or close the Solution Form from inside Jira.
- Acceptance:
  - AC-008.1: WHEN a linked active user saves the Solution Form as a draft, THE tracker SHALL pass it to the ticket package with that T-Solve user as author and return the result.
  - AC-008.2: WHEN a linked active user finishes the Solution Form, THE tracker SHALL pass it to the ticket package with that T-Solve user as author and return the result.
  - AC-008.3: WHEN a linked active user closes the Solution Form opened after resolving the issue, THE tracker SHALL submit an empty Solution for review through the ticket package (MSG70).
  - AC-008.4: IF the principal is not linked to an active T-Solve user, THEN THE tracker SHALL respond 403 with MSG62 and not call the ticket package.
  - AC-008.5: IF the ticket package rejects the request, THEN THE tracker SHALL return its error and message code unchanged.

### STORY-010: Answer the suggestion as the reporter
- As a reporter, I want to say whether the T-Solve suggestion solved my problem without signing in to T-Solve.
- Acceptance:
  - AC-010.1 (replaced 2026-12-05 by STORY-017, the answer page): WHILE the issue's suggestion result has a suggested solution (the MSG80 comment) and no reporter answer, and the principal is the issue's reporter, THE tracker SHALL include the MSG81 question in the panel data, even if the principal is not linked to a T-Solve user.
  - AC-010.2 (replaced 2026-12-05 by STORY-017): WHEN the reporter answers Yes or No, THE tracker SHALL store the answer and its time in the issue's suggestion result and return MSG82 for Yes or MSG83 for No.
  - AC-010.3: IF the principal is not the issue's reporter, THEN THE tracker SHALL respond 403 with MSG08 and not record an answer.
  - AC-010.4: IF the issue has no suggestion result with a suggested solution, or it was already answered (in the Issue Panel or on the answer page), THEN THE tracker SHALL respond 409 with MSG06 and not record an answer.
  - AC-010.5: WHILE the issue's suggestion result has a posted Automatic comment and no Reporter answer, and the principal is the issue's Reporter, THE tracker SHALL include the MSG81 question with the answers Solved and Not solved in the panel data, even if the principal is not linked to a T-Solve user.
  - AC-010.6: WHEN the Reporter answers Solved in the Issue Panel, THE tracker SHALL do what AC-017.1 does for a valid SOLVED token (AC-017.6 when the transition to Done fails) and return MSG82.
  - AC-010.7: WHEN the Reporter answers Not solved in the Issue Panel, THE tracker SHALL do what AC-017.2 does for a valid NOT_SOLVED token and return MSG83.

### STORY-011: Run the suggestion job for a new issue (KAN-22)
- As the system, I want every new issue of a T-Solve Project handed to the AI Solution Suggestion so that its reporter can get a suggested solution (UC-36, GBR-35).
- Acceptance:
  - AC-011.1: WHEN the tracker stores a new suggestion result (AC-003.1), THE tracker SHALL store the issue's summary and description as plain text in it, enqueue exactly one suggestion job that carries only a reference to that suggestion result, after the row is committed, and respond 202 without waiting for the job.
  - AC-011.2: IF the event is for an issue already recorded (AC-003.4) or for a project that is not an ACTIVE Project's (AC-003.8), THEN THE tracker SHALL enqueue no suggestion job.
  - AC-011.3: WHEN a suggestion job runs, THE tracker SHALL ask search for a suggestion with the job's Project, summary and description.
  - AC-011.4: WHEN search returns a suggestion, THE tracker SHALL store its sources, its suggested solution, the Confidence, the classification and its reason, and the Possible duplicate (key and similarity) in the issue's suggestion result and change no other field except the Reporter's email of AC-011.12 (TR1).
  - AC-011.5: WHEN search returns no suggestion, THE tracker SHALL leave the issue's suggestion result with no sources and no suggested solution.
  - AC-011.6: IF search fails or does not answer, or the suggestion result cannot be read or stored, THEN THE suggestion job SHALL fail so that the job runner retries it, leave the issue's suggestion result unchanged, and log only the issue key and the error type.
  - AC-011.7: IF the issue's suggestion result no longer exists or already has a suggested solution when the job runs, THEN THE tracker SHALL not ask search and SHALL change no suggestion field; a stored suggestion whose comment is still missing is posted (AC-012.3).
  - AC-011.8: IF the new issue has the label `tsolve-asked` (created from the Jira App's Ask T-Solve page, whose user already asked T-Solve), THEN THE tracker SHALL store its suggestion result and run its suggestion job like any other issue, record the label in the suggestion result and pass `askedBefore` true to `SuggestionSearch.suggest` (triage AC-007.10), so that duplicate detection and the Knowledge gap signal still run, and SHALL post no Automatic comment for it (AC-016.2). An issue with the label `tsolve-chatbot` (created by the web app Chatbot) or any other label is recorded and suggested like any other issue (GBR-40).
  - AC-011.9: WHERE neither the `worker` job runner nor web jobs are enabled, THE tracker SHALL run the suggestion job in its own process instead, without retries, and still respond 202 without waiting for it.
  - AC-011.10: WHERE web jobs are enabled and the `worker` job runner is not, THE tracker SHALL queue the suggestion job on the Jobs database for the worker process to run, in the request's Workspace or else the single Active Workspace of the configured list, run no job itself, and still respond 202 without waiting for it.
    Note: an "issue created" event reaches the queue only with its site's Workspace bound (AC-003.9, as the "issue
    updated" webhook binds its own), so for it the configured-list alternative here and the "no single Workspace" case
    of AC-011.11 do not arise.
  - AC-011.11: IF web jobs are enabled and there is no single Workspace or the job cannot be queued, THEN THE tracker SHALL queue no job, log a warning with only the issue key and the error type, and still respond 202.
  - AC-011.12: WHEN a suggestion job runs for a suggestion result with no stored Reporter email, THE tracker SHALL read the issue reporter's email from Jira with the Jira App and store it in the suggestion result; IF Jira hides the email, has no reporter, or the read fails, THEN THE tracker SHALL store no email, go on with the job, and log only the issue key and the outcome, never the email.

### STORY-012: Post the suggestion on the issue (KAN-131)
- As a reporter, I want the T-Solve suggestion to appear on my new issue as a comment so that I can try it without waiting for the team (UC-36, GBR-35).
- Terms: **service account** = the Workspace's Jira access as the T-Solve Jira App (the site's cloud id and the app token, from `workspace` STORY-014; KAN-349) that T-Solve uses to read and write Jira issues; **MSG80 comment** = MSG80 filled with the suggestion.
- Acceptance:
  - AC-012.1: WHEN the suggestion job has stored a suggestion classified SIMPLE (AC-011.4, TR1), THE tracker SHALL add one comment (the Automatic comment, STORY-016) to the issue in Jira with the service account, whose text is MSG80 with `{suggested_solution}` = the stored suggested solution and without its "Related documents" sentence.
  - AC-012.2: THE MSG80 comment SHALL never name, link or quote a source the suggestion was built from — neither a Wiki document nor a ticket; the sources stay only in the issue's suggestion result.
  - AC-012.3: WHEN the comment is added, THE tracker SHALL store the Jira comment id and the time in the issue's suggestion result (`jira_comment_id`, `commented_at`); WHEN a suggestion job runs for a suggestion result that has a suggested solution and no comment id, THE tracker SHALL add the comment without asking search again.
  - AC-012.4: IF the issue's suggestion result already has a comment id, THEN THE tracker SHALL add no comment.
  - AC-012.5: IF a comment was added but its id could not be stored (a rerun after a failure), THEN THE tracker SHALL find the existing MSG80 comment of the service account on the issue, store its id and add no second comment.
  - AC-012.6: WHEN the job stores no suggestion (AC-011.5), THE tracker SHALL add no comment.
  - AC-012.7: IF adding the comment fails (Jira unreachable, 5xx or 429, timeout), THEN THE suggestion job SHALL fail so that the job runner retries it, keep the stored suggestion, and log only the issue key, the HTTP status and the error type.
  - AC-012.8: IF the service account is missing, or Jira answers 401, 403 or 404, THEN THE tracker SHALL add no comment, keep the stored suggestion, end the job without a retry and log only the issue key and the reason.
  - AC-012.9: WHEN the tracker calls Jira with the service account, THE tracker SHALL send the request to `https://api.atlassian.com/ex/jira/{cloudId}` + the REST path, with the cloud id of `JiraServiceAccount.current()` and the header `Authorization: Bearer <token>`, and no Basic authentication or email.

### STORY-013: Read a Jira project for the Project module (KAN-127)
- As the Project module, I want to read the Jira project and its statuses using the Workspace's service account so that the Project Manager can test Browse projects and choose the initial Project settings without entering a token.
- Acceptance:
  - AC-013.1: WHEN `TrackerProjectService.findProject(key)` is called and the Workspace's service account receives 200 from `GET /rest/api/3/project/{key}` and `GET /rest/api/3/project/{key}/statuses`, THE tracker SHALL return `FOUND` with the canonical key returned by the project read and every status returned by the statuses read.
  - AC-013.2: WHEN statuses occur under several issue types, THE tracker SHALL return each status id once in first-seen order across issue types, keeping the first occurrence's name and category.
  - AC-013.3: WHEN a status is returned, THE tracker SHALL expose its string `id`, string `name` and boolean `done`, with `done` true exactly when that status's `statusCategory.key` is `done`.
  - AC-013.4: IF either Jira read answers 404, THEN THE tracker SHALL return `NOT_FOUND` without propagating an exception to the Project module.
  - AC-013.5: IF `JiraServiceAccount.current()` returns no service account, THEN THE tracker SHALL return `DENIED` without calling Jira.
  - AC-013.6: IF either Jira read answers 401, 403 or any other 4xx except 404 and 429, THEN THE tracker SHALL return `DENIED` without propagating an exception to the Project module.
  - AC-013.7: IF either Jira read answers 5xx or 429, times out, is unreachable or does not answer, THEN THE tracker SHALL return `UNAVAILABLE` without a partial project result or an exception crossing the service boundary.
  - AC-013.8: IF a successful Jira response has no nonblank canonical key, a status has no nonblank id or name, or a response body is unreadable, THEN THE tracker SHALL return `UNAVAILABLE` (KAN-127 D53).
  - AC-013.9: WHEN both reads succeed and the statuses response is a valid empty array, THE tracker SHALL return `FOUND` with an empty statuses list.
  - AC-013.10: THE lookup SHALL use `JiraServiceAccount.current()` and the `JiraClient` gateway Bearer authentication of AC-012.9 with a 5-second connect timeout and a 10-second read timeout, as STORY-012 does.
  - AC-013.11: IF the project read fails, THEN THE tracker SHALL make no statuses call.
  - AC-013.12: THE lookup's logs SHALL carry only the project key, HTTP status when available and lookup outcome, never the service-account API token or a Jira response body.
  - AC-013.13: THE lookup SHALL persist no data and return no service-account credential or Jira response body.
  - AC-013.14: WHEN `TrackerProjectService.issueTypes(key)` is called, THE tracker SHALL return `FOUND` with the `id`, `name`, `subtask` and `hierarchyLevel` of each issue type that `GET /rest/api/3/project/{key}` returns, in Jira's order.
  - AC-013.15: IF that read fails or its body is unreadable, THEN THE tracker SHALL answer the outcomes of AC-013.4 to AC-013.8 with no type; AC-013.10, AC-013.12 and AC-013.13 SHALL apply to it.

### STORY-014: Read an issue's comments for the AI Solution draft (KAN-474)
- As the jira-app module, I want the comments of a Jira issue as plain text so that AI can draft the Solution from the conversation on the issue.
- Acceptance:
  - AC-014.1: WHEN `TrackerIssueService.comments(issueKey)` is called for a Workspace that has a service account, THE tracker SHALL read the newest 100 comments of the issue from `GET /rest/api/3/issue/{issueKey}/comment` with that account and SHALL return their plain text oldest first, leaving out empty comments and the comments written by the service account itself (T-Solve's suggestion comments).
  - AC-014.2: IF the Workspace has no service account, or the read answers anything but 200, times out, is unreachable or has an unreadable body, THEN THE tracker SHALL return an empty list and SHALL not let an exception cross the service boundary.
  - AC-014.3: THE read SHALL use the `JiraClient` gateway Bearer authentication and timeouts of AC-013.10, SHALL persist no data, and its logs SHALL carry only the issue key, the HTTP status when available and the outcome, never a comment's text or the API token.

### STORY-015: List the Jira site's projects for the Project module (KAN-495)
- As the Project module, I want the projects the Workspace's Jira App can see, so that a Project Manager picks Projects
  from a list instead of typing keys.
- Acceptance:
  - AC-015.1: WHEN `TrackerProjectService.listProjects()` is called and every page read with the Workspace's Jira App account answers 200, THE tracker SHALL return `FOUND` with every project of every page as `{key, name, categoryId, categoryName}` in the order received, the category from the project's `projectCategory` (`id`, `name`; both null when the project has none); it SHALL read `GET /rest/api/3/project/search` with `orderBy=key`, `maxResults=50` and `startAt` from 0, and read the next page while `isLast` is false.
  - AC-015.2: THE tracker SHALL read at most 20 pages (1,000 projects) and return what it has read when that limit is
    reached.
  - AC-015.3: IF `JiraServiceAccount.current()` returns no account, THEN THE tracker SHALL return `DENIED` without
    calling Jira.
  - AC-015.4: IF a page answers 401, 403 or another 4xx except 429, THEN THE tracker SHALL return `DENIED`; IF a page
    answers 5xx or 429, times out, is unreachable, has an unreadable body or a project without a nonblank key or name,
    THEN THE tracker SHALL return `UNAVAILABLE`; in both cases with no partial list and no exception crossing the
    service boundary.
  - AC-015.5: THE read SHALL use the `JiraClient` gateway Bearer authentication and timeouts of AC-013.10.
  - AC-015.6: THE read SHALL persist no data, and its logs SHALL carry only the page number, the HTTP status when
    available, the number of projects and the outcome, never the token or a Jira response body.


### STORY-016: Post the Automatic comment only for a Simple issue
- As a Reporter, I want an answer on my Issue only when T-Solve is confident, with links to tell whether it worked, so that I am not misled and answering costs me nothing.
- Acceptance:
  - AC-016.1: WHEN a stored suggestion is classified SIMPLE, THE tracker SHALL post the Automatic comment with the two answer links of TR3 (Solved, Not solved) and record `commented` in the issue property `tsolve.assist`.
  - AC-016.2: WHEN a stored suggestion is classified COMPLEX, THE tracker SHALL post no comment, set the outcome NO_SUGGESTION (reason BELOW_THRESHOLD or ASSIST_OFF) or HANDED_TO_PERSON (reason ASKED_BEFORE, RESTRICTED_SOURCE or POSSIBLE_DUPLICATE), and hand the Issue to a Resolver (STORY-021) for every reason except ASSIST_OFF, so that every Complex Issue of a Project with Issue Assist on goes to a person (brief: "Every other Issue is a Complex issue and goes to a Resolver"; decision 08/12).
  - AC-016.3: IF the issue property `tsolve.assist` already records `commented`, THEN THE tracker SHALL post no Automatic comment and store nothing new except the comment id it finds (AC-012.5).
  - AC-016.4: WHERE the Jira project is a Jira Service Management project, THE tracker SHALL post the Automatic comment and the reminder as customer-visible comments (TR9).
  - AC-016.5: IF the issue property cannot be read or written, THEN THE suggestion job SHALL fail so that the job runner retries it, and post no comment.
  - AC-016.6: WHEN the Automatic comment is posted, THE tracker SHALL set the outcome WAITING_FOR_REPORTER and add the timeline event COMMENTED.
  - AC-016.7: IF the Issue is in the Done status category in Jira when the tracker is about to post the Automatic comment (AC-012.1, AC-016.1, AC-020.2) or to hand a Complex Issue to a Resolver (AC-016.2), THEN THE tracker SHALL post no comment and hand the Issue to no one, keep the stored suggestion, and set the outcome NO_SUGGESTION when the Issue has no outcome yet. An Automatic comment that is already on the Issue is still recorded (AC-012.5, AC-016.3). IF Jira cannot be reached for this check, THEN THE suggestion job SHALL fail so that the job runner retries it.

### STORY-017: Answer on the answer page
- As a Reporter, I want to answer Solved or Not solved with one click and without signing in, so that T-Solve knows the result.
- Acceptance:
  - AC-017.1: WHEN the Reporter confirms the answer of a valid SOLVED token, THE tracker SHALL record the answer SOLVED and its time in the suggestion result, invalidate the SOLVED and NOT_SOLVED tokens, set the outcome SOLVED_AUTOMATICALLY, make the closing transition of TR12, add the timeline events ANSWERED and CLOSED, and publish "issue closed".
  - AC-017.2: WHEN the Reporter confirms the answer of a valid NOT_SOLVED token, THE tracker SHALL record the answer NOT_SOLVED, stop the countdown, invalidate the SOLVED and NOT_SOLVED tokens, set the outcome HANDED_TO_PERSON and hand the Issue to a Resolver (STORY-021).
  - AC-017.3: WHEN a valid, unused token is opened, THE answer page SHALL show the Issue key, the summary, what the answer does and one button to confirm it, and THE tracker SHALL record nothing, so that a link opened by mistake or by a mail scanner changes nothing. WHEN the answer is confirmed, THE answer page SHALL show the answer just recorded; WHERE the answer is NOT_SOLVED, it SHALL then accept one optional one-line reason (at most 500 characters), which the tracker adds to the timeline and posts on the Issue as the Reporter's words quoted by the Jira App; WHERE the answer is SOLVED, it SHALL say “Thank you. Your issue is closed.” when T-Solve closed the Issue and “Thank you. Your support team will close this issue.” when it did not, with the line "If the problem comes back, contact your support team to reopen the issue." and accept no text (user decision 14/12).
  - AC-017.4: IF the token is unknown, THEN THE answer page SHALL say that the link is not valid; IF it is used or expired, THEN THE answer page SHALL show the earlier answer, or, when there is none, say (not as an error) "This link has expired. If you still need help, contact your support team to reopen the issue."; in each case THE tracker SHALL record nothing.
  - AC-017.5: THE tracker SHALL store only the SHA-256 hash of each token, never log a token, and answer a token request in the token's Workspace only.
  - AC-017.6: IF there is no closing transition (TR12) after SOLVED, or Jira refuses it, THEN THE tracker SHALL keep the answer, leave the Issue's status unchanged, set the outcome SOLVED_AUTOMATICALLY without a close time, hand the Issue to a Resolver (AC-021.1, AC-021.2) with the reason on the timeline, and tell the Project Manager the reason.
  - AC-017.7: WHEN the tracker looks for the closing transition, THE tracker SHALL read the transitions from Jira at that moment, and the reason of AC-017.6 and AC-018.8 SHALL say which condition of TR12 failed: no transition to Done, several transitions to Done, a required field, or a status that means cancelled.
  - AC-017.8: WHEN the tracker hands over an Issue by AC-017.6, THE notification to the Resolver SHALL say that the Reporter confirmed that the Issue is solved, that it only needs to be closed in Jira, and why T-Solve did not close it.
  - AC-017.9: WHERE the Issue handed over by AC-017.6 has a Jira assignee who has no T-Solve account, THE tracker SHALL post one comment with the text of AC-017.8 on the Issue, as an internal comment on a service project (TR9); IF Jira does not take the comment, THEN THE tracker SHALL log it and go on.
  - AC-017.10: WHEN an Issue with the outcome SOLVED_AUTOMATICALLY and no close time moves into the Done status category, THE tracker SHALL store the close time and publish "issue closed" with the outcome SOLVED_AUTOMATICALLY and its `bestTicketId`, so that the use of the Solution is counted once.

### STORY-018: Remind the Reporter and close for no response
- As a Project Manager, I want an Issue whose Reporter does not answer closed after a reminder, so that answered Issues do not pile up.
- Acceptance:
  - AC-018.1: WHILE automatic closing is on for the Project and none of the TR5 stop conditions holds, WHEN X working hours have passed since the Automatic comment with no answer, THE tracker SHALL post one reminder comment that names the close time and record `reminded` in `tsolve.assist`.
  - AC-018.2: WHEN Y working hours have passed since the reminder with no answer, THE tracker SHALL read the Issue from Jira, and IF it is still open with no TR5 stop condition, make the closing transition of TR12, set the outcome CLOSED_NO_RESPONSE, add the timeline event CLOSED_NO_RESPONSE and publish "issue closed".
  - AC-018.3: WHILE automatic closing is off for the Project, THE tracker SHALL post no reminder and close nothing; the Issue stays WAITING_FOR_REPORTER until the Reporter answers or comments (AC-018.4).
  - AC-018.4: WHEN the Reporter comments on the Issue in Jira while its outcome is WAITING_FOR_REPORTER and its countdown is waiting or running, THE tracker SHALL stop the countdown, set the outcome HANDED_TO_PERSON and hand the Issue to a Resolver, whether automatic closing is on or off for the Project. THE tracker SHALL look at the comments of each such Issue about every 30 minutes (at most 50 Issues per run, the longest unread first).
  - AC-018.5: WHEN the priority is High or Highest, or a person assigns a Resolver or a Resolver comments, THE tracker SHALL stop the countdown and add a timeline event with the reason.
  - AC-018.6: WHILE the Workspace is Suspended or its Jira connection is lost, THE tracker SHALL pause the countdown and resume it with the remaining working time once both are back.
  - AC-018.7: THE tracker SHALL count X and Y in the Workspace's Working hours (TR4); IF `tsolve.assist` already records `reminded`, THEN THE tracker SHALL post no second reminder.
  - AC-018.8: IF there is no closing transition (TR12) or it fails (4xx, or 5xx after retries), THEN THE tracker SHALL leave the Issue open, set the outcome HANDED_TO_PERSON, hand it to a Resolver with the reason on the timeline, and tell the Project Manager.

### STORY-019: Reopen a closed Issue
- As a Resolver, I want an Issue that someone reopens in Jira after T-Solve closed it to come back to a person, so that a wrong answer does not leave the Reporter stuck. Reopening itself is done in Jira (TR6); the answer links do not reopen (decision 14/12, AC-019.1, AC-019.4 and AC-019.5 removed).
- Acceptance:
  - AC-019.2: WHEN an Issue closed by T-Solve (outcome SOLVED_AUTOMATICALLY or CLOSED_NO_RESPONSE) moves out of the Done status category in Jira within Z days of the close, THE tracker SHALL set the outcome REOPENED, hand it to a Resolver, add the timeline event REOPENED and publish "issue reopened"; it SHALL make no transition in Jira.
  - AC-019.3: WHEN an Issue is reopened and the Reporter had answered SOLVED, THE tracker SHALL publish "issue reopened" with `wrongSuggestion = true`; otherwise `false`.
  - AC-019.6: IF the Issue moves out of Done more than Z days after the close, was not closed by T-Solve, or is already REOPENED, THEN THE tracker SHALL record nothing and hand it to no one, and SHALL publish "issue reopened" with `wrongSuggestion = false`.
  - AC-019.7: WHEN an Issue moves into the Done status category in Jira, THE tracker SHALL publish "issue closed" with the outcome CLOSED_IN_JIRA and no `bestTicketId`, whoever made the move (a person, or T-Solve itself by AC-017.1 or AC-018.2; except for the case of AC-017.10), and SHALL change no outcome and add no timeline event.
  - AC-019.8: IF an Issue moves out of Done and reading its suggestion result or recording the timeline event REOPENED fails, THEN THE tracker SHALL publish "issue reopened" with `wrongSuggestion = false`, hand the Issue to no one, and SHALL not fail the "issue updated" call.
  - AC-019.9: IF the hand-over of AC-019.2 fails for any reason after the timeline event REOPENED is recorded, THEN THE tracker SHALL queue the follow-up job, which retries the hand-over and then publishes "issue reopened" as in AC-019.3, and SHALL not fail the "issue updated" call.

### STORY-020: Confirm or dismiss a Possible duplicate
- As a Resolver, I want to confirm a Possible duplicate and have it linked in Jira, or dismiss it and have the Reporter still get the answer.
- Acceptance:
  - AC-020.1: WHEN triage calls `IssueAssistActions.confirmDuplicate(issueKey, duplicateOfKey)`, THE tracker SHALL create a Jira issue link of type Duplicate from the Issue to the other one, add the timeline event DUPLICATE_LINKED and post no Automatic comment.
  - AC-020.2: WHEN triage calls `IssueAssistActions.dismissDuplicate(issueKey)`, the stored Confidence reaches the Project's threshold and the issue has no label `tsolve-asked` (AC-011.8), THE tracker SHALL post the Automatic comment as in STORY-016 and start the countdown.
  - AC-020.3: IF the Duplicate link type does not exist on the site or Jira refuses the link, THEN THE tracker SHALL return an error that triage shows, and add the reason to the timeline.

### STORY-021: Hand over, reassign, outcome and timeline
- As a Resolver or a Project Manager, I want an Issue that needs a person assigned to one in Jira and its history kept, so that nothing stays unnoticed.
- Acceptance:
  - AC-021.1: WHEN the tracker hands an Issue to a Resolver, THE tracker SHALL keep the current Jira assignee, or else set the assignee to the recommended Resolver of STORY-023 when there is one, or else to the Project's default Resolver (TR7, TR10), add the timeline event HANDED_OVER and tell the Resolver.
  - AC-021.2: IF there is no assignee and no default Resolver, THEN THE tracker SHALL leave the Issue unassigned and tell every Resolver of the Project.
  - AC-021.3: WHEN a Project Manager of the Project reassigns the Issue to a Resolver of the Project, THE tracker SHALL set the Jira assignee to that person and add the timeline event REASSIGNED with both names.
  - AC-021.4: IF the person is not a Resolver of the Project, or the principal is not a Project Manager of it, THEN THE tracker SHALL respond 403 with MSG08 and change nothing.
  - AC-021.5: IF Jira refuses the assignee (no assign permission, user not assignable), THEN THE tracker SHALL keep the Resolver in T-Solve (the newly chosen Resolver stays recorded; T-Solve does not roll back to the previous one, decided 11/12), add the reason to the timeline and tell the Project Manager.
  - AC-021.6: THE tracker SHALL expose `IssueOutcomes` to triage: the outcome, the Resolver and the timeline (event type, time, actor, reason) of an issue key, newest last.
  - AC-021.7: THE tracker SHALL never store the Reporter's comment text beyond the one-line answer comment, and log only ids and event types.

### STORY-022: Read a Jira project's Issue history for the Dashboard
- As the `dashboard-audit` nightly job, I want the Issues of a Jira project created or resolved since a time, so that MTTR and the baseline are computed from Jira (dashboard-audit STORY-007, AC-007.2).
- Acceptance:
  - AC-022.1: WHEN `TrackerIssueHistory.issues(projectKey, since)` is called with the Workspace bound, THE tracker SHALL search Jira with the Workspace's Jira App account for the issues of that project created, resolved or moved to another status category at or after `since`, page by page (`maxResults` 100), newest created first, and return each one as `TrackerIssueRecord(key, createdAt, resolvedAt, statusCategory, statusCategoryChangedAt, reporterAccountId)`, `resolvedAt` and `reporterAccountId` null when Jira has none.
  - AC-022.2: THE read SHALL use the `JiraClient` gateway Bearer authentication and timeouts of AC-013.10, read at most 50 pages, and persist nothing. IF more pages remain, THEN THE tracker SHALL return the issues it read, leaving out the oldest created ones, and log a warning with the project key only.
  - AC-022.3: IF there is no Jira account, or a page answers an error, times out or has an unreadable body, THEN THE tracker SHALL throw `TrackerUnavailableException` carrying no Jira body, so that the dashboard job records a failed run (dashboard-audit AC-007.8), and SHALL log only the project key, the page number and the HTTP status.

### STORY-023: Auto-assign an Issue by skill, urgency and workload
- As a Project Manager, I want an Issue that needs a person assigned to a Resolver who knows the problem and, when it is urgent, has time for it, so that it is solved in time without my triage (TR10).
- Terms: **candidate** = an Active Resolver of the Project (`ProjectResolvers`) with a linked Jira account; **neighbour** = a past ticket of the same Project with a Jira key, returned by `SolutionRetrieval.nearestJiraTicketsOfProject` (search STORY-016) for the bge-m3 vector of the Issue's summary and description with similarity at least `TRACKER_AUTO_ASSIGN_MIN_SIMILARITY` (default 0.5), at most 20; **skill** of a candidate = the sum of the similarities of the neighbours whose Jira assignee is linked to them; **urgency** = a level from 1 (lowest) to 5 (highest), AC-023.10 to AC-023.13; **workload** of a candidate = the sum of the urgency levels of the open Issues (status category not Done) of the Issue's Jira project assigned to them; **qualified** = a candidate whose skill is at least `TRACKER_AUTO_ASSIGN_MIN_SCORE` (default 1.0) and at least half of the highest skill among the candidates.
- Acceptance:
  - AC-023.1: WHERE `TRACKER_AUTO_ASSIGN_ENABLED` is true, WHEN the tracker hands over an Issue that has no Jira assignee (AC-021.1), THE tracker SHALL compute the skill and the workload of every candidate and the urgency of the Issue before it considers the default Resolver.
  - AC-023.2: THE tracker SHALL read the Jira assignees of all neighbours in one Jira search by issue key, and the open Issues assigned to the candidates with their priority, due date and SLA in one Jira search (at most 500 Issues), both with the Jira App account and the `JiraClient` timeouts.
  - AC-023.3: WHEN at least one candidate is qualified, THE tracker SHALL choose among the qualified ones only: the highest value of skill minus workload times the weight of the Issue's urgency — 0 at level 1, 0.01 at level 2, 0.03 at level 3, 0.2 at level 4 (configurable) — and at level 5 the lowest workload.
  - AC-023.4: WHEN two qualified candidates are equal under AC-023.3, THE tracker SHALL pick the one with the higher skill, then the one with the lower workload, then the one whose most similar neighbour is more similar.
  - AC-023.5: IF there is no candidate, THEN THE tracker SHALL go on with the default Resolver path of AC-021.1 and AC-021.2 and record no AUTO_ASSIGNED event.
  - AC-023.6: IF the embedding, the retrieval or a Jira search fails or times out, THEN THE tracker SHALL go on with the default Resolver path, record no AUTO_ASSIGNED event, and log only the issue key and the error type.
  - AC-023.7: IF Jira refuses the assignee chosen by AC-023.3 or AC-023.14, THEN THE tracker SHALL behave as AC-021.5 with that candidate.
  - AC-023.8: WHERE `TRACKER_AUTO_ASSIGN_ENABLED` is false (the default), THE tracker SHALL call neither the embedding, the retrieval nor the Jira searches of this story and SHALL read no SLA.
  - AC-023.9: THE tracker SHALL store and log no ticket id, title or content of a neighbour, in the timeline, a notification or a log line; a neighbour's assignee is held only while the score is computed.
  - AC-023.10: THE tracker SHALL set the urgency of an Issue to the highest of the levels that its SLA, its due date and its priority give, and to 3 when none of them gives a level.
  - AC-023.11: THE tracker SHALL give the priority Highest the level 5, High 4, Medium 3, Low 2 and Lowest 1, ignoring letter case; a missing priority or any other name gives no level.
  - AC-023.12: WHEN an Issue has a deadline, THE tracker SHALL count the Working hours of the Workspace (TR4) from now to the deadline and give the level 5 below 4 hours or when the deadline has passed, 4 below 8 hours, 3 below 24 hours, 2 below 40 hours, and 1 from 40 hours on (limits configurable). The deadline of a Jira due date is the end of that day in the Workspace's time zone.
  - AC-023.13: WHERE the Issue carries the Jira Service Management SLA "Time to resolution" with a running cycle, THE tracker SHALL use the breach time that Jira gives as the deadline of the SLA; a paused, completed or missing cycle gives no level. T-Solve SHALL compute no SLA of its own.
  - AC-023.14: IF there are candidates but none is qualified, THEN THE tracker SHALL choose the candidate with the lowest workload; on a tie the one with the highest skill, else the Project's default Resolver when they are among the tied, else the one with the fewest open Issues, else the one who was added to T-Solve first.
  - AC-023.15: WHEN a candidate is chosen by AC-023.3 or AC-023.14, THE tracker SHALL set the Jira assignee to them, record them as the Resolver, add the timeline event AUTO_ASSIGNED and tell the Resolver as in AC-021.1. The event SHALL hold the candidate, the way of the choice (`SIMILAR_TICKETS` or `LEAST_WORK`), the urgency level and what gave that level (`SLA`, `DUE_DATE`, `PRIORITY` or none).
  - AC-023.16: THE Issue Assist timeline SHALL show an AUTO_ASSIGNED event as "Auto-assigned: solved similar tickets" or "Auto-assigned: least work"; an event recorded before this change keeps its text "Auto-assigned by similar tickets".
  - AC-023.17: IF the list of Jira fields cannot be read or has no "Time to resolution" SLA field, THEN THE tracker SHALL go on without SLA, using the due date and the priority.

### STORY-024: See my issues and change their status (My Tickets, UC-81*)
- As a Ticket Resolver or Project Manager, I want to see the Jira issues assigned to me and change their status in T-Solve, so that I do not open Jira for each change (TR11).
- Terms: **own Projects** = the Active Projects where the user is a Resolver or a Project Manager; **own issue** = an issue of the Jira project of an own Project whose Jira assignee is the Jira account linked to the user; **transition** = a step of the Jira workflow that Jira offers for the issue now; **blocked transition** = a transition with a required field that has no default value; **open Draft** = the user's own Solution Form Draft for the issue, as jira-app STORY-011 defines it (the issue has no ticket and is last recorded in the Done status category).
- Acceptance:
  - AC-024.1: WHEN a Ticket Resolver or Project Manager opens My Tickets, THE tracker SHALL read from Jira, in one search with the Workspace's Jira App account, their own issues outside the Done status category, last updated first, the first 100 of them, and return for each its key, summary, Project, priority, status and update time.
  - AC-024.2: WHERE the user asks to show done issues, THE tracker SHALL also return the own issues in the Done status category, within the same 100 per answer; WHEN Jira has more matching issues, THE answer SHALL carry the token of the next 100.
  - AC-024.3: IF no Jira account is linked to the user, THEN THE tracker SHALL call Jira for nothing and return an empty list marked as not linked, and the screen SHALL show MSG_NEW_MT_1.
  - AC-024.4: IF the user has neither the role Ticket Resolver nor Project Manager, THEN THE tracker SHALL respond 403 with MSG08; IF they have no own Project, THEN THE tracker SHALL return an empty list without calling Jira.
  - AC-024.5: WHEN the user opens the status list of an own issue, THE tracker SHALL return the transitions Jira offers for it now, each with its id, the name and category of its target status, and whether it is blocked; THE tracker SHALL derive no transition itself.
  - AC-024.6: WHEN the user selects a transition of an own issue, THE tracker SHALL read the issue and its transitions from Jira again, make the transition with the Workspace's Jira App account, read the issue once more and return the status Jira then shows.
  - AC-024.7: IF the issue is not assigned to the user when the tracker reads it, THEN THE tracker SHALL make no transition and respond 409 with MSG_NEW_MT_4; IF its Jira project is not one of an own Project, THEN THE tracker SHALL respond 403 with MSG08 without calling Jira.
  - AC-024.8: IF the selected transition is blocked, THEN THE tracker SHALL make no transition and respond 409 with MSG_NEW_MT_3; the screen SHALL show a blocked transition as not selectable with MSG_NEW_MT_3 and a link that opens the issue in Jira.
  - AC-024.9: IF Jira no longer offers the selected transition or refuses it, THEN THE tracker SHALL respond 409 with MSG_NEW_MT_5, and the screen SHALL read the list again.
  - AC-024.10: IF Jira cannot be reached, answers 429 or 5xx, or the Workspace has no Jira App account, THEN THE tracker SHALL respond 503 with MSG06, SHALL not send a transition a second time, and the screen SHALL show no status of its own.
  - AC-024.11: WHEN a transition succeeds, THE tracker SHALL write one audit log entry with the user, the issue key, the old status and the new status.
  - AC-024.12: WHEN a transition moves an issue into or out of the Done status category, THE system SHALL handle it as the same move made in Jira by the assignee (jira-app AC-005.7 to AC-005.13, AC-019.2, AC-019.6, AC-019.7), because the Jira App gets no event for its own changes; IF that handling fails, THEN THE tracker SHALL still answer that the status changed and log the issue key and the error type.
  - AC-024.13: THE My Tickets screen SHALL be in the menu of Ticket Resolvers and Project Managers, list 20 issues per page with filters by Project and status and a “Show done” switch (off by default), show MSG04 when empty and MSG_NEW_MT_2 when an issue has no transition, and read every part of the list it shows again every 60 seconds while it is visible and when the user selects Refresh.
  - AC-024.14: THE tracker SHALL store no issue, status or transition of this story, and its logs SHALL carry only issue keys, HTTP statuses and error types.
  - AC-024.15: WHEN the tracker returns the own issues, THE answer SHALL say for each whether the user has an open Draft for it; it SHALL say so only for an issue whose status in Jira is in the Done status category, and never because of another user's Draft.
  - AC-024.16: WHEN a transition moves an issue into the Done status category, THE answer SHALL say whether the user has an open Draft for it after the handling of AC-024.12.
  - AC-024.17: WHERE an own issue has an open Draft, THE My Tickets screen SHALL show the link “Write the Solution” on it, also right after the change of AC-024.16; WHEN the user selects the link, THE screen SHALL open the issue in Jira in a new tab, where the user continues the Draft (UC-19).
  - AC-024.18: IF the open Drafts cannot be read, THEN THE tracker SHALL return the issues, or the changed status, without an open Draft and log the error type.
  - AC-024.19: WHEN the user opens My Tickets, THE tracker SHALL return the choices of the filters: every own Project with its Jira project key, and for each the statuses of its Jira project (id and name), read from Jira; IF the statuses of a Project cannot be read, THEN THE tracker SHALL return that Project without statuses; IF no Jira account is linked to the user or they have no own Project, THEN THE tracker SHALL return no choice without calling Jira.
  - AC-024.20: WHEN the user selects a Project or a status, THE tracker SHALL search Jira for the own issues of that Project and in that status only, so that a filter finds issues beyond the first 100; THE screen SHALL offer the statuses of the selected Project, or of all own Projects when none is selected, each name once, and SHALL start again at the first page.
  - AC-024.21: IF the selected Project is not an own Project, THEN THE tracker SHALL respond 403 with MSG08 without calling Jira; IF a status id or the token is malformed, THEN THE tracker SHALL respond 400 with MSG06 without calling Jira.
  - AC-024.22: WHEN the answer carries a next token and the screen holds fewer than 500 issues, THE screen SHALL show the button “Load more”; WHEN the user selects it, THE screen SHALL add the next 100 issues below the ones it holds and list no issue twice; IF that read fails, THEN THE screen SHALL keep the issues it holds, show MSG06 and let the user try again.
  - AC-024.23: WHEN the screen holds 500 issues and Jira has more, THE screen SHALL show MSG_NEW_MT_6 instead of the button.
  - AC-024.24: THE tracker SHALL return only own issues, whatever token the request carries: an issue of another assignee or of another Jira project is left out.

## Out of Scope
- Discovery: finding the tenant database from the request (catalog `tenant_workspace`, by site name or Jira
  `cloudId`), and refusing a FIT whose cloudId belongs to no Workspace (was AC-001.6).
- Registering the Workspace's Jira site and its cloudId (was STORY-002) — Workspace Setup (UC-08) writes
  `tenant_workspace.jira_cloud_id` in the catalog.
- Computing the AI Solution Suggestion (retrieval, relevance threshold, LLM text) — `search` KAN-47; tracker only
  calls it (STORY-011).
- Entering, encrypting and replacing the Workspace's Jira service account and reminding the Admin before its
  token expires (UC-08, UC-09) — `workspace`; tracker only reads it (STORY-012).
- Showing the sources of a suggestion to the reporter (MSG80's "Related documents"): left out of the comment (user,
  2026-11-07); a later change may show them in the Issue Panel with a per-viewer access check.
- The job runner: JobRunr, its storage, retries, not running jobs of a Suspended Workspace, the per-Workspace cap
  — `worker` KAN-102 (merged) / KAN-161; tracker enqueues through the worker's `TenantJobService` when the worker is
  enabled, queues it for the worker process from a web process with web jobs enabled (AC-011.10), else runs the job
  in-process (AC-011.9).
- Routing a bound Workspace to its tenant database — platform; and binding the Workspace of any request other than
  the "issue created" webhook, which the tracker binds itself (Non-Functional 8, AC-003.9) — platform / discovery.
- Skipping issues of a deleted Department (KAN-22): the `project` module does not map the Department yet; added
  when it does.
- AI draft Solution when an issue is Done and the "issue updated" event (was STORY-006, AC-003.2, AC-003.3).
- Event clean-up (was STORY-009) — no event table.
- Suggestion search and permissions, AI drafting, Solution Form validation, Evidence files, Review Queue —
  packages `search`, `ticket`, `knowledge` (other owners); tracker only calls them.
- Linking a Jira account to a T-Solve user and the sign-in flow (MSG73–MSG75) — `identity`.
- Classification, Confidence, duplicate detection and the Issue Assist screen — `triage`; Working hours — `workspace`; the Project Detail fields for automatic closing and the default Resolver — `project-integration`; the bell and emails — `notification`.
- Staff feedback on suggestions (MSG26) — a later change once `search` defines it.
- Retrying a failed Solution Form submit and MSG69 — `jira-app`.
- Blocking, reverting or validating Jira transitions (rejected in discovery).
- Changing the status of an issue by anyone but its assignee, filling the fields a transition needs, and editing other
  fields of an issue from My Tickets (TR11): done in Jira.
- Trackers other than Jira (the factory allows them later); import from Jira with a Project token (MSG47–MSG50).

## Interface Contracts

### Exposed by this module
Paths are added to `frontend/openapi/tsolve-api.yaml` before code (backend rule 8).

| Endpoint | Caller | Auth | Story |
|----------|--------|------|-------|
| `POST /api/v1/jira-app/events/issue-created` | Forge trigger | FIT | 003 |
| `GET /api/v1/jira-app/issues/{issueKey}/panel` | Issue Panel | FIT + principal | 007, 010 |
| `POST /api/v1/jira-app/issues/{issueKey}/suggestions/refresh` | Issue Panel | FIT + principal | 007 |
| `PUT /api/v1/jira-app/issues/{issueKey}/solution-draft` | Solution Form | FIT + principal | 008 |
| `POST /api/v1/jira-app/issues/{issueKey}/solution` | Solution Form (Finish / close) | FIT + principal | 008 |
| `POST /api/v1/jira-app/issues/{issueKey}/suggestion-answer` | Issue Panel (reporter) | FIT + principal | 010 |
| `PUT /api/v1/issue-assist/{issueKey}/resolver` (body `{resolverId}`, 204) | Web, Issue Assist detail (Project Manager) | session | 021 (AC-021.3, AC-021.4) |
| `GET /api/v1/issue-answers/{token}` (200 `{issueKey, summary, answer, confirmable, reasonAllowed}`, records nothing; an unknown token 404 MSG06) | Web answer page `/answer/{token}`, as it opens | none (public; the Workspace from the request's site) | 017 (AC-017.3–017.5) |
| `POST /api/v1/issue-answers/{token}` (no body; 200 `{issueKey, summary, answer, recorded, reasonAllowed, closed}`; an unknown token 404 MSG06) | Web answer page `/answer/{token}`, when the Reporter confirms | none (public; the Workspace from the request's site) | 017 (AC-017.1–017.6) |
| `POST /api/v1/issue-answers/{token}/reason` (body `{text}`, at most 500 characters; 204; only for a used NOT_SOLVED token; a second reason, a SOLVED token or an unknown token 409 / 409 / 404 MSG06) | Web answer page (Not solved) | none (public) | 017 (AC-017.3) |
| `GET /api/v1/my-tickets?includeDone=false&projectId=&statusId=&pageToken=` (`statusId` may repeat; 200 `{linked, nextPageToken, issues: [{key, url, summary, projectId, projectName, priority, status: {name, category}, updatedAt, hasOpenDraft}]}`) | Web, My Tickets | session, Ticket Resolver or Project Manager | 024 (AC-024.1–024.4, AC-024.15, AC-024.20, AC-024.21, AC-024.24) |
| `GET /api/v1/my-tickets/filters` (200 `{projects: [{projectId, key, statuses: [{id, name}]}]}`) | Web, My Tickets, as the screen opens | session, Ticket Resolver or Project Manager | 024 (AC-024.4, AC-024.19) |
| `GET /api/v1/my-tickets/{issueKey}/transitions` (200 `[{id, status: {name, category}, blocked}]`) | Web, My Tickets, as the status list opens | session, the assignee | 024 (AC-024.5, AC-024.7) |
| `POST /api/v1/my-tickets/{issueKey}/transitions` (body `{transitionId}`; 200 `{status: {name, category}, hasOpenDraft}`; 409 MSG_NEW_MT_3, MSG_NEW_MT_4 or MSG_NEW_MT_5; 503 MSG06) | Web, My Tickets | session, the assignee | 024 (AC-024.6–024.12, AC-024.16) |

Java: `TicketTrackerClientFactory.getClient(TrackerType)` → `TicketTrackerClient` (`getIssue`, `getComments`,
`addComment`), implemented by `JiraClient` (used by STORY-007 and STORY-012). KAN-127 adds the following read-only
service and client operations for STORY-013; it does not change those earlier contracts.

| Java interface | Input | Output and rules |
|----------------|-------|------------------|
| `tracker.service.TrackerProjectService.findProject(String projectKey)` | Normalised Jira key from Project; Workspace already bound | `tracker.dto.TrackerProjectLookup(outcome, key, statuses)`; project read first, statuses read next using the returned canonical key. Uses `JiraServiceAccount.current()`, not a Project credential. No database transaction or call back into Project. |
| `tracker.client.TicketTrackerClient.findProject(JiraAccount account, String projectKey)` | Workspace service account and key | `Optional<String>` containing the canonical key from `GET /rest/api/3/project/{key}`, or empty on 404. Same `JiraClient` and status-only client exceptions as STORY-012 for other failures (KAN-127 D56). |
| `tracker.service.TrackerProjectService.listProjects()` | Workspace already bound | `tracker.dto.TrackerProjectList(outcome, projects)` with `projects` a list of `tracker.dto.TrackerProjectRef(key, name, categoryId, categoryName)` (category fields nullable, 08/12); only `FOUND` carries projects (STORY-015). |
| `tracker.client.TicketTrackerClient.searchProjects(JiraAccount account, int startAt)` | Workspace account and page start | `tracker.dto.TrackerProjectPage(projects, isLast)` from `GET /rest/api/3/project/search?orderBy=key&startAt=..&maxResults=50`; same client exceptions as `findProject`. |
| `tracker.client.TicketTrackerClient.projectStatuses(JiraAccount account, String projectKey)` | Same account and canonical key | `List<tracker.dto.TrackerStatus>` from `GET /rest/api/3/project/{key}/statuses`; flattened across issue types in encounter order. Service returns each id once, first occurrence wins. |
| `tracker.service.TrackerProjectService.issueTypes(String projectKey)` | Jira project key; Workspace already bound | `tracker.dto.TrackerIssueTypes(outcome, types)`, `types` a list of `tracker.dto.TrackerIssueType(id, name, subtask, hierarchyLevel)`, empty unless `FOUND` (AC-013.14, AC-013.15) |

`TrackerProjectLookup` has `outcome` = `FOUND`, `NOT_FOUND`, `DENIED` or `UNAVAILABLE`; `key` is the canonical
nonblank Jira key only for `FOUND`, otherwise null; `statuses` is a non-null list, empty for non-FOUND outcomes.
`TrackerStatus(String id, String name, boolean done)` carries only those three fields. Missing category or any
category other than `done` yields `done: false`. A valid empty statuses array is a successful read. The service
returns no raw JSON or client exception. 429 takes precedence over the generic 4xx mapping. Missing account
makes no Jira call; failed project read makes no statuses call; a failed statuses read discards the project result.
Malformed successful responses follow KAN-127 D53. The Project module maps outcomes to HTTP; STORY-013 adds no REST
endpoint or Forge authentication requirement.

Change 2026-12-14 (STORY-011, 017, 018, 019; WP-18):

| Java type | Shape | Used by |
|-----------|-------|---------|
| `tracker.event.IssueClosedEvent` | `(String issueKey, IssueOutcome outcome, UUID bestTicketId)`, published in the closing transaction for `SOLVED_AUTOMATICALLY` (AC-017.1) and `CLOSED_NO_RESPONSE` (AC-018.2), from `movedIntoDone` for an Issue solved but not closed by T-Solve (`SOLVED_AUTOMATICALLY`, AC-017.10), and from `movedIntoDone` for `CLOSED_IN_JIRA` (AC-019.7, event value only, never stored); listeners run after commit and are idempotent, since a T-Solve close is followed by a CLOSED_IN_JIRA event for the same move; `bestTicketId` null when the suggestion had no Ticket and always null for `CLOSED_IN_JIRA` | triage, ticket-repository ("Used N times") |
| `tracker.event.IssueReopenedEvent` | `(String issueKey, boolean wrongSuggestion)`, published after AC-019.2 (AC-019.3), and with `wrongSuggestion = false` for every other move out of Done (AC-019.6, AC-019.8) | triage |
| `triage.service.ReportedIssues` (declared by triage) | `Set<String> issueKeysReportedBy(String email)`, from the stored Reporter email (AC-011.12); the tracker's adapter lives in `vn.tsolve.integration`, because triage already depends on tracker | triage (T7) |
| `tracker.service.IssueStatusChanges` | `void movedOutOfDone(String issueKey, Instant at)` and `void movedIntoDone(String issueKey, Instant at)`, called by `jira-app`'s "issue updated" handling with the Workspace bound | jira-app (AC-019.2, AC-019.6, AC-019.7; an Issue closed in Jira expires its tokens, TR3) |
| `tracker.service.SuggestionSearch` | adds `suggest(UUID projectId, String issueKey, String summary, String description, boolean askedBefore)` (default: the old three-argument method) and `IssueSuggestion` gains `confidence`, `bestTicketId`, `bestTicketScope`, `classification`, `complexReason`, `possibleDuplicate` (triage TP1) | triage implements it |

Change 2026-12-08 (STORY-022): `tracker.service.TrackerIssueHistory.issues(String projectKey, Instant since)` → `List<tracker.dto.TrackerIssueRecord(String key, Instant createdAt, Instant resolvedAt, String statusCategory, Instant statusCategoryChangedAt, String reporterAccountId)>`, read by dashboard-audit.

KAN-474 adds one read for STORY-014: `tracker.service.TrackerIssueService.comments(String issueKey)` → `List<String>`
(plain-text comments, oldest first; empty on any failure), backed by
`tracker.client.TicketTrackerClient.comments(JiraAccount account, String issueKey)` → `List<TrackerComment(String authorAccountId, String text)>`
from `GET /rest/api/3/issue/{issueKey}/comment?orderBy=-created&maxResults=100` (ADF bodies flattened to plain text).

Change 2026-12-27 (STORY-024): `tracker.service.OwnStatusChangeListener.statusChanged(OwnStatusChange)` is declared by
tracker and implemented by `jira-app`, which runs its "issue updated" handling for the move (AC-024.12), because
`jira-app` already depends on tracker. `tracker.service.OwnOpenDrafts.issueKeys(UUID userId)` → `Set<String>` (AC-024.15,
AC-024.16) follows the same way: `ticket`, which holds the Drafts, already depends on tracker.

Decisions for this change: `artifacts/04-plans/project-integration/iteration-1/kan-127-decisions.md`, D22-D6,
D46 and D53. Since KAN-344 (AC-012.9) every `JiraClient` call, these included, uses gateway Bearer authentication
with the service account's scoped token (RESEARCH-003); `JiraAccount` is `(siteUrl, cloudId, apiToken)`.

### Required from other modules
Declared by tracker as service interfaces it calls; the owners implement them (stubs until then).

| Owner | Needed operation |
|-------|------------------|
| `project` | Find the ACTIVE T-Solve Project for a Jira project key, or none (a minimal `project` module is added with this change until its owner extends it) |
| `search` | Compute / store / read suggestions for an issue as a given user |
| `search` (KAN-47) | Suggest for a new issue: from its Project, summary and description, return the sources used and the suggested solution, or no suggestion (STORY-011; a configured stand-in until KAN-47) |
| `worker` (KAN-102) | `TenantJobService.enqueue(handlerType, recordId)` and a `TenantJobHandler` the tracker registers; JobRunr runs it in the Workspace and retries a failed run (STORY-011; in-process when the worker is not enabled) |
| `ticket` | Read the Solution Form state; save draft; submit (incl. empty) |
| `workspace` | The Workspace's Jira service account: site URL, the site's cloud id and the decrypted scoped API token (`JiraServiceAccount.current()`, empty while missing) (STORY-012, AC-012.9) |
| `identity` | Find the T-Solve user (and whether active) for a Jira accountId |
| `project` | The own Projects of a user: public id, name and Jira project key (STORY-024) |
| `common.audit` | An audit action for a status changed on My Tickets (AC-024.11); the Audit Log screen shows it as a new action type |
| `jira-app` | Implements `OwnStatusChangeListener` (AC-024.12) and `OwnOpenDrafts`, from ticket's `SolutionDraftService.findOpenDrafts(creatorId)` (AC-024.15) |
| `triage` | The classification, Confidence and Possible duplicate of a suggestion (triage AC-007.1, AC-007.3); `suggest` takes `askedBefore` (triage AC-007.10, 08/12) |
| `search` | `SolutionRetrieval.nearestJiraTicketsOfProject(projectId, vector, minSimilarity, limit)` (search STORY-016) — the neighbours of STORY-023 |
| `ai` | `EmbeddingClient` — the bge-m3 vector of the Issue's summary and description (STORY-023) |
| `project-integration` | `AutoCloseSettings(projectId)` (on/off, X, Y; stand-in off) and `ProjectResolvers` (Resolvers, Project Managers, default Resolver) (TR4, TR7); `IssueTypeSettings.supports(projectId, type)` (TR13; stand-in: project-integration P19's default) |
| `workspace` | `WorkingHours` of the Workspace (stand-in 08:00–17:00 Mon–Fri Asia/Ho_Chi_Minh) and whether it is Suspended (TR4, TR5); the Working hours between now and a deadline (AC-023.12) |
| `notification` | Tell a person about a hand-over or a failed action (log stand-in until the module exists) |
| discovery | Run each Jira App API request against the tenant database of the FIT's site |

## Definition of Done
- [ ] Every acceptance criterion has a test whose name starts with its AC id
- [ ] `frontend/openapi/tsolve-api.yaml` has every endpoint above before its code
- [ ] Liquibase changeset for `department`, `project`, `suggestion_result` as in `02_tenant.sql` (temporary
      until the team's tenant schema replaces it); none edited after apply
- [ ] `mvn spotless:apply` then `mvn verify` pass
- [ ] Security review of FIT verification done

<!-- ACCEPTANCE CRITERIA: one testable statement per item, id AC-<story>.<n> (never reuse a
     removed id), in EARS form: THE <system> SHALL <response>, optionally led by
     WHEN <trigger>, WHILE <state>, IF <unwanted condition> THEN, or WHERE <feature is included>.
     A story with a WHEN criterion also gets an IF … THEN criterion for its failure path.
     SPEC EDIT RULE: Any edit to this file that changes business logic, requirements, stories, or
     acceptance criteria MUST add a new row to the Changelog table above. Once the user has approved the
     spec, any edit locks the module's code until they approve the new version (`sdd.ts approve <module>`). -->
