---
module: dashboard-audit
date: 2026-10-31
owner: BA
status: draft
---

# Spec: dashboard-audit

> **Platform asks (06/12, KAN-518 / KAN-528):** criteria AC-002.12, AC-002.13, AC-002.14 and AC-002.15 were added by the platform owner. Plan and implement them; do not drop or reword them without Hiếu's OK.

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-31 | STORY-001, STORY-003 | New AC-003.10: `GET /api/v1/audit-events` returns `resourceName`, the name of the target, looked up on read. New AC-001.18: the Target column shows the readable type and that name; AC-003.1 and the Interface Contracts follow | BUG-821 (KAN-714): "TICKET · 53000000" did not say which ticket. User decision 31/12 |
| 2026-12-27 | STORY-004, STORY-005, STORY-006, STORY-007, STORY-008; DA9 | **Several Departments per user; one Chatbot figure for the whole company (KAN-676).** AC-004.4, AC-004.5, AC-004.16, AC-005.4: a Project Manager gets all their own Departments. AC-005.11, AC-006.13, AC-007.5, AC-007.7: the Chatbot deflection counts the whole Workspace for every scope and is no longer split by Department. New AC-008.12 | The asker's Department does not tell what a question is about, also for a person with one Department. User decision 27/12 |
| 2026-12-24 | STORY-005, STORY-008 | AC-005.6: the outcomes per day are one column chart 120 px high, with the values in a table under "Show data". AC-008.2: one list of formulas for the whole dashboard, "How these are calculated". AC-008.5: the time of the nightly figures is shown once, on top | UI review of 24/12: a 30-day period drew 30 rows, and the same sentence stood on the page three times. User decision 24/12 |
| 2026-10-31 | STORY-001 | Define the frontend-only audit log slice with MSW and a proposed OpenAPI contract | KAN-153; user selected frontend only and MSW with an API proposal |
| 2026-10-31 | STORY-001 | Select a text search over actor email instead of a user selector | User chose option 1; supports historical actors without a user-options endpoint |
| 2026-10-31 | STORY-001 | Finalize the inclusive Vietnam-time date range with no default range and no future dates; complete filter semantics | User chose option 1 for the final date-range decision |
| 2026-11-07 | STORY-002, STORY-003 | New STORY-002 (write audit entries for review decisions and CSV import through `AuditService.record` into a new append-only `audit_log_entry` table that replaces `audit_event`) and STORY-003 (the backend serves `GET /api/v1/audit-events` of the contract); Out of Scope and Interface Contracts updated; supersedes be-foundation STORY-004 | KAN-152, demo 08/11. The user, 07/11: actions = review decisions + import (no user/role backend exists yet); table = `audit_log_entry` from the team DDL `02_tenant.sql`, adapted to UUID keys and the contract's target fields; build the read API; be-foundation's spec is left untouched for now with a follow-up to retire its STORY-004 |
| 2026-11-09 | STORY-004, STORY-005 (new) | New STORY-004 Knowledge Dashboard figures API (KAN-150) and STORY-005 screen 9.1 (KAN-151); Requirements 6-7, Out of Scope, Interface Contracts (`getKnowledgeDashboard`, `KnowledgeDashboard`), Sources and Definition of Done follow; STORY-001..003 unchanged | User decisions 09/11: the five groups of SRS 9.1 from stored data without ticket views; one endpoint for all groups; knowledge gaps counted by the asker's Department; charts with antd and CSS, no new dependency. Planning call: the filter options come in the response because no Department or Project list API exists |
| 2026-11-09 | STORY-004, STORY-005 | AC-004.7: an Admin's `projectId` outside the given `departmentId` answers 400 MSG06; AC-004.10: "given in the period" is the time of the latest rating (`ticket_feedback.updated_at`) and the 5 lowest leave out the 5 highest; new AC-005.11: the page says that Knowledge gaps ignore the chosen Project | Review of PR #178 (trhieudev1309) and the user's decisions 09/11: "400 MSG06", "Loại trùng", "updated_at", and a note on the page for Project-independent gaps |
| 2026-11-12 | STORY-004 | AC-004.7: a Project Manager gets 403 MSG08 for an unknown id (own Department checked first); AC-004.6, AC-004.9: tickets whose Project does not exist are left out of every figure; Interface Contracts errors list the Admin cross-Department 400 MSG06 | Low items of the PR #178 re-review (trhieudev1309, 12/11) |
| 2026-11-17 | STORY-004 | AC-004.11: a Chatbot question asked in Jira (chatbot STORY-012, no user) counts in the Department of its Project | KAN-294 (user, 17/11): Ask T-Solve needs no sign-in but its questions still show as knowledge gaps |
| 2026-11-17 | STORY-004 | Out of Scope: greetings and refused questions need no dashboard change, because chatbot KAN-243 stores them as `GREETING`, `OFF_TOPIC` or `INJECTION`, never `NO_SOURCE` (edited in PR #275 with no Changelog row; recorded here on 06/12). No criterion changed | KAN-243 built the classification; user decision 06/12: keep the text and have it approved again with the WP-06 change below |
| 2026-12-06 | STORY-002 | New AC-002.12 to AC-002.15: the `TenantAuditLog` port for `platform` (restore entry `WORKSPACE_RESTORED`, no signed-in user, own transaction, `ops` profile); `AuditAction` gains `WORKSPACE_RESTORED`, target types gain `WORKSPACE`; Interface Contracts and Required from other modules updated | Platform design "Ports owed by other modules" (WP-11, Task 35), Hiếu 06/12 (KAN-518 / KAN-528); Q10 = A (actor and target shown as given) |
| 2026-12-06 | STORY-004, STORY-005, new STORY-006..STORY-008 | **Issue Assist redesign (WP-06, KAN-505).** Decisions DA1–DA12. New STORY-006 the Issue Assist, MTTR, Chatbot deflection and Knowledge figures of the brief with their numerators and denominators (AC-006.1–006.19); STORY-007 a nightly read model of Jira Issues and daily Chatbot session counts (AC-007.1–007.10); STORY-008 the page shows them with the formula beside each number and the time of the figures (AC-008.1–008.10). AC-004.11 and AC-004.12 replaced by AC-006.15 and AC-006.2–006.6; AC-004.1, AC-005.1, AC-005.6 and AC-005.11 reworded; Requirements 8–10, Out of Scope, Interface Contracts (`KnowledgeDashboard`, `Rate`, read model, formulas, messages), Required from other modules, Proposed shared changes, Sources and Definition of Done follow | Brief `02-discovery/issue-assist-redesign.md` stories 65–69, "Dashboard formulas" and "Dashboard also counts Solutions in Needs update"; handoff WP-06; notification N1 (no shared event table). User decisions 06/12 (grill Q1–Q12, R1–R4): one endpoint; outcomes now, waiting shown; MTTR from a nightly read model, Closed for no response left out; baseline from the first time Assist was turned on, at least 10 Issues; accuracy = Solved and not reopened; Knowledge gap topics replace the old gaps; the old Suggestion results go; deflection counted nightly against any Issue the asker reported; coverage only with Assist on, with threshold history; formulas in the frontend catalog with numerator ÷ denominator; "as of" time and a warning after a failed run; Resolver use of suggestions left to the PO |
| 2026-12-07 | STORY-006, STORY-008 | "Resolver use of suggestions" (brief story 67) moved from Out of Scope into scope: Decision DA13; new AC-006.20, AC-006.21 and AC-008.11; Interface Contracts (`resolverUse`, Formulas, Required from other modules `SolutionUses`), Proposed shared changes and Definition of Done follow | User decisions 07/12 (KAN-505): count it from the brief story 31 signal (the Issue was solved with an existing Solution), only when that Solution is the suggested one, over the Issues handed to a person with a suggested Solution and resolved in the period |
| 2026-12-07 | STORY-002, STORY-004, STORY-006, STORY-007 | New AC-002.16: `AuditAction` gains `KNOWLEDGE_SOURCE_CHANGE` and target types gain `WIKI_SPACE`, which wiki AC-009.16 writes. The dashboard's days follow the Workspace's time zone (`WorkingHours`) instead of `Asia/Ho_Chi_Minh`: AC-004.2, AC-004.3, AC-006.2, AC-007.5 and the `from`/`to` contract reworded (same default value, so a Workspace in Vietnam sees no change). The Audit Log (STORY-001, STORY-003) keeps `Asia/Ho_Chi_Minh` | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` D4 and C1, fix F-C1): the database constraint of AC-002.6 would refuse the wiki's audit entries; tracker, knowledge-gap and notification count days in `WorkingHours`, so MTTR and the period would use two time zones. Asked by the user (Đặng Nhật Minh) 07/12; module owner Trần Hải Anh to be told |
| 2026-12-08 | STORY-002 | New AC-002.17: `AuditAction` gains `SOLUTION_VERSION_CHANGE` (ticket-repository AC-013.17, the step in `details`) and `UPDATE_ASSIGNED` (ticket-review AC-018.2), target type `TICKET`; the contract's list follows. "Proposed shared changes" for tracker, project-integration, jira-app and ticket-repository removed: their specs now expose `TrackerIssueHistory`, `AssistSettingsHistory` and `SolutionUses` | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` D4, B1–B3): the two audit entries named no action, so the AC-002.6 constraint would refuse them. Labels "Solution version change" and "Update assigned" are my choice (user, 08/12: fix them all) |
| 2026-12-13 | STORY-008 | AC-008.2, Requirement 10 and DA11 reworded: the numerator ÷ denominator stays beside each number; the formula texts move into one collapsible list under each card | Evaluation of Task 14 (KAN-549), `06-evaluation/dashboard-audit/task-14-dashboard-formulas-ui-review.md` issue 2; user decision 13/12 (Trần Hải Anh): keep screen variant C, chosen 11/12, and reword the spec |
| 2026-12-16 | STORY-004 | AC-004.8 reworded: the review decisions counted are those on tickets of source Solution Form or Update, and the tickets counted as approved by `created_at` are those of source Jira import, CSV or Manual, so a new version (source Update) is no longer an approved import on the day it is created | BUG-460 (independent review of ticket-review Task 25, KAN-547): ticket-review AC-016.1 reviews an Update ticket like a Solution Form ticket, but the old text predates STORY-016 and the dashboard counted its decisions nowhere. User decision 16/12 (Phạm Tùng Dương); module owner Trần Hải Anh to be told |
| 2026-12-24 | STORY-008 | The figure "Hours saved" is shown as "Waiting time avoided", its formula says that it is not hours of work, and the card "Time saved" is "Resolution time". The value and the API field `hoursSaved` are unchanged | Independent system review: the figure multiplies solved Issues by the time they would have stayed open, so "saved" promised effort it does not measure. User decision 24/12 |
| 2026-12-26 | STORY-004, STORY-005 | New AC-004.16: a Project Manager with no Department of their own gets the figures of the Departments of the Projects they manage, instead of 403. AC-004.4, AC-004.5, AC-004.7, AC-004.13, AC-005.4 and AC-005.11 follow | BUG-608 (KAN-651): the Jira synchronisation clears the Department of a Project Manager when no mapped Jira group names one (identity AC-013.7), and the dashboard then answered 403. User decision 26/12 (Trần Hải Anh) |
| 2026-12-25 | STORY-003 | New AC-003.9: `summary` of a `WORKSPACE_RESTORED` entry holds the snapshot time and the consent reference; AC-003.1 and Out of Scope follow | BUG-560 (KAN-622): `docs/runbooks/restore-workspace.md` section 4 says that the Admin sees both in the Audit Log screen, but the backend returned `null` |
| 2026-12-26 | STORY-002 | New AC-002.18 (`SOLUTION_SUBMITTED`) and AC-002.19 (`AuditService.recordFor`, the actor given by the caller) | BUG-636: UC-19 of Report 3 asks for an audit entry when a Solution is submitted (user, 26/12) |

## Decisions (Issue Assist redesign, 06/12/2026)

| Id | Decision |
|----|----------|
| DA1 | **No shared event table** (notification N1, merged): the dashboard reads the tracker's suggestion results and outcomes, the chatbot's answers and sessions and the other modules' tables read-only, as STORY-004 does; the Audit Log keeps `audit_log_entry`. |
| DA2 | **One endpoint** (Q1): the Issue Assist, MTTR and Chatbot figures are new groups of `KnowledgeDashboard` on `GET /api/v1/dashboard`. Every rate is a `Rate` with its numerator, denominator and value. |
| DA3 | **Issue Assist rates** (Q2, R2): an Issue counts in the period of its Automatic comment, with its outcome at the time of the request. Solved automatically = SOLVED_AUTOMATICALLY (counted at once; a later reopen moves it to REOPENED); Closed for no response = CLOSED_NO_RESPONSE; handed to a person = HANDED_TO_PERSON + REOPENED; waiting = WAITING_FOR_REPORTER; the four add up to the Issues with an Automatic comment. |
| DA4 | **Suggestion accuracy** (Q6): Reporter answered Solved and the outcome is not REOPENED ÷ Reporter answered Solved or I need a person; Closed for no response is in neither. |
| DA5 | **Coverage** (Q11, R3): new Issues classified Simple ÷ new Issues, leaving out Issues that are Complex because Issue Assist was off; shown with the accuracy, each Project's current threshold and the threshold changes of the period. |
| DA6 | **MTTR source** (Q3): a nightly job of the `worker` reads the Jira Issues of each active Project through a new tracker read port and keeps a read model of created and resolved times; the figures are as of its latest successful run. |
| DA7 | **MTTR** (Q4): mean(resolved − created) in the Workspace's current Working hours, over the Issues resolved in the period, leaving out Closed for no response. |
| DA8 | **Baseline** (Q5): per Project, the same mean over the Issues resolved in the 3 months before Issue Assist was first turned on; fewer than 10 such Issues → no baseline ("not enough data"). Several Projects: baseline MTTR and the MTTR it is compared with pool the Issues of the Projects with a baseline; waiting time avoided (`hoursSaved`) = Σ per Project (Issues solved automatically × that Project's baseline MTTR). |
| DA9 | **Chatbot deflection** (Q9): per web conversation (`chat_session`) with a question; deflected = at least one answer rated Helpful and no Issue reported by the asker (through their linked Jira account) within 3 days of the conversation's last question. Counted per day for the whole Workspace (revised 27/12, KAN-676) by the nightly job once 3 days have passed, before conversations are deleted after 30 days; the Jira App's Ask T-Solve answers (no user, no conversation) are not counted; `departmentId` and `projectId` do not apply. |
| DA10 | **Knowledge figures** (Q7, Q8): the current number of Solutions in Needs update joins Pending review and Expired; the Knowledge gaps group becomes the number of open Knowledge gap topics (`knowledge-gap`), replacing the no-result searches and the `NO_SOURCE` questions; the old Suggestion results group (MSG80 and the YES answer) is replaced by the Issue Assist group. |
| DA11 | **Formulas** (Q12): the formula text lives in the frontend catalog; beside each number the page shows the real numerator ÷ denominator, and the formula texts sit in one collapsible list under the cards (24/12; one per card from 13/12); the API returns numbers only. |
| DA12 | **Freshness** (R4): the response carries the time of the latest successful nightly run and whether the latest run failed; after a failed run the page keeps the earlier figures and shows a warning. |
| DA13 | **Resolver use of suggestions** (07/12, brief stories 31 and 67): over the Issues handed to a person (HANDED_TO_PERSON or REOPENED) that had a suggested Solution (`bestTicketId`) and were resolved in the period, the share that a Resolver recorded as solved with that same suggested Solution (brief story 31). Choosing another existing Solution does not count. The record "Issue solved with Ticket X, by whom, when" is kept by `jira-app` (the Solution form on resolve) and `ticket-repository`, read through a new port `SolutionUses`; until it exists the figure is not shown. |

## Requirements

### Functional
1. Implement screen 9.2 Audit Log at `/audit-log` for the Admin, using the existing route and UI kit.
2. Show audit entries and combine filters for user (Actor), action and date range, within the current Workspace.
3. Use the existing generated API client pipeline and MSW until the backend implements the proposed contract.
4. Record an audit entry for each successful review decision (approve, reject, request changes) and each successful
   CSV import, in the same transaction as the action (KAN-152; `backend/AGENTS.md` §5).
5. Serve the recorded entries through the contract's `GET /api/v1/audit-events`, Admin only.
6. Serve the Knowledge Dashboard figures (UC-34, GBR-18) through one read-only `GET /api/v1/dashboard`: Project
   Managers see their Department, the Admin the whole Workspace; last 30 days by default (KAN-150).
7. Show them on screen 9.1 `/knowledge-dashboard` as charts with a period, Department and Project filter (KAN-151).
8. Add the Issue Assist figures of the brief (stories 65–68): Issues solved automatically, Closed for no response,
   handed to a person and waiting; suggestion accuracy; coverage with the thresholds; MTTR, MTTR reduction against
   the 3-month baseline and waiting time avoided; Chatbot deflection; Solutions in Needs update; open Knowledge gaps
   (STORY-006).
9. Keep a nightly read model of the Jira Issues of each active Project and of the daily Chatbot conversation counts,
   so that MTTR and deflection do not depend on Jira at request time or on conversations that were deleted
   (STORY-007).
10. Show beside each number its numerator and denominator, list the formula texts under the cards, and show the time
    the nightly figures were computed (brief story 69, STORY-008).

### Non-Functional
1. Keep list filters, page and sort in the URL, using the existing routing conventions.
2. Use server-style pagination of 20 rows per page, the existing date formatting, and catalog messages.
3. Keep application code inside `frontend/src/features/audit-log/`, apart from the OpenAPI contract and its generated outputs. Add no dependencies.

## User Stories

### STORY-001: View and filter audit log
- As an Admin, I want to view and filter the audit log of my Workspace so that I can find recorded actions.
- Acceptance:
  - AC-001.1: WHEN an Admin opens `/audit-log`, THE frontend SHALL show screen 9.2 with the columns `Date and time`, `Actor`, `Action`, `Target` and `Summary`.
  - AC-001.2: WHEN an entry has a timestamp, THE frontend SHALL display it using the existing `cells.dateTime` formatter in `Asia/Ho_Chi_Minh`.
  - AC-001.3: WHEN the Admin filters by Actor, action or date range, THE frontend SHALL send the selected filters together to the audit list query.
  - AC-001.4: WHEN a filter changes, THE frontend SHALL return to page 1 and keep the filters in the URL across reload and browser Back navigation.
  - AC-001.5: WHEN more than 20 entries match, THE frontend SHALL paginate the results in groups of 20 and retain the filters when changing pages.
  - AC-001.6: WHILE the first audit query is pending, THE frontend SHALL show the existing LoadingState.
  - AC-001.7: IF no entries match, THEN THE frontend SHALL show the existing EmptyState with MSG04.
  - AC-001.8: IF the audit query fails, THEN THE frontend SHALL show the existing ErrorState with its catalog message and a retry action that retains the filters.
  - AC-001.9: IF the signed-in user has no Admin role, THEN THE existing route guard SHALL show the forbidden screen with MSG08 without requesting audit entries.
  - AC-001.10: WHEN the frontend requests audit entries, THE frontend SHALL use a relative same-origin API path without adding a Workspace parameter or header.
  - AC-001.11: WHEN mock mode supplies audit data, THE MSW handler SHALL apply the combined filters, stable ordering and pagination to the current mock Workspace's entries before returning them.
  - AC-001.12: WHEN the Admin views the audit log, THE frontend SHALL offer read-only viewing and filtering without audit edit, delete, export or entry-detail actions.
  - AC-001.13: WHEN the Admin searches the Actor field, THE frontend SHALL send the entered email search text as the `actor` query parameter instead of requesting a user-options list.
  - AC-001.14: WHEN the Admin first opens the audit log without date filters, THE frontend SHALL request entries without a default date restriction.
  - AC-001.15: WHEN the Admin selects a valid date range, THE frontend SHALL filter from the start of the first day through the end of the last day in `Asia/Ho_Chi_Minh`, including both selected dates.
  - AC-001.16: IF a supplied date range is incomplete, malformed, reversed or contains a future date in `Asia/Ho_Chi_Minh`, THEN THE frontend SHALL show MSG39 beside the date filter and prevent an audit request using that invalid range.
  - AC-001.17: WHEN the Admin searches by Actor and selects an action, THE MSW handler SHALL match the trimmed Actor text as a case-insensitive substring of the actor email and match the selected action exactly.
  - AC-001.18: WHEN an entry is shown, THE frontend SHALL show as Target its type as "Ticket", "User", "Project", "Department", "Space", "Folder", "Wiki document", "Workspace", "Jira mapping" or "Conversation" (another type as sent), then "·" and `resourceName`; IF `resourceName` is `null`, THEN the first 8 characters of `resourceId` SHALL take its place; the full id SHALL be in a tooltip on hover and keyboard focus.

### STORY-002: Record audit entries (KAN-152)
- As an Admin, I want each review decision and each CSV import recorded once, with who did it to what and when, and
  never changed, so that the audit log can be trusted.
- Acceptance:
  - AC-002.1: WHEN a module calls `AuditService.record` inside its transaction, THE backend SHALL store one
    `audit_log_entry` row with the given `AuditAction`, target type, target id and optional details, the signed-in
    user's id as `actor_id`, their email as `actor_email` and the current UTC time as `created_at`.
  - AC-002.2: IF `record` is called outside a transaction, THEN THE backend SHALL throw and store nothing.
  - AC-002.3: IF `record` is called with no signed-in user, THEN THE backend SHALL throw and store nothing.
  - AC-002.4: WHEN the caller's transaction rolls back, THE backend SHALL keep no audit entry of it.
  - AC-002.5: IF anything tries to update, delete or truncate rows of `audit_log_entry`, THEN THE database SHALL
    reject it.
  - AC-002.6: THE new Liquibase changeset SHALL drop the unused table `audit_event` and create `audit_log_entry` with
    `audit_log_entry_id` (UUID primary key, `gen_random_uuid()`), `actor_id` (UUID, nullable), `actor_email`,
    `action` (limited to the `AuditAction` values), `target_type`, `target_id` (UUID), `details` (JSONB, nullable)
    and `created_at` (TIMESTAMPTZ), with an index on `created_at`, no `updated_at` and no `workspace_id`.
  - AC-002.7: WHEN a review decision (approve, reject or request changes) succeeds, THE backend SHALL record one
    entry per decided ticket, with action `APPROVE`, `REJECT` or `REQUEST_CHANGES`, target type `TICKET` and the
    ticket id, in the decision's transaction.
  - AC-002.8: IF a review decision is refused or fails, THEN THE backend SHALL record no audit entry for it.
  - AC-002.9: WHEN a CSV import is confirmed and succeeds, THE backend SHALL record one entry with action `IMPORT`,
    target type `PROJECT`, the Project id, and details holding the Import Batch id and the created and skipped row
    counts, in the import transaction.
  - AC-002.10: IF a CSV import is refused or fails, THEN THE backend SHALL record no `IMPORT` entry.
  - AC-002.11: THE tests of AC-002.2, AC-002.4, AC-002.5, AC-002.6, AC-002.7, AC-002.8, AC-002.9 and AC-002.10 SHALL
    run against a real PostgreSQL started by Testcontainers from `pgvector/pgvector:pg16`, with the Liquibase
    changelog applied.
  - AC-002.12: WHEN `platform` calls `TenantAuditLog.record(...)` in `runIn(workspaceId)`, THE backend SHALL store
    one `audit_log_entry` in the bound Workspace's database, in its own transaction and with no signed-in user: the given action, `actor_id` null, `actor_email` the
    given actor, target type `WORKSPACE`, target id the Workspace id, `details` the given detail and the current UTC
    time as `created_at`. This call is the exception to AC-002.2, AC-002.3 and the required signed-in actor of
    AC-002.1. (platform WP-11)
  - AC-002.13: IF the call has no bound Workspace, a bad action or actor, or fails, THEN THE backend SHALL make `TenantAuditLog.record` throw and store nothing, so that `platform` can report that the restore was
    not recorded. (platform WP-11)
  - AC-002.14: THE `AuditAction` values SHALL include `WORKSPACE_RESTORED`: in the database constraint of AC-002.6,
    in the contract's enum, and as the label "Workspace restored" in the Audit Log action filter. (platform WP-11)
  - AC-002.15: THE backend SHALL offer the `TenantAuditLog` bean in the `ops` profile, so that the start-up check of
    `platform` finds it. (platform WP-11)
  - AC-002.16: THE `AuditAction` values SHALL include `KNOWLEDGE_SOURCE_CHANGE`, in the database constraint of
    AC-002.6, in the contract's enum and as the label "Knowledge source change" in the Audit Log action filter, and
    THE target type `WIKI_SPACE` SHALL be accepted, so that the entries of wiki AC-009.16 are stored.
  - AC-002.17: THE `AuditAction` values SHALL include `SOLUTION_VERSION_CHANGE` (label "Solution version change";
    ticket-repository AC-013.17, with the step `CREATE`, `SAVE`, `SUBMIT` or `ABANDON` and both Ticket ids in
    `details`) and `UPDATE_ASSIGNED` (label "Update assigned"; ticket-review AC-018.2, with the assignee in
    `details`), in the database constraint of AC-002.6, in the contract's enum and in the Audit Log action filter,
    both with target type `TICKET`.
  - AC-002.18: THE `AuditAction` values SHALL include `SOLUTION_SUBMITTED` (label "Solution submitted"; jira-app
    AC-004.22), in the database constraint of AC-002.6, in the contract's enum and in the Audit Log action filter, with
    target type `TICKET`.
  - AC-002.19: WHEN a module calls `AuditService.recordFor` with an actor inside its transaction, THE backend SHALL
    store the entry of AC-002.1 with that actor's id and email instead of the signed-in user's; AC-002.2 applies. It is
    for a call that a Jira App user makes, which has no T-Solve session (exception to AC-002.3).

### STORY-003: Serve the audit log (KAN-152, for KAN-153)
- As an Admin, I want the Audit Log screen to show the recorded entries of my Workspace so that I can find who did
  what.
- Acceptance:
  - AC-003.1: WHEN an Admin requests `GET /api/v1/audit-events`, THE backend SHALL return the entries of the
    current Workspace's database as an `AuditEntryPage` of the contract, each with `id`, `createdAt`, `actor`
    (the actor email), `action`, `resourceType` (the target type), `resourceId` (the target id), `resourceName`
    (AC-003.10) and `summary` (`null`, except as AC-003.9 says).
  - AC-003.2: WHEN no `sort` is given, THE backend SHALL order entries by `createdAt` descending with `id` ascending
    as tie-breaker, 20 per page by default.
  - AC-003.3: WHEN an `actor` filter is given, THE backend SHALL match its trimmed text as a case-insensitive
    substring of the actor email; a blank `actor` SHALL apply no Actor restriction.
  - AC-003.4: WHEN an `action` filter is given, THE backend SHALL return only entries with exactly that action.
  - AC-003.5: WHEN `from` and `to` are given, THE backend SHALL return entries from `from` 00:00 through the end of
    `to` in `Asia/Ho_Chi_Minh`, both days included; filters SHALL combine with AND.
  - AC-003.6: IF the date pair is invalid, THEN THE backend SHALL answer 400 with `MSG39`; invalid means only one
    of `from` and `to` is given, a date is not a real `YYYY-MM-DD` day, `from` is after `to`, or a date is after
    today in `Asia/Ho_Chi_Minh` (as the MSW handler and Review History answer).
  - AC-003.7: IF another query parameter is malformed, THEN THE backend SHALL answer 400 with `MSG06`; malformed
    means an `action` that is not an `AuditAction`, a `sort` other than `createdAt` (asc or desc), or a `page` /
    `size` out of range (`page` ≥ 0, `size` 1–100).
  - AC-003.8: IF the signed-in user is not an Admin, THEN THE backend SHALL answer 403 with `MSG08` (no user: 401
    `MSG07`).
  - AC-003.9: WHEN the action of an entry is `WORKSPACE_RESTORED`, THE backend SHALL return as `summary` the text
    "Snapshot: <snapshotTime>. Consent reference: <consentRef>." with both values as stored in its `details`
    (platform AC-017.4); IF either value is missing or blank, THEN `summary` SHALL be `null`.
  - AC-003.10: WHEN the backend returns an entry, THE backend SHALL set `resourceName` to the current name of the target:
    the Ticket ID of a ticket, the full name (else the email) of a user, the Jira project key of a Project, the name of a
    Department, Space or folder, the title of a Wiki document, and the company name of the Workspace; IF the target no
    longer exists, THEN to the `name` or `title` in its `details`, else `null`; for every other target type, a chat
    conversation included, `resourceName` SHALL be `null`.

### STORY-004: Serve the knowledge dashboard figures (KAN-150)
- As a Project Manager or an Admin, I want the knowledge figures of my Department or of the whole Workspace for a
  period, so that I can manage the quality and reuse of the knowledge (UC-34, GBR-18).
- Acceptance:
  - AC-004.1: WHEN a Project Manager or an Admin sends `GET /api/v1/dashboard`, THE backend SHALL answer
    `KnowledgeDashboard` with the period, the filter options and the groups of Interface Contracts, for the period
    and scope asked, in one response.
  - AC-004.2: WHEN `from` and `to` are both absent, THE backend SHALL use the last 30 days in the Workspace's time
    zone (`WorkingHours`, stand-in `Asia/Ho_Chi_Minh`)
    (from 29 days before today through today, GBR-18) and SHALL return that period.
  - AC-004.3: IF the date pair is invalid, THEN THE backend SHALL answer 400 with MSG39; invalid means only one date
    given, a malformed date, `from` after `to`, a date after today in the Workspace's time zone, or more than 366
    days.
  - AC-004.4: WHILE the user is a Project Manager and not an Admin, THE backend SHALL count only their own Departments
    (identity ID21), or the Departments of AC-004.16 when they have none, optionally one of these
    Departments with `departmentId` and one of their Projects with `projectId`.
  - AC-004.5: IF a Project Manager's request is outside their Departments (AC-004.4), THEN THE backend SHALL answer
    403 with MSG08 (another `departmentId`, a `projectId` of another Department, or a user with no Department of their
    own and none by AC-004.16; Admins excepted).
  - AC-004.6: WHILE the user is an Admin, THE backend SHALL count the whole Workspace, or one Department with
    `departmentId`, or one Project with `projectId`. Tickets whose `project_id` matches no Project belong to no
    Department or Project and SHALL be left out of every figure, the whole Workspace included.
  - AC-004.7: IF `departmentId` or `projectId` is not a UUID, THEN THE backend SHALL answer 400 with MSG06; IF it
    names no Department or Project, THEN 404 with MSG04 to an Admin and 403 with MSG08 to a Project Manager (checked
    against their own Departments first, so the answer does not tell whether another Department's id exists); IF a
    user sends a `projectId` they may see whose Project is not in the
    given `departmentId`, THEN 400 with MSG06.
  - AC-004.8: THE backend SHALL return as Solution outcomes, for the period and scope: the APPROVED, REJECTED and
    CHANGES_REQUESTED review decisions on tickets of source Solution Form or Update (ticket-review AC-016.1), plus as
    approved the tickets imported or created manually in the period (source Jira import, CSV or Manual, by
    `created_at`; a ticket of source Update is never counted this way); the same per day (every day of the period, zeros
    included) and per Project; the approval rate (approved / all three, null when zero); and the current numbers of
    Pending review and Expired tickets of the scope.
  - AC-004.9: THE backend SHALL return as Knowledge coverage the current numbers of Published tickets and of all
    tickets of the scope, the Published share (null when there is no ticket), and the same per Department; "all
    tickets" leaves out tickets whose `project_id` matches no Project (AC-004.6).
  - AC-004.10: THE backend SHALL return as Reuse & feedback the Helpful and Not helpful feedback given in the period
    (by the time of each user's latest rating, `ticket_feedback.updated_at`) on tickets of the scope, the helpful
    rate (null when none), and the 5 highest and the 5 lowest rated tickets by helpful rate among the tickets with
    feedback in the period (ties: more feedback first, then title); the 5 lowest SHALL leave out the tickets already
    among the 5 highest.
  - AC-004.11 (replaced 2026-12-06 by AC-006.15, DA10): THE backend SHALL return as Knowledge gaps the 10 most frequent searches of the period with no result
    (query trimmed and grouped case-insensitively, every channel) and the number and the 10 most frequent questions
    of Knowledge Chatbot answers with outcome `NO_SOURCE` in the period; a Department scope counts by the asker's
    Department (`search_log.department_id`, `app_user.department_id` for the Chatbot and, for a question asked on the Jira App's Ask T-Solve page, which has no user, the Department of its `chatbot_answer.project_id`); `projectId` does not apply.
  - AC-004.12 (replaced 2026-12-06 by AC-006.2 to AC-006.6, DA10): THE backend SHALL return as Suggestion results the suggestions posted in Jira in the period (by
    `commented_at`) for Projects of the scope, how many of them the reporter answered YES, and the solved share
    (null when none).
  - AC-004.13: THE backend SHALL return as filter options the Departments and the Projects the user may choose:
    every active Department and Project for an Admin, the user's Departments (AC-004.4) and their Projects for a
    Project Manager.
  - AC-004.14: IF the user has neither the Project Manager nor the Admin role, THEN THE backend SHALL answer 403 with
    MSG08; with no web session, 401 with MSG07.
  - AC-004.15: THE backend SHALL only read, SHALL accept no Workspace parameter or header, and SHALL write no question
    or query text to the application log.
  - AC-004.16: WHILE a Project Manager has no Department of their own, THE backend SHALL take as their Departments the
    Departments of the Active Projects in which they are Project Manager (`project_membership`).

### STORY-005: Knowledge Dashboard page (KAN-151)
- As a Project Manager or an Admin, I want the figures of STORY-004 as charts with a period and a Department filter,
  so that I can see trends at a glance (UC-34, screen 9.1).
- Acceptance:
  - AC-005.1: WHEN a Project Manager or an Admin opens `/knowledge-dashboard`, THE web app SHALL show screen 9.1 with
    the sections Solution outcomes, Knowledge coverage, Reuse & feedback, Knowledge gaps, Issue Assist and Chatbot,
    filled from one `getKnowledgeDashboard` request.
  - AC-005.2: THE web app SHALL offer the periods Last 7 days, Last 30 days (default), Last 90 days and a custom
    range, and SHALL request the figures again with `from` and `to` when the period changes.
  - AC-005.3: IF a custom range is incomplete, reversed, in the future or longer than 366 days, THEN THE web app SHALL
    show MSG39 beside the period and SHALL not send a request with it.
  - AC-005.4: WHERE the user is an Admin, THE web app SHALL offer All Departments (default) or one Department, and a
    Project of the chosen Department; WHERE the user is a Project Manager only, THE web app SHALL show their
    Department fixed and offer its Projects when the response holds one Department, or, when it holds several, offer the
    choices of an Admin over the Departments and Projects of the response; the options come from the response (AC-004.13).
  - AC-005.5: THE web app SHALL keep the period, the dates, the Department and the Project in the URL, so they stay
    across reload and browser Back.
  - AC-005.6: THE web app SHALL draw the outcomes per day as the stacked columns of one chart 120 px high, with the values in
    a table under "Show data", the outcomes per Project as bars, the approval, helpful and
    Published shares and the rates of STORY-008 as progress bars, the totals as statistics, and the top and bottom 5
    tickets and the thresholds per Project as tables, using antd and CSS only (no new npm dependency).
  - AC-005.7: WHILE the request is pending, THE web app SHALL show the existing LoadingState; IF it fails, THEN THE
    web app SHALL show the existing ErrorState (MSG06) with a retry that keeps the filters.
  - AC-005.8: IF a section has nothing to show for the period, THEN THE web app SHALL show MSG04 in that section.
  - AC-005.9: WHERE the user is a Project Manager, THE web app SHALL open the Ticket Detail when a ticket of the top or
    bottom 5 is clicked; for an Admin who is not a Project Manager the tickets are not links.
  - AC-005.10: WHEN mock mode is on, THE feature's MSW handler SHALL answer `getKnowledgeDashboard` with data for
    every section, the requested period and 400 MSG39 for an invalid range; with `VITE_API_MOCKING=false` the page
    SHALL work against the real backend with no change in the feature other than its `mocks/` folder.
  - AC-005.11: WHERE a Project is chosen, THE web app SHALL say in the Knowledge gaps section that its
    figure counts the whole Department, or, when no Department is chosen, the whole Workspace for an Admin and all
    Departments available to the user for a Project Manager (AC-004.4, AC-004.16, AC-006.15).

### STORY-006: Serve the Issue Assist and redesign figures (KAN-505)
- As a Project Manager or an Admin, I want to see what Issue Assist did, how much time it saved and how well the
  knowledge answers, with every number broken into its parts, so that I can prove T-Solve reduces work and the
  numbers cannot be inflated (brief stories 65–68).
- Acceptance:
  - AC-006.1: THE backend SHALL return every rate of the `issueAssist` and `chatbot` groups as a `Rate` with its `numerator`, its `denominator` and its `value` (numerator ÷ denominator, null when the denominator is 0).
  - AC-006.2: THE backend SHALL count as Issues with an Automatic comment the Issues of Projects of the scope whose Automatic comment was posted in the period (by the comment time in the Workspace's time zone, AC-004.2), each with its tracker outcome at the time of the request (DA3).
  - AC-006.3: THE backend SHALL return, over the Issues with an Automatic comment, the rates solved automatically (outcome SOLVED_AUTOMATICALLY), Closed for no response (CLOSED_NO_RESPONSE), handed to a person (HANDED_TO_PERSON or REOPENED) and waiting (WAITING_FOR_REPORTER), whose four numerators add up to their common denominator.
  - AC-006.4: THE backend SHALL return the suggestion accuracy over the Issues with an Automatic comment: numerator the Issues whose Reporter answered Solved and whose outcome is not REOPENED, denominator the Issues whose Reporter answered Solved or I need a person (DA4).
  - AC-006.5: THE backend SHALL return the coverage: numerator the new Issues of Projects of the scope created in the period (by the time the tracker recorded them) that triage classified Simple, denominator the same new Issues except those classified Complex with the reason ASSIST_OFF (DA5).
  - AC-006.6: THE backend SHALL return for each Project of the scope its current confidence threshold (`AssistSettings`) and the threshold changes of the period, oldest first, each with its time, old and new value (`AssistSettingsHistory`); WHILE `project-integration` provides no history, THE stand-in SHALL answer no change, and a Project with no threshold SHALL show `SUGGESTION_MIN_SIMILARITY`.
  - AC-006.7: THE backend SHALL return as `mttrHours` the mean of resolved − created, counted in the Workspace's current Working hours (`WorkingHours`), over the Issues of Projects of the scope whose resolved time in the read model (STORY-007) falls in the period, leaving out Issues whose tracker outcome is CLOSED_NO_RESPONSE, in hours with one decimal, null when there is none (DA7).
  - AC-006.8: THE backend SHALL take as a Project's baseline the Issues of that Project resolved in the 3 months before the time Issue Assist was first turned on for it (`AssistSettingsHistory`), leaving out CLOSED_NO_RESPONSE, and SHALL return as `baselineMttrHours` the mean of resolved − created in Working hours over the baseline Issues of all Projects of the scope that have a baseline (DA8).
  - AC-006.9: IF a Project was never turned on or has fewer than 10 baseline Issues, THEN THE backend SHALL treat it as having no baseline; IF no Project of the scope has a baseline, THEN THE backend SHALL return `baselineStatus` NOT_ENOUGH_DATA and null `baselineMttrHours`, `mttrReduction` and `hoursSaved`; otherwise `baselineStatus` SHALL be AVAILABLE.
  - AC-006.10: THE backend SHALL return `mttrReduction` = (baseline − current) ÷ baseline, where baseline is `baselineMttrHours` and current is the mean of AC-006.7 over the Projects of the scope that have a baseline only; it MAY be negative and SHALL be null when either mean is null.
  - AC-006.11: THE backend SHALL return `hoursSaved` = the sum, over the Projects of the scope that have a baseline, of that Project's Issues solved automatically in the period (AC-006.3) × that Project's own baseline MTTR, in hours with one decimal.
  - AC-006.12: THE backend SHALL return the number of Issues behind each MTTR figure (`resolvedIssues`, `baselineIssues`) and the Projects of the scope that have no baseline, so that the page can show what each figure counts.
  - AC-006.13: THE backend SHALL return the Chatbot deflection from the daily counts of STORY-007 for the days of the period up to `countedThrough` (the latest counted day): numerator the deflected conversations, denominator the conversations with a question, of the whole Workspace for every caller and scope; `departmentId` and `projectId` SHALL not apply (DA9).
  - AC-006.14: THE backend SHALL return as `needsUpdate` the current number of Solutions in Needs update of the scope, next to `pendingReview` and `expired` (DA10).
  - AC-006.15: THE backend SHALL return as `knowledgeGaps.openTopics` the number of open Knowledge gap topics of the Departments of the scope from `KnowledgeGapTopics`; `projectId` SHALL not apply; WHILE `knowledge-gap` provides none, THE stand-in SHALL answer null.
  - AC-006.16: THE backend SHALL return `freshness` with `lastSuccessAt` (the start time of the latest successful run of the STORY-007 job, null when none) and `lastRunFailed` (true when the latest run failed).
  - AC-006.17: IF no run of the STORY-007 job has succeeded yet, THEN THE backend SHALL return null `mttrHours`, baseline figures, `hoursSaved`, `countedThrough` and deflection value, with `baselineStatus` NOT_ENOUGH_DATA.
  - AC-006.18: THE backend SHALL apply to these groups the period, scope, validation, access and logging rules of AC-004.2 to AC-004.7, AC-004.14 and AC-004.15 unchanged, and SHALL write nothing while answering.
  - AC-006.19: IF a port of another module fails while the figures are computed, THEN THE backend SHALL answer 500 with MSG06 and return no partial figures.
  - AC-006.20: THE backend SHALL return `resolverUse`, a `Rate` over the Issues of Projects of the scope whose tracker outcome is HANDED_TO_PERSON or REOPENED, whose suggestion result has a suggested Solution (`bestTicketId` not null) and whose resolved time in the read model (STORY-007) falls in the period: numerator the Issues that `SolutionUses` records as solved with that same suggested Ticket, denominator all of them (DA13).
  - AC-006.21: WHILE no module provides `SolutionUses` (its stand-in answers that it is unavailable), THE backend SHALL return `resolverUse` null.

### STORY-007: Keep the nightly read model (KAN-505)
- As a Project Manager or an Admin, I want MTTR and the Chatbot deflection computed from data T-Solve keeps, so that
  they do not depend on Jira at request time and do not change when conversations are deleted (DA6, DA9).
- Acceptance:
  - AC-007.1: THE backend SHALL register a nightly recurring tenant job on the `worker` module that refreshes the dashboard read model of each Workspace once a night and records each run's start time and whether it succeeded.
  - AC-007.2: WHEN the job runs, THE job SHALL read, for each ACTIVE Project, through the tracker port `TrackerIssueHistory`, the Issues created or resolved since the start of the Project's previous successful run (the overlap is read again) and SHALL store per issue key the Project, the created time, the resolved time and the Reporter's Jira accountId, replacing the stored row of the same key.
  - AC-007.3: WHEN a Project has no stored Issue yet, THE job SHALL first read its Issues created or resolved from 366 days before today, or from 3 months before Issue Assist was first turned on for it when that is earlier.
  - AC-007.4: THE job SHALL take as the resolved time the Jira resolution date, or, when it is empty and the Issue is in the Done status category, the time of the last status category change; an Issue that is no longer in the Done status category SHALL have no resolved time.
  - AC-007.5: WHEN the job runs, THE job SHALL count each day from the day after the latest counted day (on the first run, 30 days before today) through 3 days before today, in the Workspace's time zone (AC-004.2), and store per day the conversations whose first question was on that day and the deflected ones among them (DA9).
  - AC-007.6: THE job SHALL count a web conversation (`chat_session`) as a conversation with a question when it has at least one `ANSWERED` or `NO_SOURCE` answer, and as deflected when at least one of its answers is rated Helpful and the read model holds no Issue reported by the asker's linked Jira account (`jira_account_links`) created within 3 days after the conversation's last question; an asker with no linked Jira account SHALL count as having reported no Issue.
  - AC-007.7: THE job SHALL count a day only once, and SHALL leave out the Jira App's Ask T-Solve answers, which belong to no conversation; THE counts stored per Department before KAN-676 SHALL stay and be added up per day.
  - AC-007.8: IF the tracker read fails for a Project, THEN THE job SHALL keep that Project's stored rows unchanged, record the run as failed and read the Project again from its previous successful run at the next run; IF the job fails as a whole, THEN THE worker SHALL retry it as other tenant jobs and the read model SHALL stay as it was.
  - AC-007.9: THE read model tables SHALL be written only by this job, SHALL hold no question, answer or Issue text, and the job's logs SHALL carry only Project keys, counts, the run outcome and HTTP status, never a Jira accountId or a question.
  - AC-007.10: WHILE the Workspace is Suspended, THE job SHALL skip that Workspace and record no run, so that the next run reads from the previous successful run.

### STORY-008: Show the redesign figures with their formulas (KAN-505)
- As a Project Manager or an Admin, I want the formula shown beside each number, with its parts and the time it was
  computed, so that the numbers are transparent (brief story 69).
- Acceptance:
  - AC-008.1: WHEN the figures are loaded, THE web app SHALL show in the Issue Assist section the rates solved automatically, Closed for no response, handed to a person and waiting, the suggestion accuracy, the coverage with each Project's threshold and threshold changes, MTTR, baseline MTTR, MTTR reduction and waiting time avoided, and in the Chatbot section the deflection rate.
  - AC-008.2: THE web app SHALL show beside every rate its numerator ÷ denominator, and beside MTTR, baseline MTTR, MTTR reduction and waiting time avoided the number of Issues they count (AC-006.12); THE web app SHALL list under the cards, in one collapsible list "How these are calculated", the formula text from the frontend catalog (Interface Contracts, "Formulas") of every rate and figure the cards show.
  - AC-008.3: THE web app SHALL show the current numbers of Solutions in Pending review, Expired and Needs update together, and the number of open Knowledge gap topics in the Knowledge gaps section.
  - AC-008.4: IF `baselineStatus` is NOT_ENOUGH_DATA, THEN THE web app SHALL show MSG_NEW_DASHBOARD_1 in place of baseline MTTR, MTTR reduction and waiting time avoided, and SHALL list the Projects of the scope with no baseline.
  - AC-008.5: THE web app SHALL show above the figures, once, MSG_NEW_DASHBOARD_2 with `lastSuccessAt`, and beside the deflection the day `countedThrough` with the note that the last 3 days are not counted yet.
  - AC-008.6: IF `lastRunFailed` is true, THEN THE web app SHALL keep showing the figures of the latest successful run and show the warning MSG_NEW_DASHBOARD_3.
  - AC-008.7: IF `lastSuccessAt` is null, THEN THE web app SHALL show MSG_NEW_DASHBOARD_4 in place of MTTR, the baseline figures, waiting time avoided and the deflection.
  - AC-008.8: IF a rate's value is null or `knowledgeGaps.openTopics` is null, THEN THE web app SHALL show MSG04 in its place with no formula parts.
  - AC-008.9: THE web app SHALL show a negative MTTR reduction as an increase of the mean time to resolve, with the same formula.
  - AC-008.10: WHEN mock mode is on, THE feature's MSW handler SHALL answer the new groups for every section, including a scope with NOT_ENOUGH_DATA, a failed latest run and no run yet.
  - AC-008.11: THE web app SHALL show in the Issue Assist section the Resolver use of suggestions rate with its formula and its numerator ÷ denominator (AC-008.2); IF `resolverUse` is null, THEN THE web app SHALL show MSG04 in its place with no formula parts.
  - AC-008.12: THE web app SHALL label the deflection "Whole company" in the Chatbot section.

## Out of Scope
- Frontend changes: the screen of STORY-001 already calls the contract; it reads the backend once mocks are off.
- Auditing user/role, permission, Department, publish/unpublish, delete and Jira configuration changes: no backend
  writes them yet; each adds its `AuditService.record` call when it is built.
- `summary` text of any action but `WORKSPACE_RESTORED` (AC-003.9): no SRS message defines it, so the backend
  returns `null`.
- Production tenant isolation beyond "one database per Workspace" (ADR-0002): the read uses the request's database.
- Dashboard (STORY-004, STORY-005): the number of ticket views (no view is recorded yet; needs a counter on the
  Ticket Detail, user 09/11), triage classes and routing (`suggestion_result` has neither), opening a filtered
  Ticket List from an outcome number. Greetings and refused questions need no dashboard change: chatbot KAN-243
  stores them as `GREETING`, `OFF_TOPIC` or `INJECTION`, never `NO_SOURCE`, so the gaps leave them out.
- A chart npm dependency (user 09/11: antd and CSS only).
- Issue Assist figures (STORY-006..008): recording which existing Solution an Issue was solved with (brief story 31,
  `jira-app` and `ticket-repository`; DA13 only reads it). Holidays in Working
  hours (brief Out of Scope) and a history of the Working hours setting: past figures use the current setting.
  Recounting a Chatbot day after a later rating change (a counted day is final). The Jira App's Ask T-Solve answers
  in the deflection. Searches with no result as a Knowledge gap (brief Out of Scope; DA10 drops them here). The list
  of Knowledge gap topics and assigning them (`knowledge-gap`). Opening a filtered Issue Assist list from a number.
  Triage's suggestion accuracy at each threshold on Project Detail (triage STORY-010), which this page does not
  repeat.
- Popup 9.3 Audit Entry Detail, removed by D18/CR-15 and fe-foundation AC-005.2.
- The keyword filter mentioned by the older SRS field table: this slice follows KAN-153's three requested filters.
- Claiming that MSW or frontend routing enforces authorization or Workspace isolation on the real server.

## Interface Contracts

### Exposed by this module
Screen 9.2 uses the existing Admin-only `/audit-log` route.

The API below started as a frontend proposal (STORY-001, MSW); STORY-003 implements it in the backend
(`vn.tsolve.analytics`), unchanged apart from the contract's description text.

`GET /api/v1/audit-events` (`operationId: getAuditEvents`, tag `audit-log`):

| Property | Shape |
|----------|-------|
| Entry | `id` UUID; `createdAt` UTC timestamp; `actor` email; `action` AuditAction; `resourceType` string; `resourceId` UUID; `resourceName` nullable string; `summary` nullable string |
| Page | `{ content: AuditEntry[], page: { size, number, totalElements, totalPages } }`, matching the existing Spring-style page schema |
| Paging | Existing `page` (zero-based), `size` and `sort` parameters; default `createdAt,desc` with id as a stable tie-breaker |
| Actor filter | Optional `actor` string: trim surrounding whitespace and match a case-insensitive substring of actor email; empty means no Actor restriction; no user-options endpoint |
| Action filter | Optional `action` AuditAction value, matched exactly; absent means all actions |
| Date filter | Optional paired `from` and `to` calendar dates in `YYYY-MM-DD`; absent means no date restriction |
| Errors | Existing ProblemDetail response; unauthenticated 401/MSG07, forbidden 403/MSG08, unexpected failures MSG06 |
| Workspace | Resolved from the request host; never selected by a query parameter or a custom header |

AuditAction values reuse be-foundation AC-004.1: `APPROVE`, `REJECT`, `REQUEST_CHANGES`, `PUBLISH`,
`UNPUBLISH`, `IMPORT`, `DELETE`, `ROLE_CHANGE`, `PERMISSION_CHANGE`, `TRACKER_CONFIGURATION_CHANGE`,
`WORKSPACE_RESTORED` (AC-002.14, platform WP-11), `KNOWLEDGE_SOURCE_CHANGE` (AC-002.16, wiki AC-009.16),
`SOLUTION_VERSION_CHANGE` and `UPDATE_ASSIGNED` (AC-002.17), `SOLUTION_SUBMITTED` (AC-002.18, jira-app AC-004.22).
`Target` displays the readable resource type and the name, or the start of the id (AC-001.18); it does not navigate to another feature.
`summary` is an optional read-model field for the SRS Summary column, not a proposed database migration.

### Filter behavior

The Actor field is a text search, selected by the user on 2026-10-31. Submitting a blank or whitespace-only
Actor value clears that restriction. Action choices use the AuditAction values above with readable labels.
Filters combine with AND. No matching rows is a successful empty page, not an error.

The date filter has no default restriction, selected by the user on 2026-10-31. Clearing the range removes
both parameters together. A selected range must have both dates, `from <= to`, and neither date after today
in `Asia/Ho_Chi_Minh`. For matching, interpret the lower bound as `from` at 00:00:00 +07:00 and the exclusive
upper bound as the day after `to` at 00:00:00 +07:00. This includes the entire final day, including timestamps
with fractional seconds. The frontend retains invalid URL date values for correction and shows MSG39 rather
than silently making an unfiltered request. The MSW handler returns 400/MSG39 for invalid date parameters.

The date controls disallow future dates; URL validation also enforces this rule. Dates in the URL are calendar
dates, not UTC timestamps, so browser timezone changes do not move the requested days.

### Audit writer (STORY-002)

`vn.tsolve.common.audit.AuditService` — `record(AuditAction action, String targetType, UUID targetId)` and
`record(AuditAction action, String targetType, UUID targetId, Map<String, Object> details)`. It sits in `common`
so that every module can call it without depending on `analytics` (which will read other modules for the
dashboard). It joins the caller's transaction (no own transaction) and takes the actor from the signed-in
`TSolveUser`. Target types used now: `TICKET`, `PROJECT`, `WORKSPACE` (AC-002.12), `WIKI_SPACE` (AC-002.16). This replaces be-foundation STORY-004 (`audit_events`,
`TenantContext`), which predates the database-per-Workspace decision; retiring that story is a follow-up.

Table `audit_log_entry` (from the team DDL `database/02_tenant.sql`, adapted): UUID key as every tenant table;
`actor_email` added because the screen shows the email and it stays readable after the user leaves; the team
DDL's single `target` split into `target_type` + `target_id` to match the contract's `resourceType` /
`resourceId`; `actor_id` has no foreign key, because dev and Keycloak users are not always in `app_user` yet.
Append-only: a trigger refuses UPDATE, DELETE and TRUNCATE.

`vn.tsolve.platform.service.TenantAuditLog` — `record(String action, String actor, Map<String, Object> detail)`,
declared by `platform` and implemented by this module (AC-002.12 to AC-002.15, platform WP-11). `platform` calls it
with the action `WORKSPACE_RESTORED`, the actor `ops-script:<os user>` and a detail holding the snapshot time and the
consent reference. Unlike `AuditService`, it opens its own transaction, needs no signed-in user and runs in the `ops`
profile. `detail` is stored in `details` (JSONB) like `AuditService`. The actor is shown as given in the `Actor`
column and found by the Actor search; the entry's target is the `WORKSPACE` and its id.

### Knowledge dashboard (STORY-004, STORY-005)

Screen 9.1 uses the existing `/knowledge-dashboard` route (`PROJECT_MANAGER`, `ADMIN`).

`GET /api/v1/dashboard` (`operationId: getKnowledgeDashboard`, tag `dashboard`), read only, in `vn.tsolve.analytics`:

| Parameter | Shape |
|-----------|-------|
| `from`, `to` | Optional pair of calendar dates `YYYY-MM-DD` (the Workspace's time zone, `WorkingHours`), inclusive; absent → last 30 days |
| `departmentId` | Optional Department `public_id` (UUID); Admin only, a Project Manager may send only their own |
| `projectId` | Optional Project `public_id` (UUID) inside the chosen scope |

`KnowledgeDashboard` (every count an integer, every rate a number 0..1 or null):

```yaml
period:    { from: date, to: date }
options:
  departments: [{ departmentId: uuid, name: string }]
  projects:    [{ projectId: uuid, name: string, departmentId: uuid }]   # name = Jira project key
outcomes:
  approved, rejected, changesRequested, approvalRate, pendingReview, expired, needsUpdate   # needsUpdate: AC-006.14
  perDay:     [{ date, approved, rejected, changesRequested }]           # every day of the period
  perProject: [{ projectId, name, approved, rejected, changesRequested }]
coverage:
  publishedTickets, allTickets, publishedShare
  perDepartment: [{ departmentId, name, publishedTickets, allTickets, publishedShare }]
feedback:
  helpful, notHelpful, helpfulRate
  topRated, lowestRated: [{ ticketId: uuid, title, helpful, notHelpful, helpfulRate }]   # at most 5 each
knowledgeGaps:                               # replaces `gaps` (AC-004.11 replaced, AC-006.15)
  openTopics: count | null
issueAssist:                                 # replaces `suggestions` (AC-004.12 replaced, STORY-006)
  withAutomaticComment: count
  solvedAutomatically, closedNoResponse, handedToPerson, waiting: Rate
  accuracy, coverage: Rate
  resolverUse: Rate | null                  # AC-006.20; null until `SolutionUses` exists (AC-006.21)
  thresholds: [{ projectId, name, threshold: number,
                 changes: [{ at: datetime, from: number, to: number }] }]   # changes of the period, oldest first
  mttrHours: number | null
  resolvedIssues: count
  baselineStatus: AVAILABLE | NOT_ENOUGH_DATA
  baselineMttrHours: number | null
  baselineIssues: count
  mttrReduction: number | null              # may be negative
  hoursSaved: number | null
  projectsWithoutBaseline: [{ projectId, name }]
chatbot:
  deflection: Rate
  countedThrough: date | null
freshness:
  lastSuccessAt: datetime | null
  lastRunFailed: boolean
```

`Rate` = `{ numerator: integer, denominator: integer, value: number 0..1 | null }` (null when the denominator is 0).

Errors: 400 MSG39 (date range), 400 MSG06 (malformed id, or a `projectId` outside the given `departmentId`), 401 MSG07, 403 MSG08 (a Project Manager outside their Departments, unknown ids included), 404 MSG04 (unknown id, Admin only).

### Formulas (STORY-008, DA11)

The formula texts are entries of the feature's frontend catalog; the page shows each beside its number together with
the real numerator ÷ denominator (or the Issue counts for the MTTR figures).

| Number | Formula shown |
|--------|---------------|
| Solved automatically | Issues solved by the Reporter's "Solved" and not reopened ÷ Issues with an Automatic comment |
| Closed for no response | Issues Closed for no response ÷ Issues with an Automatic comment |
| Handed to a person | Issues handed to a person or reopened ÷ Issues with an Automatic comment |
| Waiting | Issues still waiting for the Reporter ÷ Issues with an Automatic comment |
| Suggestion accuracy | Answered "Solved" and not reopened ÷ answered "Solved" or "I need a person" |
| Coverage | New Issues that were Simple ÷ new Issues with Issue Assist on |
| Resolver use of suggestions | Issues handed to a person that the Resolver solved with the suggested Solution ÷ Issues handed to a person with a suggested Solution, resolved in the period |
| MTTR | Mean of (resolved − created) in Working hours, Issues resolved in the period, Closed for no response left out |
| Baseline MTTR | The same over the 3 months before Issue Assist was first turned on, same Project (at least 10 Issues) |
| MTTR reduction | (baseline MTTR − MTTR) ÷ baseline MTTR |
| Waiting time avoided (`hoursSaved`) | Issues solved automatically × baseline MTTR, per Project: the Working hours these Issues would have stayed open, not hours of work |
| Chatbot deflection | Conversations with an answer rated Helpful and no Issue from the asker within 3 days ÷ conversations with a question |

### Messages (STORY-008; catalog entries proposed to fe-foundation)

| Id | Meaning |
|----|---------|
| MSG_NEW_DASHBOARD_1 | Not enough data: fewer than 10 resolved Issues in the 3 months before Issue Assist was turned on. |
| MSG_NEW_DASHBOARD_2 | Figures from Jira and the Chatbot as of <the time of the latest successful run>. |
| MSG_NEW_DASHBOARD_3 | The last update of these figures failed; the figures shown are from <the time of the latest successful run>. |
| MSG_NEW_DASHBOARD_4 | These figures are computed every night and are not available yet. |

### Read model (STORY-007)

Tables of the Workspace database written only by the nightly job (`vn.tsolve.analytics`): the Jira Issues of active
Projects (issue key, Project, created time, resolved time, the Reporter's Jira accountId), the daily Chatbot counts
(day, conversations with a question, deflected conversations) and the job runs (start time, Project,
succeeded). No question, answer or Issue text. The column layout is decided in the design.

### Required from other modules
- fe-foundation: session/role guard, same-origin API transport, global session/site errors, list URL state,
  DataTable, loading/error/empty states, catalog and date formatter.
- be-foundation: `TSolveUser`, `Roles.ADMIN`, `@PreAuthorize`, `GlobalExceptionHandler` (MSG06/07/08/39).
- ticket-review and import-ticket-list: `TicketDecisionServiceImpl.decide` and `ImportConfirmServiceImpl.confirm`
  each call `AuditService.record` on success (STORY-002).
- platform: the port interface `TenantAuditLog`, `TenantContext.runIn(workspaceId)` and the `ops` profile (platform
  Task 35), which calls `TenantAuditLog.record("WORKSPACE_RESTORED", actor, detail)` after a restore (platform WP-11).

Change 2026-12-06 (STORY-006..008). Read-only SQL reads, as STORY-004 does, unless a port is named; ports are
declared with a stand-in until their owner provides them.

| Owner | Needed | Stand-in |
|-------|--------|----------|
| `tracker` | The suggestion result of each Issue: Project, the time it was recorded, the Automatic comment time, the Reporter's answer, the outcome (TR8) | — (its tables) |
| `tracker` | New port `TrackerIssueHistory.issues(projectKey, since)`: the Issues of a Jira project created or resolved since a time, each with key, created time, resolution date, status category, last status category change time and the Reporter's accountId (STORY-007) | none: the job records a failed run |
| `triage` | The classification and Complex reason of each new Issue (`IssueSuggestion`, triage AC-007.1) | — |
| `project-integration` | `AssistSettings(projectId)` (the threshold) and new `AssistSettingsHistory(projectId)`: the time Issue Assist was first turned on, and the threshold changes with time, old and new value | triage's stand-in for the threshold; no history (no baseline, no change) |
| `workspace` | `WorkingHours` of the Workspace (as tracker TR4) and its time zone for the dashboard's days (AC-004.2) | 08:00–17:00 Mon–Fri Asia/Ho_Chi_Minh |
| `ticket-repository` | The Needs update status of a Solution (ADR-0004) | — |
| `knowledge-gap` | New port `KnowledgeGapTopics.openCount(departmentIds)` | null |
| `ticket-repository` (recorded by `jira-app` AC-004.14 "Solved with an existing Solution") | Port `SolutionUses.forIssues(issueKeys)` (ticket-repository STORY-014): for each Issue solved with an existing Solution (brief story 31), the Ticket chosen, the Resolver and the time (DA13) | unavailable: `resolverUse` null (AC-006.21) |
| `chatbot` | `chat_session`, `chatbot_answer` outcome and rating (STORY-013, STORY-008 there) | — |
| `identity` | `jira_account_links`: the Jira accountId linked to a T-Solve account (identity ID15) | — |
| `worker` | A nightly recurring tenant job with retries (as JOB-02) | — |

### Proposed shared changes (for the PO; not edited in this work package)
- knowledge-gap (WP-13): expose `KnowledgeGapTopics.openCount(departmentIds)`.
- fe-foundation: catalog entries MSG_NEW_DASHBOARD_1 to MSG_NEW_DASHBOARD_4 (System Messages).
- Brief `issue-assist-redesign.md`, "Dashboard formulas": handed to a person counts the outcomes HANDED_TO_PERSON and
  REOPENED (not only the "I need a person" answer); MTTR leaves out Closed for no response; coverage counts new
  Issues with Issue Assist on; the baseline needs at least 10 Issues (DA3, DA5, DA7, DA8). The "shared event table"
  wording is already proposed by WP-14 (notification N1).

## Sources
- SRS v3460 III.9.1 Knowledge Dashboard field table, UC-34, GBR-18; Jira KAN-150, KAN-151 (read 09/11); user
  decisions 09/11 in chat (five groups without ticket views, one endpoint, gaps by the asker's Department, no chart
  dependency).
- Jira KAN-153, read from the authenticated Jira page on 2026-10-31.
- User decisions in this chat: frontend only; MSW with a proposed OpenAPI contract; Actor email text search;
  no default date range, inclusive Vietnam-time boundaries and no future dates.
- SRS v3460, III.9.2 field table: Filters and Log table; later D18/CR-15 overrides the obsolete popup.
- `harnessclaude/artifacts/03-modules/be-foundation/spec.md`, STORY-004.
- `frontend/guidelines/05-react-components.md`, `06-data-layer.md`, `07-ui-and-styling.md`, `10-testing.md`.
- Jira KAN-152 (read 07/11) and its 03/11 comment; `backend/AGENTS.md` §5 Audit; team DDL `database/02_tenant.sql`
  (`audit_log_entry`); user decisions 07/11 in this chat (scope, table, read API, be-foundation note).
- Brief `02-discovery/issue-assist-redesign.md` (stories 65–69, "Dashboard formulas"), handoff
  `issue-assist-spec-handoff.md` WP-06, glossary, ADR-0004; the approved specs of tracker (TR3–TR8, STORY-016..021),
  triage (STORY-006..010), notification (N1); the WP-05 chatbot spec (KAN-504); user decisions 06/12 (DA1–DA12); user decisions 07/12 (DA13).

## Definition of Done
- [ ] All clarification markers resolved and the current spec approved through sdd.ts.
- [ ] Design and iteration-scoped task list reviewed before implementation.
- [ ] Each acceptance criterion has a behavior test whose name starts with its AC id; module trace passes.
- [ ] MSW tests cover matching/nonmatching filters, paging, errors/retry, Admin access and Workspace scoping.
- [ ] `npm run format:check`, `npm run lint`, `npm run typecheck`, `npm run test` and `npm run build` pass.
- [ ] A second `npm run generate:api` introduces no further generated-client differences.
- [ ] Browser verification confirms the usable audit log screen and filters.
- [ ] Report the feature, changed files, verification and proposed commit message; wait for the user before committing.
- [ ] STORY-004 and STORY-005: every criterion has a test named with its id (`…_AC_004_1`, `AC-005.1 …`);
      `sdd.ts trace dashboard-audit STORY-004 STORY-005` passes; `mvn verify` and the frontend verify pass; the page
      works with `VITE_API_MOCKING=false` against the real backend.
- [ ] STORY-006..STORY-008: every criterion has a test named with its id; `sdd.ts trace dashboard-audit STORY-006
      STORY-007 STORY-008` passes; the nightly job runs in a real tenant Workspace against a fake `TrackerIssueHistory`
      and a fixed clock.
