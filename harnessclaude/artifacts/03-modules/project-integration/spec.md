---
module: project-integration
date: 2026-12-06
owner: BA
depth: Deep
---

# Spec: project-integration

> **Platform asks (06/12, KAN-518 / KAN-528):** criteria AC-015.9, AC-015.10 and AC-015.11 were added by the platform owner. Plan and implement them; do not drop or reword them without Hiếu's OK.

Covers UC-15 Add Ticket Resolver to Project (Jira KAN-128; numbered UC-17 in the Jira title and the module map before the SRS renumbering), STORY-001..STORY-002, and UC-16 Remove a member from a Project (Jira KAN-129, titled UC-18), STORY-003. Source: SRS v3460 (`_context/Report`): UC-15, UC-16, screen 3.2 Project Detail, GBR-02, GBR-20, MSG04, MSG05, MSG06, MSG08, MSG55. The other stories of this module (KAN-125, KAN-126, KAN-127 Add Project) are added later in Change Mode. Decision (user, 13/11): plan and build KAN-128 alone, before KAN-127.

Covers UC-16 Add a Project only (KAN-127), including reconnecting a Removed Project and the add flow on screen 3.1 Jira Integration. Sources: SRS v3460 in `Sua_31-10`, UC-16, screens 3.1 and 3.2 (the initial settings), GBR-04, GBR-10, GBR-14, GBR-20 and GBR-21; `Report_3_BreakDown/System_Messages.docx.md`; the four Jira acceptance criteria in the KAN-127 brief. Verified context: `artifacts/04-plans/project-integration/iteration-1/kan-127-scout.md`. Decisions: `artifacts/04-plans/project-integration/iteration-1/kan-127-decisions.md`, D19-D37; later decisions supersede the scout where they differ. Deep depth is required by the schema change and shared API contract. This run writes the specs and module definitions only; design, tasks, approval and status changes follow separately.

Issue Assist redesign (WP-07, Jira KAN-506, 06/12/2026): the Admin activates the Jira site's projects; a Project's Project Managers, Resolvers and Department come from Jira; Project Detail gets the settings Issue Assist reads (Assist on/off, confidence threshold, automatic closing, default Resolver, the four Needs update thresholds, review deadline) and this module offers them as the ports `AssistSettings`, `AutoCloseSettings`, `ProjectResolvers` and `NeedsUpdateThresholds`. STORY-001 is reworded, STORY-013 to STORY-022 are new and STORY-002 to STORY-012 are retired (Decisions P1–P15, Retired ids).

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2027-01-01 | new STORY-024; STORY-018, STORY-022; P19 | **The Project Manager chooses which issue types Issue Assist answers (KAN-730).** New decision P19, STORY-024 (AC-024.1 to AC-024.10) and port `IssueTypeSettings` (AC-022.10); AC-018.1, AC-018.2, AC-018.7, AC-022.5 and AC-022.6 name the new setting; new `GET /api/v1/projects/{projectId}/issue-types`; new message `MSG_NEW_PI_15` | T-Solve answered and assigned every new Jira issue, also an Epic or a Task that asks for no help (user decision 01/01) |
| 2026-12-31 | STORY-019, STORY-021 | AC-019.6: the help text of Automatic closing shows the numbers of the two fields instead of X and Y. AC-021.3: three labels are complete without "…" | BUG-820 (KAN-713): placeholder letters and cut labels reached the user. User decision 31/12 |
| 2026-12-27 | STORY-015 | **Project Managers with several Departments (KAN-676).** AC-015.2: without a mapped category the Project gets the only Department all its Project Managers share. AC-015.6 and `MSG_NEW_PI_9` follow | identity ID21, user decision 27/12 |
| 2026-12-27 | new STORY-023; STORY-001; P1, P16–P18 | **Members chosen in T-Solve while no Jira role is mapped (KAN-675).** New STORY-023 (AC-023.1 to AC-023.17): an Admin adds and removes Project Managers and Resolvers on Project Detail, a Project Manager of the Project adds and removes Resolvers. AC-001.1, AC-001.7 and AC-015.6 reworded. Decision P1 now holds only while a Jira project role is mapped. Functional 2, Out of Scope and Interface Contracts follow | Jira's Free plan refuses to change the role members of a team-managed project (checked 27/12), so its Projects could get nobody. User decisions 27/12: one source at a time; both roles |
| 2026-12-08 | STORY-018, STORY-022; P6, P14, P15 | P14: Project Detail shows triage's accuracy by threshold (new AC-018.11, AC-018.12). P15, AC-018.7, AC-018.9: the review deadline counts working days (ticket-review D-R8). AC-018.1 names the environment variables behind the defaults. New AC-022.8, AC-022.9: `AssistSettingsHistory` for dashboard-audit. P6: a Project's Solutions follow its Department. The KAN-128/129 and KAN-127 Requirements headings say "retired, history only". Required from other modules and Proposed shared changes follow (identity, tracker, triage now provide what was proposed) | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A3, A4, A8, B1, B6, B7, D3, N2; fixes F3, F4, F8, F-B). Recommended options taken (user, 08/12: fix them all) |
| 2026-12-06 | STORY-015 | **Platform asks, WP-11 (KAN-518 / KAN-528).** New AC-015.9 to AC-015.11: the projects sync metrics `tsolve_jira_sync_last_success_timestamp_seconds{workspace, sync="projects"}` and `tsolve_jira_sync_last_failure_timestamp_seconds{workspace, sync="projects"}`, read from a stored per-Workspace record of the last Department pass, which AC-015.10 writes; a failed read of one Workspace leaves out only its series. Non-Functional 6, the Persistence contract (new table) and "Required from other modules" (`platform`) follow. Decisions: Q4 = two gauges, Q5 = read from stored data, Q6 = the label `sync` is allowed in platform AC-016.7, Q7 = the "projects sync" is the Department pass of AC-015.1; `TENANT_METRICS_INTERVAL_MINUTES` added to Non-Functional 6 | Platform design "Ports owed by other modules" (WP-11); Hiếu, 2026-12-06 (answers Q4, Q5, Q7) |
| 2026-12-06 | STORY-001, STORY-013..022; retired STORY-002..012 | **Issue Assist redesign, WP-07 (KAN-506).** Decisions P1–P15. Reworded STORY-001 (AC-001.1 to AC-001.7: every Project Manager of the Project or an Admin; members read-only "From Jira"). New STORY-013 (the Jira site's projects for the Admin), STORY-014 (Activate, with an immediate Jira sync), STORY-015 (Department from the Jira category, else the Project Managers' shared Department; "Waiting to complete"), STORY-016 (Deactivate), STORY-017 (My Projects for a Project Manager), STORY-018 to STORY-021 (Settings tab: Issue Assist, threshold, review deadline, automatic closing, default Resolver, Needs update thresholds), STORY-022 (ports `AssistSettings`, `AutoCloseSettings`, `ProjectResolvers`, `NeedsUpdateThresholds`). Retired: STORY-002, 003, 011 (members by hand) and STORY-004 to 010, 012 (the Project Manager's Add projects flow). Requirements, Out of Scope, Interface Contracts and Proposed shared changes follow | Brief stories 18–21, 76, 77; handoff WP-07; identity ID1–ID3, ID14 (WP-09); user decisions 06/12 (P1–P15) |
| 2026-12-01 | STORY-009 | **No Done statuses in Add projects; "Review deadline (days)" (KAN-496).** AC-009.7 drops the "Done statuses" multi-select and renames "Review range" to "Review deadline (days)" with a help text; AC-009.9 renames the "Apply to all" field; AC-009.11 drops the Done statuses check; AC-009.12 sends the test's `doneStatusIds`, or every returned status id when it is empty. The API and the backend do not change | User, 2026-12-01: T-Solve decides Done from Jira's Done status category, so the chosen statuses are not used; "Review range" was unclear (KAN-496) |
| 2026-12-01 | STORY-009, STORY-010, STORY-012 | **Pick several Projects from the Jira site's list (KAN-495).** New STORY-012 (AC-012.1 to AC-012.7): `GET /api/v1/projects/jira-projects` lists the projects the Jira App can see with their link state, without naming another Department. STORY-009 rewritten (AC-009.1 to AC-009.18): a two-step "Add projects" popup (choose projects, then settings per project from today's connection test, Review range can be applied to all) that saves with today's `POST /api/v1/projects` once per project; the typed "Project key" field is removed. AC-010.1 and AC-010.8 cover the four endpoints. STORY-004 to STORY-006 are unchanged | User, 2026-12-01: one request per project, linked rows without the Department name, list only (KAN-495) |
| 2026-11-13 | STORY-001, STORY-002 | Initial spec: UC-15 Add Ticket Resolver to Project | KAN-128; scope "KAN-128 only" chosen by the user on 13/11 |
| 2026-11-13 | STORY-001, STORY-002 | Builder check (before approval): no Project Manager case and MSG54 removed (only the Project Manager opens 3.2), AC-001.7/001.8 renumbered 001.6/001.7; 404 only for Project Manager callers; null full names last; no Department filter on candidates; `q` trimmed; DB time; ids in order sent; popup loads at once; AC-002.16 audit label | Builder check findings 1, 2, 4, 7, 13–17 |
| 2026-11-14 | STORY-001, STORY-003 | Added STORY-003 Remove a member (UC-16, KAN-129): `DELETE …/members/{userId}`, MSG55 confirm, audit `{"removed": [...]}`, tickets kept; AC-001.7 reworded (no Remove button on the Project Manager's row, instead of none at all) | KAN-129; scope "remove the membership only" chosen by the user on 14/11 — the Solution Form's membership check belongs to `jira-app` (KAN-126) |
| 2026-11-12 | STORY-004..010 | Initial spec: UC-16 Add a Project (KAN-127) | KAN-127 |
| 2026-11-12 | STORY-004, 005 | Builder check: AC-004.21 and AC-004.22 for a requested key that differs from Jira's canonical key; AC-005.21 orders the local settings checks before the link check and Jira; the Definition of Done names how changeset 036 is proven (D62) | Builder check |
| 2026-11-12 | STORY-004, 005, 010 | Review of the Codex draft: AC-010.8 no longer puts access before Bean Validation (`@Valid` runs before `@PreAuthorize`); AC-010.3 names a valid body; AC-004.20 and AC-005.16 drop the non-string checks Jackson's scalar coercion does not make (D51, D54 revised) | Framework order and Jackson defaults; the criteria must be testable as written |
| 2026-11-15 | STORY-004..010 | Merged `origin/main` into the KAN-127 branch: this module's KAN-127 stories STORY-001..007 are renumbered STORY-004..010 (AC-00n.m becomes AC-0(n+3).m) after the merged STORY-001..003 of KAN-128/KAN-129; changeset 029 renamed 036 (035 is reserved for PR #215). No criterion changes meaning | Two unmerged specs used the same ids; the unmerged PR renumbers after main |
| 2026-11-15 | STORY-004..010 | KAN-127 design decisions D1..D57 (design.md, kan-127-decisions.md) renumbered D19..D75 (n + 18) after the D1..D18 of KAN-128/KAN-129; references in the KAN-127 spec, design, tasks, session logs, reviews, tracker docs and code comments follow. No criterion changes | Two unmerged designs used the same decision ids; the unmerged PR renumbers after main |
| 2026-11-17 | STORY-008 | AC-008.2 reworded: the Projects table drops the "Project ID" column and starts with a "No." column (the row's position, from 1). New AC-008.11: the Jira project key of a Project whose Project Manager is the signed-in user is a link to 3.2 Project Detail; on other rows it is plain text, because 3.2 answers 403 to anyone else (AC-001.3) | KAN-360: the Project UUID is noise in the table, users open a Project from its key (user, 17/11) |
| 2026-11-18 | STORY-011 (new), STORY-002 | New STORY-011 (KAN-367, AC-011.1 to AC-011.11): the Add member popup gets a "From Jira" tab that lists the people of a chosen role of the Jira project, read with the T-Solve Jira App's token; addable people (linked, Active Ticket Resolvers, not members) can be ticked, the others are greyed with a reason, group actors are named but not expanded. AC-002.10 now describes the "Search" tab. Out of Scope adds removing members who left the Jira role and expanding groups | RESEARCH-007; user decisions of 18/11: role chosen in the popup (not stored), greyed rows with a reason, two tabs, never remove automatically, groups not expanded |

## Decisions (Issue Assist redesign, WP-07, 06/12/2026)

Sources: brief `02-discovery/issue-assist-redesign.md` (stories 18–21, 76, 77; "Automatic closing", "Confidence =
similarity"), handoff WP-07, ADR-0004, ADR-0005, identity decisions ID1–ID19 (WP-09, merged), the "Required from other
modules" tables of triage (`AssistSettings`), tracker (`AutoCloseSettings`, `ProjectResolvers`) and ticket-review
(`NeedsUpdateThresholds`). Every decision below is a user decision of 06/12/2026 (Đặng Tấn Bình, WP-07 grilling).

| Id | Topic | Decision |
|----|-------|----------|
| P1 | Members | WHILE at least one Jira project role is mapped, a Project's Project Managers and Resolvers come from the Jira synchronisation (identity ID2, AC-013.8) and Project Detail shows them read-only, labelled "From Jira". WHILE none is mapped, they are chosen on Project Detail (P16, STORY-023; decision 27/12). The "From Jira" suggestion tab stays retired (STORY-011). |
| P2 | Who opens Project Detail | Every Project Manager of the Project (identity `ProjectRoles`, several per Project, ID3) and every Admin opens it and changes its settings. |
| P3 | How a Project enters T-Solve | The Admin activates a Jira project on Jira Integration (brief story 76). The Project Manager's "Add projects" flow, its connection test and the Department of the caller end (STORY-004 to STORY-010 and STORY-012 retired). |
| P4 | Discovery | The Jira projects are read from Jira through the tracker each time the Admin opens Jira Integration; no job and no stored "discovered" row. |
| P5 | Activate and the synchronisation | Activate saves the Project and asks identity for a synchronisation run at once ("Sync now", identity AC-013.2), so the Project gets its people within the run instead of at the next 15-minute run. |
| P6 | Department of a Project | The Department its Jira project category maps to (identity `ProjectCategoryDepartments`); for a project with no mapped category, the Department every one of its Project Managers belongs to; otherwise none. Decided again after every synchronisation run, never chosen by hand. The Project's Solutions follow it (ticket-repository D54): a new Department's people find them from the next request, and while the Project has none it is "Waiting to complete" (P7) and its Solutions are found by nobody (decision 08/12). |
| P7 | Waiting to complete | An `ACTIVE` Project with no Project Manager or no Department is shown "Waiting to complete" with the reason and what to do in Jira; it is not a stored status. While it waits, Issue Assist is off for it (`AssistSettings` answers off). |
| P8 | Deactivate | The Admin deactivates a Project (status `REMOVED`, Issue Assist off) and activates it again later; its Solutions, members and settings are kept. |
| P9 | Defaults of a new Project | Issue Assist on; no confidence threshold of its own (the Workspace default `SUGGESTION_MIN_SIMILARITY`, 0.70, applies); automatic closing off with X = 8 and Y = 16; no default Resolver; no Needs update thresholds of its own (the environment defaults of ticket-review D-R3 apply); review deadline 3 days. |
| P10 | Confidence threshold | 0.50 to 0.95 in steps of 0.05, or empty for the Workspace default. |
| P11 | Automatic closing | X and Y are whole working hours, X ≥ 2, Y ≥ 1, X + Y ≤ 40. Turning it on checks, by reading the Jira project's statuses through the tracker, that the project has a status in the Done category (brief story 20). |
| P12 | Needs update thresholds | Four optional values; an empty value uses the environment default. Helpful rate 0.00–1.00 (two decimals), minimum ratings 1–100, wrong marks 1–100, window 1–365 days. |
| P13 | Default Resolver | Optional; chosen among the Project's Resolvers. WHEN a synchronisation run leaves it no longer a Resolver, it is cleared and the Project Managers are told — the hand-over part of WP-07; a Project Manager change itself is handed over by identity (STORY-016). |
| P14 | Accuracy per threshold (brief story 22) | Project Detail shows triage's accuracy by threshold (triage STORY-010) beside the confidence threshold (AC-018.11, AC-018.12; decision 08/12). |
| P15 | Review deadline | Editable on the Settings tab (the "Add projects" popup that set it is retired); whole working days of the Workspace's Working hours, at least 1 (ticket-review D-R8, decision 08/12); a change applies to Solutions that enter the review queue afterwards. |
| P16 | One source at a time (27/12) | The members of every Project of a Workspace have one source: Jira WHILE a Jira project role is mapped, T-Solve WHILE none is. Mapping the first role replaces the members chosen in T-Solve at the next run; removing the last mapping keeps the members as they are and makes them editable. |
| P17 | Who chooses (27/12) | An Admin adds and removes Project Managers and Resolvers; a Project Manager of the Project adds and removes only its Resolvers. |
| P18 | Who can be chosen (27/12) | Any Active Account that is not yet a member. A Resolver must also have a linked Jira account, because T-Solve assigns the Issue in Jira. The Workspace Roles Project Manager and Resolver follow the membership at once (identity ID4). |
| P19 | Supported issue types (01/01, KAN-730) | Issue Assist handles only the Issues whose Jira issue type the Project supports. WHILE nobody has chosen, the **default** applies: every type at Jira's standard level, so not Epic (or any higher level) and not Sub-task. A Project Manager or an Admin replaces the default with a list of types, which may include an Epic or a Sub-task type. The list holds Jira's type ids, so renaming a type changes nothing. A type added in Jira afterwards is supported under the default when it is at the standard level, and is not supported under a chosen list until someone adds it. |

## Requirements

### Functional — Issue Assist redesign (WP-07, KAN-506; STORY-001, STORY-013..022)
The blocks below for KAN-128/129 and KAN-127 describe stories retired on 06/12 (Retired ids); they are kept for
history until their code is removed.

1. The Admin sees every project of the Workspace's Jira site with its state in T-Solve and activates or deactivates it (P3, P4, P8).
2. A Project's Project Managers and Resolvers come from the Jira synchronisation, or are chosen on Project Detail while no Jira project role is mapped (P1, P16–P18); its Department comes from its Jira category or its Project Managers and is never set by hand (P6).
3. A Project with no Project Manager or no Department waits, with the reason and the fix in Jira, and Issue Assist is off for it (P7).
4. A Project Manager of the Project, or an Admin, sets on Project Detail: Issue Assist on or off, the confidence threshold, automatic closing (on or off, X, Y), the default Resolver, the supported issue types, the four Needs update thresholds and the review deadline (P2, P9–P15, P19).
5. The other modules read these settings only through the ports `AssistSettings`, `AutoCloseSettings`, `IssueTypeSettings`, `ProjectResolvers` and `NeedsUpdateThresholds` (STORY-022).
6. Every change of a Project's state, Department or settings is recorded in the Audit Log.

### Non-Functional — Issue Assist redesign (WP-07)
1. Every read and write uses only the bound Workspace's database and that Workspace's Jira App token; no request supplies a Workspace.
2. No Jira call runs inside a database transaction; a Jira failure changes no stored data.
3. A settings Save is all-or-nothing: either every changed field and its audit entry are stored, or nothing is.
4. The five ports only read; they never call Jira, so Issue Assist does not slow down or fail when Jira is unreachable.
5. Logs and responses contain no Jira App token and no Jira response body.
6. The projects sync metrics (AC-015.9) use only the label `workspace` (the site name, from `TenantMetrics.workspaceTag()`) and `sync`; never an email, an Account id or another UUID; they are refreshed every `TENANT_METRICS_INTERVAL_MINUTES` minutes (default 15, defined in the identity spec and the platform spec); publishing them changes no stored data (platform WP-11).

### Functional — KAN-128/129 (STORY-001..003) — retired 06/12, history only (P1, P3)
1. Only the Project Manager of a Project opens its Project Detail (screen 3.2) and manages its members (GBR-20).
2. Project Detail shows a read-only header and the Members tab: Full name, Email, Role, Added on of every member. The Project Manager is always a member.
3. The Project Manager adds one or more Active Ticket Resolver accounts that are not yet members, found by name or email. They become members with role `MEMBER` in `project_membership`.
4. A new member sees the tickets of the Project's Department. The existing scope check (`ScopeAccessRepository`, KAN-118) already derives this from `project_membership`; this module adds no visibility code.
5. Each add is recorded in the audit log.

### Non-Functional — KAN-128/129 (STORY-001..003) — retired 06/12, history only (P1, P3)
1. The membership rows and the audit entry are written in one database transaction; an add is all-or-nothing.
2. A Project's members live only in the Workspace's tenant database. The Workspace and the caller never come from request content.
3. Two adds sent at the same moment for the same person cannot create two rows (primary key `(user_id, project_id)`).

### Interim limits — KAN-128/129 (STORY-001..003) — retired 06/12, history only (P1, P3)
These are known limits of the code this story builds on. They are not defects of this story.

1. There is no Projects table on Jira Integration (3.1) until KAN-127. Project Detail is reached by its path `/jira-integration/projects/{projectId}`; Projects come from seed data or test fixtures.
2. The web app does not send the CSRF header yet, so a browser POST to the real backend gets 403 (workspace decision D17). This story is verified with MSW and backend tests.
3. The Settings tab of 3.2 (field mapping, Done statuses, review range, Escalation handler) belongs to KAN-127 and is not shown.

### Functional — KAN-127 (STORY-004..010) — retired 06/12, history only (P1, P3)
1. A Project Manager tests a Jira project key using the Workspace's service account, without entering a token (GBR-14).
2. A Project belongs to the caller's own Active Department; adding it makes the caller its Project Manager and a member (GBR-20).
3. The initial Done statuses are the Jira project's Done-category statuses; the Project Manager can choose one or more of any of its statuses. The review range is a whole number of calendar days, at least 1, initially 3 (GBR-04, GBR-10).
4. A Jira project key belongs to one Project across all Departments and statuses in the Workspace. Re-adding an eligible Removed Project reconnects that same Project (GBR-14, GBR-21).
5. Every successful add or reconnect records one audit entry; failure records no change.
6. Screen 3.1 shows the caller's Department and its Projects and opens the Add project popup. Admin keeps the existing placeholder (D48).

### Non-Functional — KAN-127 (STORY-004..010) — retired 06/12, history only (P1, P3)
1. Both Jira reads finish before and outside the write transaction; no outbound call executes with an active database transaction (`backend/AGENTS.md` section 4; AC-005.18).
2. Project, membership and audit changes commit in exactly one transaction, including reconnect; a failed membership or audit write rolls them all back (AC-005.9, AC-005.10, AC-006.9).
3. Logs and responses contain neither the service-account email/token nor a Jira response body, on success and on every error path (tracker Non-Functional 9; AC-004.17).
4. Every Project read and write uses only the bound Workspace's database. No request property, query parameter or body supplies a Workspace or Department to act in (AC-010.6, AC-010.7).
5. Simultaneous Saves cannot create a second row for one Jira key or a second Project Manager membership for one Project (AC-005.11, AC-006.8).

### Interim limits — KAN-127 (STORY-004..010) — retired 06/12, history only (P1, P3)
These are known limits of the current dependencies, not defects of this story.

1. Until KAN-275, only `identity-mock` binds the Workspace for these requests; real sign-in alone cannot complete this flow. Missing binding returns 500 MSG06.
2. The browser client has no CSRF header (KAN-120 D17); a browser POST to the real backend can return 403 until that separate shared-client quick change. This story uses backend tests and MSW for browser verification.
3. The shipped app has one datasource until the tenant layer lands. Workspace isolation is verified using the existing test router and two tenant databases.
4. `JiraServiceAccount.current()` is the configured environment stand-in, using Basic authentication through `JiraClient`. A real scoped service-account token fails with Basic authentication; gateway Bearer support belongs to KAN-125/KAN-119 (D23, RESEARCH-003).
5. Removed Projects are available through seed data and fixtures only; there is no Remove story yet. Use a Removed Project of the caller's Department for reconnect fixtures, such as `OLD`, rather than the scout's inconsistent cross-Department demo membership.
6. The stale MSG48 catalog text is corrected by a separate quick change with FE Lead review before the screen task (D47). The required text in this spec comes from the SRS.

## User Stories

### STORY-001: View a Project and its members
- As a Project Manager of a Project, or an Admin, I want to see the Project and who works on it, so that I know its state and who Issue Assist hands Issues to.
- Acceptance:
  - AC-001.1: WHEN a Project Manager of the Project or an Admin requests `GET /api/v1/projects/{projectId}`, THE backend SHALL answer 200 with the Project id, Jira project key, Jira project name, Department name (or null), the full names of its Project Managers, the status (`ACTIVE` or `REMOVED`), its state (STORY-015), and `membersSource`: `JIRA` WHILE a Jira project role is mapped, else `T_SOLVE` (P16).
  - AC-001.2: WHEN a Project Manager of the Project or an Admin requests `GET /api/v1/projects/{projectId}/members`, THE backend SHALL answer 200 with every member of the Project — user id, full name, email, role in the Project (`PROJECT_MANAGER` or `MEMBER`) and date added — the Project Managers first, then the other members, each group by full name, ascending, ignoring letter case, members without a full name last.
  - AC-001.3: IF the caller is neither a Project Manager of the Project (identity `ProjectRoles.isProjectManager`) nor an Active Admin, THEN THE backend SHALL answer 403 to every `/api/v1/projects/{projectId}…` endpoint of this spec and return no Project data.
  - AC-001.4: IF a caller with the `PROJECT_MANAGER` or `ADMIN` role gives a `projectId` no Project has, THEN THE backend SHALL answer 404 to every `/api/v1/projects/{projectId}…` endpoint of this spec.
  - AC-001.5: WHEN a Project Manager of the Project or an Admin opens Project Detail, THE web app SHALL show the header (Jira project key and name, Department, Project Managers, state) and two tabs, Members (Full name, Email, Role, Added on, with "Added on" as a date in the app time zone) and Settings (STORY-018).
  - AC-001.6: IF the backend answers 403, THEN THE web app SHALL show MSG08 in place of the screen; IF it answers 404, THEN THE web app SHALL show MSG04; IF it fails otherwise, THEN THE web app SHALL show MSG06.
  - AC-001.7: WHILE `membersSource` is `JIRA`, THE Members tab SHALL be read-only and labelled "From Jira": no Add member button and no Remove button (P1). THE Members tab SHALL show no member suggestions from Jira roles.

### STORY-013: The Jira site's projects for the Admin (brief story 76)
- As an Admin, I want every project of our Jira site listed with its state in T-Solve, so that I know which ones to activate without typing keys.
- Acceptance:
  - AC-013.1: WHEN a signed-in Admin requests `GET /api/v1/projects/site`, THE backend SHALL read the projects through `TrackerProjectService.listProjects()` with the Workspace's Jira App token and answer 200 with one row per Jira project — Jira project key, name, Jira category name (or null) — ordered by key with `COLLATE "C"` ordering.
  - AC-013.2: THE backend SHALL give each row a `state`: `NOT_IN_TSOLVE` when no Project of the Workspace holds its key, `REMOVED` for a `REMOVED` Project, and for an `ACTIVE` Project `ACTIVE` or `WAITING_TO_COMPLETE` (STORY-015); a row with a Project SHALL also carry the Project id, Department name (or null) and the full names of its Project Managers.
  - AC-013.3: WHEN an `ACTIVE` Project holds a key that is no longer among Jira's projects, THE backend SHALL still list it, with name and category null and the mark `NOT_IN_JIRA`.
  - AC-013.4: IF the tracker answers `DENIED` or `UNAVAILABLE`, THEN THE backend SHALL answer 503 MSG06 with no partial list and change nothing.
  - AC-013.5: IF the caller is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller is not an Active Admin, THEN 403 MSG08; in both cases it SHALL make no Jira call.
  - AC-013.6: THE request SHALL write no Project, membership, audit entry or other stored data.
  - AC-013.7: WHEN an Admin opens Jira Integration (`/jira-integration`), THE web app SHALL show the rows of AC-013.1 in a table with the columns "Key", "Name", "Category", "Department", "Project Managers", "State" and "Action", where "State" reads "Not in T-Solve", "Active", "Waiting to complete" (with its reason, AC-015.6), "Removed" or "Not in Jira", and "Action" holds "Activate" for `NOT_IN_TSOLVE` and `REMOVED` rows and "Deactivate" for `ACTIVE` and `WAITING_TO_COMPLETE` rows.
  - AC-013.8: IF the list cannot be loaded, THEN THE web app SHALL show MSG06 and a "Try again" action that sends the request again; IF the list is empty, THEN it SHALL show MSG04.
  - AC-013.9: THE key of a row with a Project SHALL be a link to its Project Detail (`/jira-integration/projects/{projectId}`).

### STORY-014: Activate a Jira project (brief story 76)
- As an Admin, I want to activate a Jira project with one click, so that Issue Assist starts on it once Jira gives it its people.
- Acceptance:
  - AC-014.1: WHEN a signed-in Admin sends `POST /api/v1/projects/activations` with a `jiraProjectKey` of the Jira site that no Project of the Workspace holds, THE backend SHALL read the project again through `TrackerProjectService.findProject`, insert one `ACTIVE` Project with Jira's canonical key, no Department, no membership row and the default settings of P9, and answer 201 with the row of AC-013.2.
  - AC-014.2: WHEN the key belongs to a `REMOVED` Project, THE backend SHALL set that Project `ACTIVE` again, keeping its id, Solutions, membership rows and settings, and answer 200 with the row of AC-013.2.
  - AC-014.3: WHEN a Project is activated, THE backend SHALL record one `TRACKER_CONFIGURATION_CHANGE` audit entry (target the Project; details `{operation: "ACTIVATE", jiraProjectKey}`) in the same transaction as the Project row.
  - AC-014.4: WHEN the activation has committed, THE backend SHALL ask identity for a synchronisation run of the Workspace (`JiraSync.requestRun()`, identity AC-013.2: no second run while one is queued or running) and SHALL decide the Project's Department after that run (STORY-015).
  - AC-014.5: IF asking for the run fails, THEN THE backend SHALL keep the activation, log the failure with the Project id only, and leave the Project to the next scheduled run.
  - AC-014.6: IF the key is missing, blank or longer than 20 characters, THEN THE backend SHALL answer 400 MSG01 or MSG02 on `jiraProjectKey` and change nothing; IF Jira answers `NOT_FOUND` or `DENIED`, THEN 409 MSG48; IF it answers `UNAVAILABLE`, THEN 503 MSG06; IF an `ACTIVE` Project already holds the key, THEN 409 `MSG_NEW_PI_7`; in each case it SHALL change nothing.
  - AC-014.7: IF two activations of one key compete, THEN THE backend SHALL commit one, answer it 201 or 200, and answer the other 409 `MSG_NEW_PI_7`.
  - AC-014.8: THE backend SHALL make every Jira call before and outside the write transaction.
  - AC-014.9: IF the caller is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller is not an Active Admin, THEN 403 MSG08; in both cases it SHALL make no Jira call and change nothing.
  - AC-014.10: WHEN the Admin clicks "Activate" and the backend answers 201 or 200, THE web app SHALL show MSG05, show the row as "Reading people from Jira…" and reload the list when the synchronisation run has ended (identity AC-013.19) or after 60 seconds, whichever comes first.
  - AC-014.11: IF the activation fails, THEN THE web app SHALL show the message of the returned code and keep the row unchanged.

### STORY-015: A Project's Department and state after each synchronisation
- As an Admin, I want each Project to take its Department and its people from Jira by itself, and to see what is missing when it cannot, so that I never assign them by hand.
- Acceptance:
  - AC-015.1: WHEN identity publishes `JiraSyncFinished` for a committed run, THE backend SHALL read the Jira projects and their category ids through `TrackerProjectService.listProjects()` and decide the Department of every `ACTIVE` Project of the Workspace as in AC-015.2.
  - AC-015.2: THE Department of a Project SHALL be the Active Department its Jira category maps to (`ProjectCategoryDepartments.departmentOf`); IF its category is not mapped or it has none, THEN THE Department SHALL be the only Active Department that all its Project Managers share; IF it has no Project Manager, one of them has no Department, or they share none or more than one, THEN THE Project SHALL have no Department.
  - AC-015.3: WHEN the decided Department differs from the stored one, THE backend SHALL store it and record one `TRACKER_CONFIGURATION_CHANGE` audit entry with the actor "Jira sync" and the Department before and after; WHEN it is the same, THE backend SHALL change nothing.
  - AC-015.4: IF the tracker answers `DENIED` or `UNAVAILABLE` in AC-015.1, THEN THE backend SHALL keep every stored Department, log the failure with the Workspace id only, and decide again after the next run.
  - AC-015.5: THE state of an `ACTIVE` Project SHALL be `ACTIVE` WHILE it has at least one Project Manager (identity AC-015.2) and a Department, and `WAITING_TO_COMPLETE` otherwise; it SHALL be computed when read and never stored.
  - AC-015.6: WHILE a Project is `WAITING_TO_COMPLETE`, THE backend SHALL return one reason with it — `NO_PROJECT_MANAGER`, `PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS` (at least two different Departments among them and not exactly one shared by all; with each Project Manager's full name and Departments) or `PROJECT_MANAGER_WITHOUT_DEPARTMENT` (with that person's full name) — checked in that order, and THE web app SHALL show it as `MSG_NEW_PI_8` (`MSG_NEW_PI_11` WHILE `membersSource` is `T_SOLVE`), `MSG_NEW_PI_9` or `MSG_NEW_PI_10`.
  - AC-015.7: WHILE a Project is `WAITING_TO_COMPLETE` or `REMOVED`, THE port `AssistSettings` SHALL answer Assist off for it (STORY-022).
  - AC-015.8: THE listener of AC-015.1 SHALL read and write only the database of the run's Workspace.
  - AC-015.9: THE backend SHALL publish for every Workspace the gauges `tsolve_jira_sync_last_success_timestamp_seconds{workspace, sync="projects"}` (end time of the last pass of AC-015.1 that decided every Department, Unix seconds) and `tsolve_jira_sync_last_failure_timestamp_seconds{workspace, sync="projects"}` (end time of the last pass that ended as AC-015.4), read from the stored record of AC-015.10 and refreshed every `TENANT_METRICS_INTERVAL_MINUTES` (default 15); a Workspace with no pass of that result SHALL have no such series, and no label other than `workspace` and `sync` SHALL be used (platform AC-016.7) (platform WP-11)
  - AC-015.10: WHEN a pass of AC-015.1 ends, THE backend SHALL store its end time and its result (decided every Department, or ended as AC-015.4) in the database of its Workspace, replacing that result's previous time (platform WP-11)
  - AC-015.11: IF reading one Workspace's stored pass fails, THEN THE backend SHALL leave out only that Workspace's series and log the site name and the gauge name, with no email or Account id (platform WP-11)

### STORY-016: Deactivate a Project
- As an Admin, I want to deactivate a Project and activate it again later, so that T-Solve stops answering its Issues without losing its knowledge.
- Acceptance:
  - AC-016.1: WHEN a signed-in Admin sends `POST /api/v1/projects/{projectId}/deactivation` for an `ACTIVE` Project, THE backend SHALL set it `REMOVED`, keep its Solutions, membership rows and settings, record one `TRACKER_CONFIGURATION_CHANGE` audit entry (details `{operation: "DEACTIVATE", jiraProjectKey}`) in the same transaction, and answer 200 with the row of AC-013.2.
  - AC-016.2: IF the Project is already `REMOVED`, THEN THE backend SHALL answer 409 MSG06 and change nothing; IF no Project has the id, THEN 404 MSG04; IF the caller is not an Active Admin, THEN 403 MSG08.
  - AC-016.3: WHEN the Admin clicks "Deactivate", THE web app SHALL ask for confirmation with `MSG_NEW_PI_6` (`project_key` the Jira project key) and send no request yet; WHEN the Admin cancels, it SHALL send nothing and change nothing.
  - AC-016.4: WHEN the Admin confirms and the backend answers 200, THE web app SHALL show MSG05 and the row as "Removed"; IF it fails, THEN THE web app SHALL show the message of the returned code and keep the row unchanged.

### STORY-017: My Projects for a Project Manager
- As a Project Manager, I want to see the Projects I manage and open their Project Detail, so that I set Issue Assist for my team.
- Acceptance:
  - AC-017.1: WHEN a signed-in caller with the `PROJECT_MANAGER` role requests `GET /api/v1/projects`, THE backend SHALL answer 200 with every Project of which the caller is a Project Manager (identity `ProjectRoles`) — Project id, Jira project key, Department name (or null), the full names of its Project Managers, the number of its Resolvers, status and state — ordered by key, without a Jira call.
  - AC-017.2: IF the caller is not signed in, THEN THE backend SHALL answer 401 MSG07; IF the caller has no `PROJECT_MANAGER` role, THEN 403 MSG08.
  - AC-017.3: WHEN a Project Manager who is not an Admin opens Jira Integration, THE web app SHALL show the rows of AC-017.1 in a table with the columns "No.", "Jira project key" (a link to its Project Detail), "Department", "Project Managers", "Resolvers" and "State"; IF the list is empty, THEN it SHALL show MSG04; IF it fails, THEN MSG06 with a "Try again" action.
  - AC-017.4: WHEN a user is both an Admin and a Project Manager, THE web app SHALL show the Admin table of AC-013.7.

### STORY-018: Issue Assist and review deadline on the Settings tab (brief stories 18, 21)
- As a Project Manager, I want to turn Issue Assist on or off, set the confidence threshold and the review deadline of my Project, so that each team chooses its level of automation and its review pace.
- Acceptance:
  - AC-018.1: WHEN a Project Manager of the Project or an Admin requests `GET /api/v1/projects/{projectId}/settings`, THE backend SHALL answer 200 with `assistEnabled`, `confidenceThreshold` (or null), `autoClose {enabled, reminderHours, closeHours}`, `defaultResolverId` (or null), `needsUpdate {helpfulRate, minRatings, wrongMarks, wrongDays}` (each or null), `issueTypeIds` (or null WHILE the default of P19 applies), `reviewRange`, and the Workspace defaults that apply to a null value: `confidenceThreshold` from `SUGGESTION_MIN_SIMILARITY` and the four Needs update values from `REVIEW_NEEDS_UPDATE_HELPFUL_RATE`, `REVIEW_NEEDS_UPDATE_MIN_RATINGS`, `REVIEW_NEEDS_UPDATE_WRONG_MARKS` and `REVIEW_NEEDS_UPDATE_WRONG_DAYS`, read with the defaults triage AC-005.11 and ticket-review AC-017.5 use.
  - AC-018.2: WHEN a Project Manager of the Project or an Admin sends `PUT /api/v1/projects/{projectId}/settings` with the full settings of AC-018.1 that pass AC-018.3 to AC-018.5, AC-019.2, AC-019.3, AC-020.2, AC-021.2, AC-024.4 and AC-024.5, THE backend SHALL store them in one transaction with one `TRACKER_CONFIGURATION_CHANGE` audit entry (details: the changed fields before and after) and answer 200 with the stored settings; a `PUT` that changes nothing SHALL record no audit entry.
  - AC-018.3: IF `confidenceThreshold` is not null and is not one of 0.50, 0.55 … 0.95, THEN THE backend SHALL answer 400 `MSG_NEW_PI_1` on `confidenceThreshold` and store nothing.
  - AC-018.4: IF `reviewRange` is missing or null, THEN THE backend SHALL answer 400 MSG01 on `reviewRange`; IF it is not a whole number from 1 to 2,147,483,647, THEN 400 MSG44; in both cases it SHALL store nothing.
  - AC-018.5: IF `assistEnabled` is missing or not a boolean, or the body cannot be read, THEN THE backend SHALL answer 400 MSG06 and store nothing.
  - AC-018.6: WHILE a Project is `REMOVED`, THE backend SHALL answer 409 MSG06 to `PUT …/settings` and store nothing; THE web app SHALL show its settings read-only.
  - AC-018.7: WHEN the Settings tab opens, THE web app SHALL show "Issue Assist" (on/off), "Issue types" (STORY-024), "Confidence threshold" (a list of 0.50 to 0.95 in steps of 0.05, and "Workspace default (`{value}`)"), "Automatic closing" (STORY-019), "Default Resolver" (STORY-020), "Needs update" (STORY-021) and "Review deadline (working days)" with the help text "Working days the Project Manager has to review a Solution before it expires.", and a Save button.
  - AC-018.8: WHEN Save is answered 200, THE web app SHALL show MSG05 and the stored settings; IF it fails, THEN THE web app SHALL keep the unsaved values and show each field error below its field and any other error as its message.
  - AC-018.9: WHEN `reviewRange` changes, THE new value SHALL apply only to Solutions that enter the review queue afterwards (ticket-review AC-007.4 recalculates on send-back); it counts working days (ticket-review D-R8).
  - AC-018.10: IF the caller is neither a Project Manager of the Project nor an Active Admin, THEN THE backend SHALL answer 403 MSG08 to `GET` and `PUT …/settings` (AC-001.3).
  - AC-018.11: WHEN the Settings tab loads for a Project Manager of the Project, THE web app SHALL call `GET /api/v1/projects/{projectId}/suggestion-accuracy` (triage AC-010.1) and show, beside the confidence threshold, for each threshold the number of answered issues and the share answered Solved, or "Not enough data" WHILE triage answers `enoughData` false (P14).
  - AC-018.12: IF that call fails, THEN THE web app SHALL show MSG06 in place of the accuracy table and keep the rest of the tab usable; an Admin who is not a Project Manager of the Project SHALL see no table (triage AC-010.3).

### STORY-019: Automatic closing on the Settings tab (brief stories 19, 20)
- As a Project Manager, I want to turn automatic closing on or off and set when the reminder and the closing happen, with a check that the Jira project can be closed, so that closing never fails silently.
- Acceptance:
  - AC-019.1: THE settings SHALL hold automatic closing as `enabled` (default false), `reminderHours` X (default 8) and `closeHours` Y (default 16), in working hours.
  - AC-019.2: IF `reminderHours` or `closeHours` is not a whole number, X is below 2, Y is below 1, or X + Y is above 40, THEN THE backend SHALL answer 400 `MSG_NEW_PI_2` on the field and store nothing.
  - AC-019.3: WHEN a `PUT` changes `autoClose.enabled` from false to true, THE backend SHALL read the Jira project's statuses through `TrackerProjectService.findProject` before the write transaction; IF no status has `done` true, THEN THE backend SHALL answer 409 `MSG_NEW_PI_5` with `project_key` and store nothing.
  - AC-019.4: IF that read answers `NOT_FOUND`, `DENIED` or `UNAVAILABLE`, THEN THE backend SHALL answer 503 MSG06 and store nothing.
  - AC-019.5: WHEN a `PUT` keeps `autoClose.enabled` true or sets it false, THE backend SHALL make no Jira call.
  - AC-019.6: THE Settings tab SHALL show "Automatic closing" (on/off, off by default), "Reminder after (working hours)" and "Close after the reminder (working hours)", with the help text "T-Solve reminds the Reporter after `{reminderHours}` working hours and closes the Issue `{closeHours}` working hours later if nobody answers.", filled with the values now in the two fields; WHILE either field is empty, THE help text SHALL be "T-Solve reminds the Reporter, then closes the Issue if nobody answers."

### STORY-020: Default Resolver on the Settings tab (tracker TR7)
- As a Project Manager, I want to choose the Resolver who gets an Issue that has no assignee, so that a handed-over Issue always reaches someone.
- Acceptance:
  - AC-020.1: THE Settings tab SHALL offer "Default Resolver" as a list of the Project's Resolvers (identity `ProjectRoles.resolvers`, by full name) and "None".
  - AC-020.2: IF `defaultResolverId` is not null and is not a Resolver of the Project, THEN THE backend SHALL answer 400 `MSG_NEW_PI_4` on `defaultResolverId` and store nothing.
  - AC-020.3: WHEN identity publishes `JiraSyncFinished` and the stored default Resolver of a Project is no longer one of its Resolvers, THE backend SHALL clear it, record one `TRACKER_CONFIGURATION_CHANGE` audit entry with the actor "Jira sync", and call `NotificationService.notify` with type `DEFAULT_RESOLVER_CLEARED` for every Project Manager of the Project, with the event key `<run id>:<project id>`.
  - AC-020.4: IF `notify` throws, THEN THE backend SHALL keep the cleared value and log the failure with the Project id only.
  - AC-020.5: WHILE the stored default Resolver is not a Resolver of the Project (before the listener of AC-020.3 has run), THE port `ProjectResolvers` SHALL answer no default Resolver.

### STORY-021: Needs update thresholds on the Settings tab (ticket-review D-R3)
- As a Project Manager, I want to set when a Solution of my Project moves to Needs update, so that the rule fits how often my team rates and marks Solutions.
- Acceptance:
  - AC-021.1: THE settings SHALL hold four optional values — helpful-rate threshold, minimum number of ratings, wrong-mark threshold and window in days — each null by default, a null value using the environment default of ticket-review AC-017.5.
  - AC-021.2: IF the helpful rate is not null and is not a number from 0.00 to 1.00 with at most two decimals, or the minimum ratings or wrong marks is not null and not a whole number from 1 to 100, or the window is not null and not a whole number from 1 to 365, THEN THE backend SHALL answer 400 `MSG_NEW_PI_3` on that field (`field_name`, `min`, `max`) and store nothing.
  - AC-021.3: THE Settings tab SHALL show the four values under "Needs update" as "Helpful rate below", "Minimum number of ratings", "Wrong marks from different Resolvers" and "Wrong marks counted within (days)", each empty field showing the environment default as its placeholder.
  - AC-021.4: WHEN a value is saved, THE new value SHALL apply to the next rating or wrong mark that ticket-review checks (AC-017.1, AC-017.2); signals already counted SHALL not be recounted.

### STORY-022: Project settings for other modules
- As a developer of `triage`, `tracker` or `ticket-review`, I want one port per setting that answers from stored data, so that Issue Assist reads each Project's settings without knowing this module's tables.
- Acceptance:
  - AC-022.1: THE module SHALL offer the Spring bean `AssistSettings` with `AssistSetting of(UUID projectId)` → `(boolean enabled, Optional<BigDecimal> threshold)`, answering `enabled` true only WHILE the Project is `ACTIVE` (state `ACTIVE`, AC-015.5) and its switch is on, and its stored threshold or empty.
  - AC-022.2: THE module SHALL offer the Spring bean `AutoCloseSettings` with `AutoClose of(UUID projectId)` → `(boolean enabled, int reminderHours, int closeHours)`, answering `enabled` true only WHILE the Project is `ACTIVE` (state `ACTIVE`) and automatic closing is on.
  - AC-022.3: THE module SHALL offer the Spring bean `ProjectResolvers` with `Set<UUID> resolvers(UUID projectId)` and `Set<UUID> projectManagers(UUID projectId)` (identity `ProjectRoles`, unchanged) and `Optional<UUID> defaultResolver(UUID projectId)` (the stored one WHILE it is a Resolver of the Project, AC-020.5).
  - AC-022.4: THE module SHALL offer the Spring bean `NeedsUpdateThresholds` with `ProjectThresholds of(UUID projectId)` → `(Optional<BigDecimal> helpfulRate, Optional<Integer> minRatings, Optional<Integer> wrongMarks, Optional<Integer> wrongDays)`, the shape ticket-review's design names, each empty when not set.
  - AC-022.5: IF the Project id is null or names no Project of the bound Workspace, THEN `AssistSettings` and `AutoCloseSettings` SHALL answer off, `IssueTypeSettings` the default of P19, `ProjectResolvers` empty sets and no default, and `NeedsUpdateThresholds` all empty, without throwing; IF no Workspace is bound, THEN they SHALL throw the exception `TenantScope` throws.
  - AC-022.6: THE five ports SHALL only read stored data: no Jira call, no write, no audit entry; IF the database read fails, THEN they SHALL throw, so the caller's job retries (triage AC-006.5).
  - AC-022.7: WHEN this module provides a port, THE consumer's stand-in for it (triage AC-006.2, tracker "Required from other modules", ticket-review AC-017.8) SHALL no longer be the bean in use.
  - AC-022.8: THE module SHALL offer the Spring bean `AssistSettingsHistory` with `Optional<Instant> firstEnabledAt(UUID projectId)` and `List<ThresholdChange> thresholdChanges(UUID projectId, Instant from, Instant to)`, `ThresholdChange(Instant at, BigDecimal oldValue, BigDecimal newValue)` (null = Workspace default), oldest first (dashboard-audit AC-006.6, AC-006.8).
  - AC-022.9: WHEN an activation (AC-014.1, AC-014.2) or a `PUT …/settings` (AC-018.2) commits a change of `assistEnabled` from off to on for the first time, or of `confidenceThreshold`, THE backend SHALL store the time, and for a threshold the old and new value, in the same transaction; a Project already `ACTIVE` with Issue Assist on when this change is deployed SHALL get the time of that database change as `firstEnabledAt`, so its MTTR baseline starts there.
  - AC-022.10: THE module SHALL offer the Spring bean `IssueTypeSettings` with `boolean supports(UUID projectId, IssueTypeRef type)`, `IssueTypeRef(String id, boolean subtask, Integer hierarchyLevel)`: WHILE the Project has a chosen list, true only when `id` is in it; otherwise true only when `subtask` is false and `hierarchyLevel` is 0 or absent (P19).

### STORY-023: Choose a Project's members in T-Solve (KAN-675)
- As an Admin or a Project Manager of a company whose Jira roles cannot be mapped, I want to choose who manages and
  who resolves a Project in T-Solve, so that Issues reach a Resolver without a paid Jira plan.
- Sources: decisions P1, P16, P17, P18 (user, 27/12/2026); the retired STORY-002 and STORY-003 (KAN-128, KAN-129).
- Acceptance:
  - AC-023.1: WHEN a Project Manager of the Project or an Admin requests `GET /api/v1/projects/{projectId}/member-candidates?role={role}&q={text}`, THE backend SHALL answer 200 with at most 20 Accounts — user id, full name, email — that are Active and not members of the Project and whose full name or email contains `q` (trimmed) literally, ignoring letter case, by full name ascending ignoring letter case, Accounts without a full name last; WHERE `q` is missing or blank, THE backend SHALL apply no text filter.
  - AC-023.2: WHERE `role` is `MEMBER`, THE backend SHALL list only Accounts with a linked Jira account.
  - AC-023.3: IF `role` is missing or neither `PROJECT_MANAGER` nor `MEMBER`, or `q` is longer than 100 characters after trimming, THEN THE backend SHALL answer 400 and return no candidate.
  - AC-023.4: WHEN a permitted caller posts `POST /api/v1/projects/{projectId}/members` with `{"role": …, "userIds": […]}` of 1 to 50 distinct ids that are all candidates for that role, THE backend SHALL add each as a member with that role and the database time, give each the Workspace Role of AC-023.9, and answer 201 with the member list of AC-001.2.
  - AC-023.5: IF `role` is missing or unknown, or `userIds` is missing, empty, longer than 50 or contains a duplicate or a null, THEN THE backend SHALL answer 400 and add nobody.
  - AC-023.6: IF any id is not a candidate for the role (AC-023.1, AC-023.2), THEN THE backend SHALL answer 409 MSG06, add nobody and record no audit entry.
  - AC-023.7: WHEN a permitted caller sends `DELETE /api/v1/projects/{projectId}/members/{userId}` for a member, THE backend SHALL delete that membership, keep every ticket and Solution of the person, update the Workspace Role as AC-023.9 says, and answer 200 with the member list of AC-001.2; IF the person is not a member, THEN 409 MSG06 and no change.
  - AC-023.8: IF the member to remove is the only Active Project Manager of the Project, THEN THE backend SHALL answer 409 `MSG_NEW_PI_12` and change nothing.
  - AC-023.9: WHEN members are added or removed, THE backend SHALL, in the same transaction, give each of these Accounts the Role PROJECT_MANAGER exactly WHILE it is a Project Manager of a Project and TICKET_RESOLVER exactly WHILE it is a Resolver of a Project, and change no other Role (identity ID4).
  - AC-023.10: IF the caller is a Project Manager of the Project and not an Admin, THEN THE backend SHALL answer 403 MSG08 to an add, a removal or a candidate search for the role `PROJECT_MANAGER` and change nothing.
  - AC-023.11: IF a Jira project role is mapped, THEN THE backend SHALL answer 409 `MSG_NEW_PI_13` to every add and removal and change nothing; a mapping saved at the same time SHALL not leave a member added after it.
  - AC-023.12: IF the Project is `REMOVED`, THEN THE backend SHALL answer 409 MSG06 to every add and removal and change nothing.
  - AC-023.13: WHEN members are added or removed, THE backend SHALL record one `PROJECT_MEMBER_CHANGE` audit entry in the same transaction, with the target the Project and the details `{"added": [ids], "role": …}` or `{"removed": [id], "role": …}`.
  - AC-023.14: WHEN the removed member is the Project's default Resolver, THE backend SHALL clear the default Resolver in the same transaction, record one `TRACKER_CONFIGURATION_CHANGE` audit entry, and after the commit notify every Project Manager of the Project as AC-020.3 does; IF the notification fails, THEN the removal SHALL stay.
  - AC-023.15: WHEN a Project Manager is added or removed, THE backend SHALL ask identity for a synchronisation run after the commit (AC-014.4), so that the Department of STORY-015 is decided again; IF that fails, THEN the change SHALL stay and the next scheduled run decides it.
  - AC-023.16: WHILE `membersSource` is `T_SOLVE` and the Project is `ACTIVE`, THE Members tab SHALL show "Add member" and, on each row the caller may remove (P17), "Remove". "Add member" SHALL open a popup with the role (an Admin chooses Resolver or Project Manager; a Project Manager gets Resolver only), a search box and the candidates of AC-023.1, refreshed 300 ms after the last keystroke, where one or more can be selected; WHILE none is selected or an add is running, its Add button SHALL be disabled; IF there is no candidate, THEN it SHALL show MSG04.
  - AC-023.17: WHEN "Remove" is clicked, THE web app SHALL ask with MSG55 for a Resolver and `MSG_NEW_PI_14` for a Project Manager before sending the request. WHEN an add or a removal succeeds, THE web app SHALL show MSG05 and the returned members; IF it fails, THEN it SHALL show the message of the returned code, keep the popup and its selection, and leave the member list unchanged.

### STORY-024: Choose the issue types that Issue Assist answers (KAN-730)
- As a Project Manager, I want to choose which Jira issue types Issue Assist handles, so that T-Solve does not comment on or assign planning work such as an Epic (P19).
- Acceptance:
  - AC-024.1: WHEN a Project Manager of the Project or an Admin requests `GET /api/v1/projects/{projectId}/issue-types`, THE backend SHALL read the Jira project's issue types through the tracker and answer 200 with one item per type in Jira's order: `id`, `name` and `standard` (true when the default of P19 supports it); any other caller SHALL get 403 MSG08.
  - AC-024.2: IF Jira cannot be read, or no longer has the project, THEN THE backend SHALL answer 503 MSG06 to that request; the other settings SHALL stay readable and can still be saved.
  - AC-024.3: WHEN a `PUT …/settings` changes `issueTypeIds` to a list, THE backend SHALL read the Jira project's issue types before the write transaction, store the ids without repetition, and write the names of the types before and after ("Default" for null) in the audit entry of AC-018.2.
  - AC-024.4: IF `issueTypeIds` is an empty list, THEN THE backend SHALL answer 400 MSG01 on `issueTypeIds`; IF a changed list holds an id that Jira does not return for the project, THEN 400 `MSG_NEW_PI_15` on `issueTypeIds`; in both cases it SHALL store nothing.
  - AC-024.5: IF Jira cannot be read while a changed list is checked, THEN THE backend SHALL answer 503 MSG06 and store nothing; a `PUT` with an unchanged list or with null SHALL make no Jira call for it.
  - AC-024.6: WHEN the Settings tab opens, THE web app SHALL show "Issue types" with one checkbox per type of AC-024.1, checked when the stored list holds it or, WHILE the default applies, when `standard` is true, and the help text "T-Solve answers only new Issues of these types."
  - AC-024.7: WHEN the user saves without having changed a checkbox, THE web app SHALL send the stored `issueTypeIds` unchanged (null stays null); WHEN the user changed one, it SHALL send the checked ids.
  - AC-024.8: WHEN the user clicks "Use default", THE web app SHALL check exactly the types with `standard` true and send null on Save; the button SHALL be absent WHILE the default applies and no checkbox was changed.
  - AC-024.9: IF no checkbox is checked on Save, THEN THE web app SHALL show MSG01 below the checkboxes and send no request.
  - AC-024.10: IF the request of AC-024.1 fails, THEN THE web app SHALL show MSG06 with "Try again" in place of the checkboxes, keep the rest of the tab usable and send the stored `issueTypeIds` unchanged on Save; WHILE Issue Assist is off or the Project is `REMOVED`, the checkboxes SHALL be read-only.

## Retired ids

These acceptance-criterion ids are retired and never reused. Issue Assist redesign, WP-07 (Changelog 2026-12-06):
STORY-002 and AC-002.1 to AC-002.16, STORY-003 and AC-003.1 to AC-003.10, STORY-011 and AC-011.1 to AC-011.11
(members by hand, decision P1); STORY-004 and AC-004.1 to AC-004.22, STORY-005 and AC-005.1 to AC-005.21, STORY-006
and AC-006.1 to AC-006.10, STORY-007 and AC-007.1 to AC-007.8, STORY-008 and AC-008.1 to AC-008.11, STORY-009 and
AC-009.1 to AC-009.18, STORY-010 and AC-010.1 to AC-010.8, STORY-012 and AC-012.1 to AC-012.7 (the Project Manager's
Add projects flow, decision P3). The texts are in git history (commit before this change).

## Out of Scope

Issue Assist redesign (WP-07):
- Setting a Project's Department by hand (P6); choosing members in T-Solve while a Jira project role is mapped (P16).
- Changing a member's role in one step: remove the person, then add them with the other role (KAN-675).
- Writing anything back to Jira (ADR-0005), including project roles or categories.
- A stored "discovered" list or a job that looks for new Jira projects (P4); emailing the Admin about new projects.
- Suggestion accuracy at each threshold (brief story 22; P14).
- Handing over a Project when its Project Manager changes — identity STORY-016.
- Working-hours review deadlines; holidays.
- Connecting one Workspace to several Jira sites.

KAN-128/129:
- Editing a Project's settings after it is added (the Settings tab of 3.2) and removing a Project. Adding a Project, reconnecting it and the Projects table of 3.1 are KAN-127 (STORY-004..010 below).
- The Escalation handler — no Project setting holds it yet (KAN-127 Settings).
- Refusing the Solution Form and its resubmission to a removed member — `jira-app` (KAN-126, UC-19) checks `project_membership`; this module only removes the row (contract below).
- Ticket visibility of members — already derived from `project_membership` by identity's scope check (KAN-118, GBR-02).
- The Solution Form and who sees it — `jira-app` (UC-19).
- Emailing or notifying the added people.
- Removing a member because they left the Jira role, or adding anyone without the Project Manager's Add (STORY-011 only suggests; user, 2026-11-18).
- Listing the members of a Jira group actor (STORY-011 names the group only).

KAN-127:
- UC-15 and UC-16 member management (add and remove Ticket Resolvers on 3.2): KAN-128/KAN-129, STORY-001..003 above.
- Screen 3.2 Project Detail, including its Settings tab and editing settings after adding (D33). No current story owns that edit; it is a backlog gap.
- Connection status, Last import, per-row Test connection and Remove on screen 3.1 (D31).
- A field mapping editor; a new Project stores NULL for standard Jira fields (D32).
- Storing Jira's project id, following Jira project key renames, or changing existing key readers (D34).
- The GBR-04 end-to-end gap: KAN-126 `watchDone.js` still opens the Solution Form by Jira's Done status category. Reading these stored Done statuses for the Jira App and opening by the chosen ids is a later change; KAN-127 stores the configuration only.
- The Admin's Jira site address and service account configuration (UC-10/UC-11, KAN-119), credential encryption and gateway Bearer support.
- UUID key alignment of the internal tables (KAN-248); public API ids remain UUIDs through existing `public_id` columns.
- A Department's `default_project_id` (UC-13); adding a Project does not choose a default Project.
- CSRF shared-client changes, per-request production Workspace binding and a live browser journey requiring those dependencies.

## Interface Contracts

### Exposed by this module — Issue Assist redesign (WP-07, STORY-001, STORY-013..022)
The KAN-127 and KAN-495 operations below (`testProjectConnection`, `createProject`, the old `listProjects` shape,
`listJiraProjects`) and the KAN-128/129 member writes and STORY-011 role reads are retired with their stories; their
contracts stay below for history until the code is removed.

REST, tag `projects`; `projectId` is `project.public_id`, user ids are `app_user.id` UUIDs; errors use `ProblemDetail`.

| Method and path | operationId | Role | Success |
|-----------------|-------------|------|---------|
| `GET /api/v1/projects/site` | `listSiteProjects` | Admin | 200 `SiteProjectList { projects: SiteProjectRow[], membersSource: JIRA|T_SOLVE }` |
| `POST /api/v1/projects/activations` body `{ jiraProjectKey }` | `activateProject` | Admin | 201 new / 200 reactivated `SiteProjectRow` |
| `POST /api/v1/projects/{projectId}/deactivation` | `deactivateProject` | Admin | 200 `SiteProjectRow` |
| `GET /api/v1/projects` | `listMyProjects` | Project Manager | 200 `MyProjectRow[]` |
| `GET /api/v1/projects/{projectId}` | `getProject` | Project Manager of the Project, Admin | 200 `ProjectSummary` |
| `GET /api/v1/projects/{projectId}/members` | `listProjectMembers` | Project Manager of the Project, Admin | 200 `ProjectMemberResponse[]` (unchanged) |
| `GET /api/v1/projects/{projectId}/member-candidates` query `role`, `q?` | `listMemberCandidates` | Project Manager of the Project (role `MEMBER`), Admin | 200 `MemberCandidateResponse[]` (STORY-023) |
| `POST /api/v1/projects/{projectId}/members` body `AddProjectMembersRequest { role, userIds }` | `addProjectMembers` | Project Manager of the Project (role `MEMBER`), Admin | 201 `ProjectMemberResponse[]` (STORY-023) |
| `DELETE /api/v1/projects/{projectId}/members/{userId}` | `removeProjectMember` | Project Manager of the Project (a Resolver), Admin | 200 `ProjectMemberResponse[]` (STORY-023) |
| `GET /api/v1/projects/{projectId}/settings` | `getProjectSettings` | Project Manager of the Project, Admin | 200 `ProjectSettings` |
| `PUT /api/v1/projects/{projectId}/settings` | `updateProjectSettings` | Project Manager of the Project, Admin | 200 `ProjectSettings` |
| `GET /api/v1/projects/{projectId}/issue-types` | `listProjectIssueTypes` | Project Manager of the Project, Admin | 200 `[{ id, name, standard: boolean }]` |

- `SiteProjectRow { jiraProjectKey, name?, categoryName?, state: NOT_IN_TSOLVE|ACTIVE|WAITING_TO_COMPLETE|REMOVED, notInJira: boolean, projectId?, departmentName?, projectManagers: string[], waitingReason?: { code: NO_PROJECT_MANAGER|PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS|PROJECT_MANAGER_WITHOUT_DEPARTMENT, people: { fullName, departmentName? }[] } }`
- `MyProjectRow { projectId, jiraProjectKey, departmentName?, projectManagers: string[], resolverCount, status, state, waitingReason? }`
- `ProjectSummary { id, jiraProjectKey, jiraProjectName?, departmentName?, projectManagers: string[], status, state, waitingReason?, membersSource: JIRA|T_SOLVE }`
- `ProjectSettings { assistEnabled: boolean, confidenceThreshold?: number, autoClose: { enabled: boolean, reminderHours: integer, closeHours: integer }, defaultResolverId?: uuid, needsUpdate: { helpfulRate?: number, minRatings?: integer, wrongMarks?: integer, wrongDays?: integer }, issueTypeIds?: string[], reviewRange: integer, defaults: { confidenceThreshold: number, helpfulRate: number, minRatings: integer, wrongMarks: integer, wrongDays: integer } }` — `defaults` is read-only and ignored on `PUT`.

Java ports (package `vn.tsolve.project.service`, STORY-022) — the names the consumers declared:

| Port | Method | Consumer |
|------|--------|----------|
| `AssistSettings` | `AssistSetting of(UUID projectId)` → `(boolean enabled, Optional<BigDecimal> threshold)` | triage AC-006.2 |
| `AutoCloseSettings` | `AutoClose of(UUID projectId)` → `(boolean enabled, int reminderHours, int closeHours)` | tracker TR4 |
| `ProjectResolvers` | `resolvers(UUID)`, `projectManagers(UUID)` → `Set<UUID>`; `defaultResolver(UUID)` → `Optional<UUID>` | tracker TR7 |
| `NeedsUpdateThresholds` | `ProjectThresholds of(UUID projectId)` → four `Optional` values | ticket-review D-R3, AC-017.8 |

Messages (provisional codes until the catalog owner numbers them):

| Code | Text |
|------|------|
| `MSG_NEW_PI_1` | The confidence threshold must be from 0.50 to 0.95, in steps of 0.05. |
| `MSG_NEW_PI_2` | The reminder needs at least 2 working hours, the closing at least 1, and the two together at most 40. |
| `MSG_NEW_PI_3` | `{field_name}` must be from `{min}` to `{max}`. |
| `MSG_NEW_PI_4` | This person is not a Resolver of this Project. Choose another one. |
| `MSG_NEW_PI_5` | Automatic closing cannot be turned on: the Jira project `{project_key}` has no status in the Done category. |
| `MSG_NEW_PI_6` | Deactivate `{project_key}`? T-Solve stops answering its new Issues. Its Solutions, members and settings are kept. |
| `MSG_NEW_PI_7` | This Jira project is already active in T-Solve. |
| `MSG_NEW_PI_8` | No Project Manager. In Jira, add a person to the project’s role mapped to Project Manager. |
| `MSG_NEW_PI_9` | The Department of this Project is not clear: `{people}`. In Jira, give the project a category mapped to a Department. |
| `MSG_NEW_PI_10` | `{user_name}` has no Department. In Jira, add `{user_name}` to a group mapped to a Department, or give the project a mapped category. |
| `MSG_NEW_PI_11` | No Project Manager. Add one on the Members tab of this Project. |
| `MSG_NEW_PI_12` | This is the only Project Manager of `{project_key}`. Add another one first. |
| `MSG_NEW_PI_13` | Members now come from Jira. Change them in Jira. |
| `MSG_NEW_PI_14` | Remove `{user_name}` as Project Manager of `{project_key}`? |
| `MSG_NEW_PI_15` | This issue type is no longer in Jira. Choose again. |

Persistence (the design names the changeset): `project.department_id` becomes nullable; new columns on `project`:
`assist_enabled` (boolean, default true), `confidence_threshold` (numeric(3,2), null), `auto_close_enabled` (boolean,
default false), `auto_close_reminder_hours` (integer, default 8), `auto_close_close_hours` (integer, default 16),
`default_resolver_id` (reference to `app_user`, null), `needs_update_helpful_rate` (numeric(3,2), null),
`needs_update_min_ratings`, `needs_update_wrong_marks`, `needs_update_wrong_days` (integer, null). Existing Projects
get the defaults of P9 and keep their Department until the first `JiraSyncFinished` decides it (AC-015.1).

KAN-730: one new nullable column on `project` for the chosen issue type ids; null = the default of P19. Existing
Projects get null, so they stop answering new Epics and Sub-tasks when the change is deployed.

WP-11 (platform asks, AC-015.10): one new small table per Workspace database holding the end time of the last
Department pass that decided every Department (`last_success_at`, null until one has) and the end time of the last pass
that ended as AC-015.4 (`last_failure_at`, null until one has). The design names the table and the changeset. It holds
no Project data, no email and no Jira response.

### Required from other modules — Issue Assist redesign (WP-07)
| Owner | Interface | Use |
|-------|-----------|-----|
| identity | `ProjectRoles` (AC-015.1, AC-015.2) | Project Managers and Resolvers of a Project; access to Project Detail (AC-001.3) |
| identity | `ProjectMembers` (AC-017.1 to AC-017.6) | Candidates, adding and removing members, the source of the members (STORY-023) |
| identity | `ProjectCategoryDepartments.departmentOf` (AC-015.4) | Department of a Jira category (AC-015.2) |
| identity | Department of an Account (identity ID5, `AccountDirectory` or the Account row) | Department of the Project Managers (AC-015.2) |
| identity | `JiraSync.requestRun()` — the "Sync now" of AC-013.2 as a Java call (identity AC-015.9) | Activate (AC-014.4) |
| identity | Spring event `JiraSyncFinished(workspaceId, runId)` after a committed run (identity AC-015.10) | Department, state and default Resolver after each run (AC-015.1, AC-020.3) |
| tracker | `TrackerProjectService.listProjects()` with each project's category id and name (tracker AC-015.1) | Site list and Department (AC-013.1, AC-015.1) |
| triage | `GET /api/v1/projects/{projectId}/suggestion-accuracy` (triage AC-010.1) | Accuracy table (AC-018.11) |
| tracker | `TrackerProjectService.issueTypes(key)` (tracker AC-013.14) | Issue types of the Settings tab (AC-024.1, AC-024.3) |
| tracker | `TrackerProjectService.findProject(key)` (unchanged) | Activate (AC-014.1), Done-status check (AC-019.3) |
| notification | `NotificationService.notify` with type `DEFAULT_RESOLVER_CLEARED` | AC-020.3 — proposed below |
| common | `AuditService`, `Roles.ADMIN`, `Roles.PROJECT_MANAGER`, `ProblemDetail` | Audit entries and access |
| platform | `TenantMetrics` (`workspaceTag()`), the Prometheus registry and the `/actuator/prometheus` exposure (platform Task 31) | The projects sync metrics (AC-015.9) (platform WP-11) |
| platform | `WorkspaceCatalog.findAll()` (platform Task 27) | The Workspaces whose stored pass AC-015.9 reads (platform WP-11) |

### Proposed shared changes (for the PO; not edited in this work package)
- `triage`, `tracker`, `ticket-review`: replace the stand-ins of `AssistSettings`, `AutoCloseSettings`,
  `ProjectResolvers` and `NeedsUpdateThresholds` with these beans (AC-022.7); a Project that is `WAITING_TO_COMPLETE`
  answers Assist and automatic closing off.
- Brief (PO): an outsourcing company working on its clients' Jira sites needs one Workspace per site today (one Jira
  site per Workspace, story 78); and an Admin switch to turn off the "whole company" Solution scope would protect
  clients' knowledge. Both are later.

### Exposed by this module — KAN-128/129 (STORY-001..003)
- REST, tag `projects`, all `@PreAuthorize` `PROJECT_MANAGER` role plus the per-Project check of AC-001.3:
  - `GET /api/v1/projects/{projectId}` → `ProjectSummaryResponse { id: UUID, jiraProjectKey, departmentName, projectManagerName, status: ACTIVE|REMOVED }`
  - `GET /api/v1/projects/{projectId}/members` → `ProjectMemberResponse[] { userId: UUID, fullName, email, role: PROJECT_MANAGER|MEMBER, dateAdded: Instant }`
  - `GET /api/v1/projects/{projectId}/member-candidates?q=` → `MemberCandidateResponse[] { userId: UUID, fullName, email }`
  - `POST /api/v1/projects/{projectId}/members` body `AddProjectMembersRequest { userIds: UUID[] }` → 201 `ProjectMemberResponse[]`
  - `DELETE /api/v1/projects/{projectId}/members/{userId}` → 200 `ProjectMemberResponse[]`
  - `GET /api/v1/projects/{projectId}/jira-roles` → `JiraProjectRoleResponse[] { id: number, name }` (STORY-011)
  - `GET /api/v1/projects/{projectId}/jira-roles/{roleId}/people` → `JiraRolePeopleResponse { people: JiraRolePersonResponse[] { jiraAccountId, displayName, status: ADDABLE|NOT_LINKED|NOT_TICKET_RESOLVER|NOT_ACTIVE|ALREADY_MEMBER, userId?, fullName?, email? }, groups: string[] }`; 503 MSG06 (STORY-011)
- `project_membership` is the source of truth for who may write Solutions for a Project: a person without a row for the Project is not a member. The Solution Form (`jira-app`, KAN-126) must refuse to show or accept a submission or resubmission from a non-member.
- `AuditAction.PROJECT_MEMBER_CHANGE` (backend enum, DB check constraint, audit-log screen label "Project member change").

### Required from other modules — KAN-128/129 (STORY-001..003)
- `identity`: `app_user` (status, full name, email), `user_role`, the signed-in caller id; `project_membership` table (017, 023). Not changed.
- `identity`: `JiraAccountLinkLookup.linkedAccountIds` — Jira account ids → linked account ids, whatever the account's status (AC-001.78, STORY-011).
- `tracker`: `JiraServiceAccount` — the Workspace's Jira App token and site (STORY-011).
- `be-foundation`: `AuditService`.
- `fe-foundation`: route `paths.projectDetail()` with role `PROJECT_MANAGER` (exists), shared UI, MSG texts.

### Exposed by this module — KAN-127 (STORY-004..010)
Exactly three operations are added to `frontend/openapi/tsolve-api.yaml` before implementation, all tagged `projects`, all requiring the Project Manager role. The browser uses generated API code through `@/shared/api` and TanStack Query. No Project credential or caller-supplied Department/Workspace property is in a request schema.

| Method and path | operationId | Request | Success |
|-----------------|-------------|---------|---------|
| `POST /api/v1/projects/connection-test` | `testProjectConnection` | `ProjectConnectionTestRequest` | 200 `ProjectConnectionTest` |
| `POST /api/v1/projects` | `createProject` | `CreateProjectRequest` | 201 new `Project`; 200 reconnected `Project` |
| `GET /api/v1/projects` | `listProjects` | No body or query parameters | 200 `ProjectList` |

`application/json` is used for request and success bodies. All UUID fields below are UUID strings, never internal BIGINT ids. `projectId` refers to `project.public_id`; `departmentId` refers to `department.public_id`; `userId` refers to `app_user.id` (D50).

#### Request schemas

`ProjectConnectionTestRequest`:

| Field | Type | Required | Rules |
|-------|------|----------|-------|
| `jiraProjectKey` | string | yes | Nonblank; max 20 UTF-16 code units as received; blank wins over length. Server strips then upper-cases with `Locale.ROOT`; result matches `[A-Z][A-Z0-9_]*`. Missing/null uses MSG01. Invalid format uses MSG48 rather than Bean Validation MSG06. |

`CreateProjectRequest`:

| Field | Type | Required | Rules |
|-------|------|----------|-------|
| `jiraProjectKey` | string | yes | Same rules as `ProjectConnectionTestRequest`. |
| `doneStatusIds` | array of strings | yes | At least one; every id is a nonblank exact id in the freshly read project's statuses. Any category is allowed. Duplicates collapse in first-seen order; no trimming of ids. Missing/null/empty or null/blank/unknown element uses MSG01; a body where it is not an array uses MSG06. |
| `reviewRange` | JSON number | yes | Integral value 1..2147483647; schema `type: number`, `multipleOf: 1`, `minimum: 1`, `maximum: 2147483647`. Missing/null uses MSG01; fractional/out-of-range numeric values use MSG44; a value Jackson cannot read as a number (for example `"abc"`) uses unreadable-body MSG06. Never truncate a fractional value. |

The initial 3 is a connection-test prefill, not a Save default: omitting `reviewRange` is an error. The server accepts a valid direct Save without a previous test. A successful test neither reserves a key nor authorises a later Save. Bean Validation of the body (`@Valid`, 400) runs before `@PreAuthorize`, as in every T-Solve controller; the Workspace and eligibility checks precede the key format check and the link check, and local key/link checks precede Jira. Local settings shape/range checks can fail before Jira; checking chosen ids against available statuses uses the new Jira read. No failed Save changes data.

#### Response schemas

`TrackerStatus` (HTTP shape corresponding to tracker `dto.TrackerStatus`):

| Field | Type | Required | Meaning |
|-------|------|----------|---------|
| `id` | string | yes | Jira status id, opaque and nonblank. |
| `name` | string | yes | Jira status name, nonblank. |
| `done` | boolean | yes | True exactly when `statusCategory.key` is `done`. Does not restrict which statuses can be selected. |

`ProjectConnectionTest`:

| Field | Type | Required | Meaning |
|-------|------|----------|---------|
| `jiraProjectKey` | string | yes | Canonical key returned by Jira. |
| `statuses` | array of `TrackerStatus` | yes | Every status once by id, in first-seen order across issue types; can be empty. |
| `reconnect` | boolean | yes | True only for an eligible Removed Project of the caller's Department. |
| `projectId` | UUID string | on reconnect | Existing Project id; omitted for a new Project, never a newly allocated id. |
| `doneStatusIds` | array of strings | yes | New: Done-category ids. Reconnect: retained stored ids, or Done-category ids if none remain; first-seen order, no duplicates. Can be empty and then Save requires a selection. |
| `reviewRange` | integer | yes | New: 3. Reconnect: stored value, or 3 if NULL; a legacy invalid value must be corrected before Save. |

`Project`:

| Field | Type | Required | Meaning |
|-------|------|----------|---------|
| `projectId` | UUID string | yes | Generated once on creation, retained on reconnect. |
| `departmentId` | UUID string | yes | Caller’s own Department, retained on reconnect. |
| `jiraProjectKey` | string | yes | Stored canonical Jira key. |
| `doneStatusIds` | array of strings | yes | Saved unique selected ids. |
| `reviewRange` | integer | yes | Saved whole calendar days, 1..2147483647. |
| `status` | string enum `ACTIVE`, `REMOVED` | yes | Always `ACTIVE` for a successful Save. |

`ProjectList`:

| Field | Type | Required | Meaning |
|-------|------|----------|---------|
| `department` | existing `DepartmentRef` | yes | `{departmentId: UUID string, name: string}` for the caller's own Active Department. |
| `projects` | array of `ProjectRow` | yes | All Active and Removed Projects of that Department, sorted by key; empty array when none. |

`ProjectRow`:

| Field | Type | Required | Meaning |
|-------|------|----------|---------|
| `projectId` | UUID string | yes | Public Project ID displayed in the table. |
| `jiraProjectKey` | string | yes | Stored key. |
| `projectManager` | object or null | yes | `{userId: UUID string, fullName: string}` from the Project Manager membership if the account is Active, otherwise null. This display rule is distinct from the stricter D45 reconnect protection rule. |
| `memberCount` | integer, minimum 0 | yes | Count of all membership rows; Project Manager counts. |
| `status` | string enum `ACTIVE`, `REMOVED` | yes | Browser labels are Active and Removed. |

#### Error body and message parameters

Errors use the existing `application/problem+json` `ProblemDetail` schema: `status`, `code`, `params`, and `fieldErrors: [{field, code, params}]` for a field error. No field error means `fieldErrors` is absent. Each operation's table below defines its errors; success bodies carry no MSG code. Unexpected failures use 500 MSG06.

MSG01 uses `field_name`, for example "The Project key field is required.". MSG02 uses `field_name` and `max_length`, for example "Project key must not exceed 20 characters.". Server `field_name` is the API property name; client validation uses the displayed field label (D49). MSG44 has no params: "Review range must be a whole number of days, 1 or more.". MSG47 is "Connected to Jira successfully." with `tracker_name = Jira`. MSG48 is "Could not connect to Jira. Check the project key and that the service account can browse this project." with `tracker_name = Jira`. MSG49 uses `tracker_name = Jira` and the owning Department's name, for example "This Jira project already belongs to IT Operations.". MSG54 is "No Project Manager. Tickets of this Project are not being reviewed.". MSG04 is "No results found."; MSG05 is "Changes saved successfully.". The web app renders these through the MSG catalog.

#### `testProjectConnection` status table

| Status | `code` | `params` | Field | When |
|--------|--------|----------|-------|------|
| 200 | none | none | none | Lookup is FOUND and link is allowed; no write. |
| 400 | MSG01 | `{field_name: "jiraProjectKey"}` | `jiraProjectKey` | Missing/null/blank key. |
| 400 | MSG02 | `{field_name: "jiraProjectKey", max_length: 20}` | `jiraProjectKey` | Nonblank key too long as received. |
| 400 | MSG06 | `{}` | none | Unreadable body. |
| 401 | MSG07 | `{}` | none | Anonymous caller. |
| 403 | MSG08 | `{}` | none | Not a Project Manager, inactive caller or missing/inactive own Department. |
| 409 | MSG48 | `{tracker_name: "Jira"}` | none | Invalid key format (no Jira call), NOT_FOUND or DENIED, including missing service account and Jira 401/403/other 4xx except 429. |
| 409 | MSG49 | `{tracker_name: "Jira", department_name: <owning Department name>}` | `jiraProjectKey` | Active link anywhere; Removed link in another Department; protected previous Project Manager; canonical-key conflict. Local conflicts make no Jira call. |
| 500 | MSG06 | `{}` | none | No bound Workspace or unexpected failure. |
| 503 | MSG06 | `{}` | none | Tracker UNAVAILABLE: 429, 5xx, timeout, transport failure or unreadable Jira response. |

#### `createProject` status table

| Status | `code` | `params` | Field | When |
|--------|--------|----------|-------|------|
| 201 | none | none | none | New Project, membership and audit committed. |
| 200 | none | none | none | Removed Project reconnected with membership and audit committed. |
| 400 | MSG01 | `{field_name: "jiraProjectKey"}` | `jiraProjectKey` | Missing/null/blank key. |
| 400 | MSG02 | `{field_name: "jiraProjectKey", max_length: 20}` | `jiraProjectKey` | Nonblank key too long as received. |
| 400 | MSG01 | `{field_name: "doneStatusIds"}` | `doneStatusIds` | Missing/null/empty selection, or null/blank/unknown id. |
| 400 | MSG01 | `{field_name: "reviewRange"}` | `reviewRange` | Missing/null range. |
| 400 | MSG44 | `{}` | `reviewRange` | Numeric range fractional, below 1 or above 2147483647. |
| 400 | MSG06 | `{}` | none | Unreadable body, `doneStatusIds` not an array, or a range that cannot be read as a number. |
| 401 | MSG07 | `{}` | none | Anonymous caller. |
| 403 | MSG08 | `{}` | none | Not a Project Manager, inactive caller or missing/inactive own Department, including failed eligibility recheck. |
| 409 | MSG48 | `{tracker_name: "Jira"}` | none | Invalid key format (no Jira call), NOT_FOUND or DENIED on the new read. |
| 409 | MSG49 | `{tracker_name: "Jira", department_name: <owning Department name>}` | `jiraProjectKey` | Disallowed existing/canonical link or a lost create/reconnect race. |
| 500 | MSG06 | `{}` | none | No bound Workspace, failed Project/membership/audit write or unexpected failure; transaction rolls back. |
| 503 | MSG06 | `{}` | none | Tracker UNAVAILABLE on the project or statuses read; no write. |

#### `listProjects` status table

| Status | `code` | `params` | Field | When |
|--------|--------|----------|-------|------|
| 200 | none | none | none | Own Department and its Projects, including an empty list. |
| 401 | MSG07 | `{}` | none | Anonymous caller. |
| 403 | MSG08 | `{}` | none | Not a Project Manager, inactive caller or missing/inactive own Department. |
| 500 | MSG06 | `{}` | none | No bound Workspace or unexpected read failure. |

#### JSON examples

Connection-test request and new-Project response:

```json
{ "jiraProjectKey": " ops " }
```

```json
{
  "jiraProjectKey": "OPS",
  "statuses": [
    { "id": "10000", "name": "To Do", "done": false },
    { "id": "10002", "name": "Done", "done": true }
  ],
  "reconnect": false,
  "doneStatusIds": ["10002"],
  "reviewRange": 3
}
```

Reconnect test response, preserving an available selected non-Done-category status:

```json
{
  "jiraProjectKey": "OLD",
  "statuses": [
    { "id": "10001", "name": "In Review", "done": false },
    { "id": "10002", "name": "Done", "done": true }
  ],
  "reconnect": true,
  "projectId": "8d1b5d72-6c12-4b95-83e4-c9a6b1181001",
  "doneStatusIds": ["10001"],
  "reviewRange": 5
}
```

Save request and 201 response (200 has the same schema and retains the Removed Project's id):

```json
{ "jiraProjectKey": "OPS", "doneStatusIds": ["10002"], "reviewRange": 3 }
```

```json
{
  "projectId": "8d1b5d72-6c12-4b95-83e4-c9a6b1181002",
  "departmentId": "3f2a7c1e-52d1-4b7e-9d1f-0a4ab3c1d201",
  "jiraProjectKey": "OPS",
  "doneStatusIds": ["10002"],
  "reviewRange": 3,
  "status": "ACTIVE"
}
```

List response:

```json
{
  "department": {
    "departmentId": "3f2a7c1e-52d1-4b7e-9d1f-0a4ab3c1d201",
    "name": "IT Operations"
  },
  "projects": [
    {
      "projectId": "8d1b5d72-6c12-4b95-83e4-c9a6b1181001",
      "jiraProjectKey": "OLD",
      "projectManager": null,
      "memberCount": 2,
      "status": "REMOVED"
    },
    {
      "projectId": "8d1b5d72-6c12-4b95-83e4-c9a6b1181002",
      "jiraProjectKey": "OPS",
      "projectManager": {
        "userId": "16257b22-0d64-46ef-9cd3-1ee109989a01",
        "fullName": "Alex Nguyen"
      },
      "memberCount": 1,
      "status": "ACTIVE"
    }
  ]
}
```

Conflict response (same envelope for both POST operations):

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "code": "MSG49",
  "params": { "tracker_name": "Jira", "department_name": "IT Operations" },
  "fieldErrors": [
    {
      "field": "jiraProjectKey",
      "code": "MSG49",
      "params": { "tracker_name": "Jira", "department_name": "IT Operations" }
    }
  ]
}
```

### Persistence contract

Changeset `036-project-done-statuses.sql`, author `project`, id `036-project-done-statuses`, is included last in `db.changelog-master.xml` (D37). It changes `done_status` from VARCHAR to JSONB with the preservation rules in AC-005.19; no applied changeset is edited. No new review-range CHECK is permitted (D38).

`ProjectLinkRepository` uses `NamedParameterJdbcTemplate` (D40), deliberately differing from the JPA repository default in `backend/AGENTS.md` section 3. The existing `Project` entity remains unchanged. Insert uses `ON CONFLICT (jira_project_key) DO NOTHING RETURNING`; no returned row means 409 MSG49, not a swallowed failed transaction. Reconnect uses a conditional `UPDATE ... WHERE status = 'REMOVED'` on the identified row, after eligibility checks. No updated row means 409 MSG49. A losing insert never turns into an implicit reconnect. Membership replacement deletes the old Project Manager row before `ON CONFLICT (user_id, project_id) DO UPDATE` upserts the caller; it respects `uq_membership_one_manager`. Conditional writes and audit share one transaction. The test never calls these writes.

### Required from other modules — KAN-127 (STORY-004..010)
| Owner | Required interface | Use |
|-------|--------------------|-----|
| tracker | `tracker.service.TrackerProjectService.findProject(String projectKey)` returning `tracker.dto.TrackerProjectLookup(outcome, key, statuses)` | New tracker STORY-013, D46. `FOUND`, `NOT_FOUND`, `DENIED`, `UNAVAILABLE`; no client or exception leaks into Project. |
| identity | `identity.signin.port.TenantScope.currentWorkspaceId()` and authenticated `TSolveUser` | Workspace binding and caller id. Own Department is read through Project's repository using existing tables (D39), not another module's repository. |
| workspace | Existing `department` data and `DepartmentRef` API shape | Read-only Department in the list; no new workspace operation or dependency on the unmerged KAN-120 branch. |
| common | `AuditService.record(action, targetType, targetId, details)` | Joins the write transaction and obtains the signed-in actor; audit ids are public UUIDs. |
| common | `Roles.PROJECT_MANAGER`, `GlobalExceptionHandler`, coded exceptions and `ProblemDetail` | Shared method security and the error envelope; no module exception handler. |
| fe-foundation | Existing role guard, `FormModal`, `DataTable`, status display kit, MSG catalog and shared API/error helpers | Screen 3.1, popup, loading/error/empty states; no new dependency. |
| worker | Existing Workspace execution boundary | Retained module dependency; UC-16 schedules no job and makes no worker call. |

Tracker already calls `ProjectService.findActivePublicIdByJiraProjectKey` for issue-created events. This existing read remains compatible; the new tracker lookup only calls Jira and never calls Project, so the new lookup path does not recurse through that existing flow.

### `GET /api/v1/projects/jira-projects` (KAN-495)
operationId `listJiraProjects`, tag `projects`, role Project Manager. Response 200 `JiraProjectList`:
`{projects: [{jiraProjectKey: string, name: string, link: "AVAILABLE" | "REMOVED" | "THIS_DEPARTMENT" | "LINKED"}]}`.
Errors 401 MSG07, 403 MSG08, 500 MSG06 (no Workspace bound), 503 MSG06 (Jira App unavailable or refused).

## Definition of Done

- [ ] Every acceptance criterion has a test whose name starts with its AC id
- [ ] `mvn verify` passes in `backend/` (tests + `spotless:check`)
- [ ] In `frontend/`: `npm run format:check`, `lint`, `typecheck`, `test`, `build` pass, and `npm run generate:api` leaves no diff in `src/shared/api/generated`
- [ ] `bun harnessclaude/hooks/sdd.ts trace project-integration` reports every criterion covered
- [ ] Every acceptance criterion has a behavioural test naming its AC id: backend suffix such as `_AC_004_7`, frontend prefix such as `AC-008.3`.
- [ ] `bun harnessclaude/hooks/sdd.ts check project-integration` and `check tracker` pass; specs are approved separately before code is written.
- [ ] `sdd.ts trace project-integration` and tracker STORY-013 trace pass using each module's code and test paths.
- [ ] Backend `mvn verify` passes, including tests and `mvn spotless:check`; PostgreSQL tests prove rollback, concurrency and Workspace isolation using the existing shared-container test setup.
- [ ] Frontend `npm run format:check`, `npm run lint`, `npm run typecheck`, `npm run test` and `npm run build` pass in `frontend/`.
- [ ] `npm run generate:api` leaves no diff in `src/shared/api/generated` after generation from the updated YAML contract.
- [ ] Changeset 036 applies on an empty database (every IT starts on the full changelog) and its statements convert a pre-036 `project` shape holding NULL and non-null legacy Done status values with every other column unchanged; existing zero/negative review fallback fixtures still work.
- [ ] MSW supports list, test, create and reconnect consistently, including a Removed fixture of the caller's Department; page tests verify refresh and error retention.
- [ ] The separate D47 MSG48 catalog quick change is complete before the screen task; the interim limits and GBR-04 follow-up remain visible in the implementation handoff.
- [ ] Each feature stops after verification for user agreement on its commit, with one feature per code commit plus its harness commit; no push, merge or pull request without an explicit request.
