---
module: ticket-review
date: 2026-11-01
owner: BA
---

# Spec: ticket-review

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-24 | STORY-001, 002, 007, 016 | AC-001.3 and AC-007.3: the header box selects the page shown; all pages are a separate step "Select all N". New AC-002.6: the decision dialogs say how many selected tickets are on other pages. AC-016.5: the Approve dialog explains the Department scope | Independent system review: one tick selected 58 tickets on 3 pages, and Approve or the final Reject then covered tickets nobody had seen. User decision 24/12 |
| 2026-12-18 | STORY-010 | AC-010.1 reworded: a Ticket of source Update gets no `jiraIssueKey`, so its Reject and Request Changes emails carry only "Open in T-Solve" (notification AC-005.10) | `02-discovery/spec-open-points-2026-12-16.vi.md` A3: the new version is fixed on the web (ticket-repository AC-013.18, D56); "Update in Jira" led to an issue whose panel cannot open it. User decision 18/12 |
| 2026-12-09 | STORY-020 | AC-020.4: the notice covers Pending review tickets due after today and at most `REVIEW_DEADLINE_NOTICE_DAYS` working days away, instead of exactly that many; the event key still tells a Ticket once per due date | Review of PR #464: under the exact reading a ticket whose review range is shorter than N, or a night JOB-02 missed, was never told; same set for the default N = 1. Lead proposal 09/12, approved by the user |
| 2026-12-09 | STORY-002 | AC-002.3: approving one ticket opens the Approve dialog of AC-016.5 (so "Use for the whole company" is reachable for a single ticket) instead of submitting at once (the dialog asks MSG19 with a count of one); a Project Manager may still approve their own ticket | Review of PR #455; lead decision 09/12 under the user's delegation, to be approved by the user |
| 2026-12-08 | STORY-007, STORY-009, STORY-010, STORY-013, STORY-014, STORY-018, new STORY-020 | **Review notifications go through `notification`; review deadline in working days.** STORY-010 calls `NotificationService.notify` (SOLUTION_REJECTED, SOLUTION_CHANGES_REQUESTED, SOLUTION_APPROVED) instead of composing the email: AC-010.1, AC-010.3, AC-010.5, AC-010.6 reworded, AC-010.2, AC-010.4, AC-010.7–010.9 removed (now notification N3, AC-005.x). New STORY-020 (AC-020.1–020.5): SOLUTION_WAITING_REVIEW, SOLUTION_NEEDS_UPDATE, SOLUTION_UPDATE_ASSIGNED and REVIEW_DEADLINE_NEAR; D-R7 reworded. New D-R8: the review due date is the entry date in the Workspace's time zone plus `review_range` working days of `WorkingHours`; AC-007.4, AC-009.11, AC-013.3, AC-013.5, AC-014.3 reworded. AC-009.13 also returns `NEEDS_UPDATE`, `NEW_VERSION_OPEN` and `UNPUBLISHED` (jira-app AC-008.12, AC-008.13). AC-018.2 names the audit action `UPDATE_ASSIGNED` (dashboard-audit AC-002.17). Out of Scope and Required from other modules follow (`notification`, `identity` `ProjectRoles`, `workspace` `WorkingHours`, `search` `TicketFeedbackChangedEvent` / `TicketFeedbackCounts`) | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A1, A3, A7, B10, B11, D4; fixes F1, F3, F-B). STORY-010 and notification N3 both sent the Reject email; D-R7 named an event `notification` does not listen to; three readings of the deadline (brief, notification N4 and workspace: working days). Decisions logged in that file, section E (user, 08/12: fix them all) |
| 2026-12-05 | new STORY-016..019 | **Issue Assist redesign (ADR-0004).** New STORY-016 (a new version of source Update is reviewed as a Solution Form ticket; the Approve dialog can widen the Solution scope to the whole company, AC-016.1–016.7), STORY-017 (Needs update from feedback and wrong marks, AC-017.1–017.8; thresholds per Project on Project Detail, environment defaults), STORY-018 (the Needs update tab: assign the update, Still right, Withdraw, AC-018.1–018.10), STORY-019 (one Review screen with tabs, AC-019.1–019.3). Decisions D-R1–D-R7 below; Requirements 6–8, Out of Scope, Interface Contracts and Required from other modules follow. Earlier criteria unchanged | Grill session 05/12/2026 (Q10, Q29, Q30, Q33–Q38, Q42), change brief `02-discovery/issue-assist-redesign.md`, ticket-repository STORY-011..013 (approved 05/12). Module owner Phạm Tùng Dương to be told; written by the user's request |
| 2026-11-26 | STORY-010 | AC-010.8 reworded: the email button links to the ticket's Jira issue (`<Jira site>/browse/<source ticket key>`) instead of Ticket Detail on the Workspace site; no button without a usable https Jira site or a key. AC-010.7: the button reads "Open in Jira" (Reject) or "Update in Jira" (Request Changes) | Staging review (26/11): the writer edits the Solution in the Jira Solution Form, so a link to T-Solve Ticket Detail left them nowhere to act. Only Solution Form tickets are reviewed, so every reviewed ticket has a Jira issue key. Made by the user on behalf of the module owner (Phạm Tùng Dương) for the 01/12 demo |
| 2026-11-25 | STORY-015 (new) | **Backend and frontend change.** New STORY-015 AI review assist: an on-demand "AI check" on Ticket Detail of a Pending review ticket returns advisory findings (field, severity, issue, suggestion) from `LlmClient`; nothing stored; AI failure → 503 MSG_NEW_AI_REVIEW_1, decisions unaffected. Interface Contracts (new POST route), Required from other modules (ai `LlmClient`), Out of Scope and Definition of Done follow. Earlier criteria unchanged | User, 2026-11-25: the AI reads the Solution and points out what is unsound to the PM. Decisions D1–D10 in `artifacts/04-plans/ticket-review/ai-review-assist-decisions.md` |
| 2026-11-18 | STORY-014 | AC-014.1: JOB-02's run time comes from `REVIEW_EXPIRY_CRON` (default `0 0 * * *`, also when blank; an invalid value stops the start with an error naming the variable); the time zone stays Asia/Ho_Chi_Minh. AC-014.6: after the third failed attempt, overdue tickets wait for the next scheduled run instead of the next 00:00 | User 18/11 (KAN-336 branch): job schedules go in env so a customer changes them without a code change; the expiry compares due dates with today's Vietnam date, so any run time keeps the same result |
| 2026-11-14 | STORY-010 | Merge of KAN-333 and KAN-162: the branded HTML email of AC-010.2 and AC-010.7–010.9 is composed when the decision commits and queued in the worker email outbox, instead of being rendered by a job at send time (KAN-162) | PR #230 merged into main while KAN-162 was open; both changes were approved separately on 2026-11-14 |
| 2026-11-14 | STORY-010 | The review email is composed when the decision commits and queued in the worker email outbox; the per-decision review-notification job, which loaded the decision, ticket and writer at send time, is removed (KAN-162) | Worker STORY-004 adds a shared outbox so the sender never reads the business database; user chose that every email goes through it |
| 2026-11-15 | STORY-009 | New AC-009.13: the Jira App feedback endpoint `GET /api/v1/jira-app/issues/{issueKey}/review-feedback` also returns the latest Reject decision of the verified writer's Rejected Solution Form ticket, as code `REJECTED` with `manager_name` and `reason` | jira-app KAN-130 dev-site test (user, 15/11): the Jira panel was empty after a Reject, so the writer did not learn why without the email. User chose to extend this endpoint rather than add a second one in `jira-app`. To agree with the module owner (Phạm Tùng Dương) |
| 2026-11-14 | STORY-010 | The email falls back to the reviewer's email for a blank name and drops "Reviewed by" when the reviewer's account is gone (AC-010.7 reworded) (KAN-333) | Review finding on PR #230: a blank name or a deleted reviewer rendered "Reviewed by  ·" |
| 2026-11-14 | STORY-010 | The review email becomes a branded English HTML email with a plain-text part: ticket card (key, Project, title, reviewer, decision time), reason or comment, a button to Ticket Detail on the Workspace site, sender name T-Solve (AC-010.2 reworded, AC-010.7–010.9 added) | User asked for a professional-looking email once real Resend delivery worked; user chose English, a Ticket Detail button and the text "T" mark over a logo image |
| 2026-11-10 | STORY-013 | The Expired list reports and sorts by the expiry time and previous status that JOB-02 stores, keeping the derived values only for tickets without them (KAN-307) | KAN-156 shipped derived values until JOB-02 stored the real ones (KAN-157, changeset 025); user chose to keep the derived values for EXPIRED rows whose columns are null instead of a backfill changeset |
| 2026-11-08 | STORY-013 | Serve Expired tickets and send them back to the Review Queue from stored data, storing one SEND_BACK review decision per ticket and returning it in Review History (KAN-156) | KAN-158 served the Expired page from MSW only; user chose review_decision for SEND_BACK, SEND_BACK in History, derived expiry fields and project.review_range with a 3-day default |
| 2026-11-08 | STORY-014 | JOB-02 sets overdue Pending review and Changes requested tickets to Expired at 00:00 Vietnam time in every Active Workspace, through a JobRunr recurring job that fans out one tenant job per Workspace (KAN-157) | UC-33 and GBR-10; user chose the JobRunr fan-out, ticket columns plus a per-Project log line (no decision or audit row), and a 15-minute retry up to 3 attempts. STORY-012 and STORY-013 are taken by KAN-154 and KAN-156 |
| 2026-11-07 | STORY-012 | Push Review Queue changes to open Review Queue screens over SSE, signalled by a tenant database NOTIFY (KAN-154) | Jira AC asks for SSE or WebSocket; user chose PostgreSQL NOTIFY so submissions from any writer are caught |
| 2026-11-07 | STORY-011 | Serve Review History from the stored review decisions of the production Workspace (KAN-159) | Demo flow scenario 2 step 10; the merged frontend only had mocks |
| 2026-11-07 | STORY-010 | Email the writer after a committed Reject or Request Changes decision through a tenant JobRunr job (KAN-155) | Demo flow scenario 2 step 7; user chose job delivery so SMTP failure never affects the decision |
| 2026-11-07 | STORY-009 | Persist the time a ticket entered the Review Queue | Preserve the actual entry time independently of later ticket edits |
| 2026-11-06 | STORY-009 | Define the production Review backend for KAN-24 using the Workspace schema reference and UUID keys | Complete the Jira story beyond its merged frontend and mocks |
| 2026-11-01 | STORY-008 | Add KAN-159 read-only Review History frontend and proposed query/MSW contract | Continue remaining frontend work; reuse Department convention and existing decision history |
| 2026-11-01 | STORY-007 | Add KAN-158 Expired Tickets frontend, API proposal and mock send-back flow | User requested completion of FE today, one Jira branch per task; explicitly permits this branch to depend on KAN-24 |
| 2026-11-01 | STORY-001–006 | New-main frontend/MSW delivery contract for KAN-24; UUID ids, Department filter, explicit recovery and atomic mock decisions | User chose a new branch/PR from main, frontend + MSW/OpenAPI first, and Department under current guidelines; PR #26 remains separate |

## Sources and precedence

Jira KAN-24 and its KAN-137 comment inspected on 2026-11-01; frontend AGENTS/guidelines and current shared contracts; FE Lead D1/D2 and PR #26 review feedback. User decisions on this date settle scope and filter precedence. The old PR's approved backend specification is not imported as an authorization to change backend or shared infrastructure. D1 keeps multi-ticket Request Changes with one comment; D2 removes the impossible empty-Solution check and MSG20. Existing 1,000-character form limits and the previously agreed 500-ticket batch limit are retained. Production canonical Ticket integration, audit, Jira delivery and backend security remain future work.

## Decisions of the Issue Assist redesign (2026-12-05)

| # | Question | Decision |
|---|----------|----------|
| D-R1 | Is a new version (source Update, ticket-repository D46) reviewed like a Solution Form ticket | Yes, everywhere in this spec: Review Queue, Approve, Reject, Request Changes, Expired, send-back, JOB-02, emails, Jira feedback and Review History. Rejecting it returns the Ticket it replaces to Needs update in the same transaction (ticket-repository AC-013.8). |
| D-R2 | Where the Solution scope COMPANY is set | In the Approve dialog: a box "Use for the whole company", off by default, applied to every Ticket of that Approve; ignored for a Ticket whose scope is PROJECT (ticket-repository D52). |
| D-R3 | Needs update signals (ADR-0004) and their thresholds | (1) helpful rate under the helpful-rate threshold (default 0.5) with at least the minimum number of ratings (default 5); (2) at least the wrong-mark threshold (default 2) of different Ticket Resolvers marking a suggestion of it wrong within the window (default 30 days). The four thresholds are per Project: the Project Manager sets them on Project Detail (`project-integration`, port `NeedsUpdateThresholds`); the environment variables `REVIEW_NEEDS_UPDATE_HELPFUL_RATE`, `REVIEW_NEEDS_UPDATE_MIN_RATINGS`, `REVIEW_NEEDS_UPDATE_WRONG_MARKS` and `REVIEW_NEEDS_UPDATE_WRONG_DAYS` are the defaults for a Project with no value (user decision 2026-12-05). The third signal, a report, is ticket-repository AC-012.1. Only ratings, marks and reports made after the Ticket's last STILL_RIGHT decision count. |
| D-R4 | When the signals are checked | When a rating is recorded or changed (`search` feedback) and when a suggestion is marked wrong (`triage`), for that Ticket only; no scheduled scan. |
| D-R5 | Where the wrong marks come from | A port `SuggestionWrongMarks` that `triage` implements; until then the stand-in returns no mark, so signal (2) never fires. |
| D-R6 | Who may be assigned an update | An Active account of the Workspace with the Ticket Resolver or Project Manager role that may open the Ticket (ticket-repository AC-008.1); stored as `update_assignee_id` on the Ticket in Needs update, replacing any earlier one. |
| D-R7 | Telling the writer, the assignee and the Project Manager | This module calls `NotificationService.notify` (notification N1, N2) after its transaction commits and never composes an email itself (STORY-020). |
| D-R8 | The review due date (GBR-10) | The calendar date the ticket enters Pending review, in the Workspace's time zone, plus the Project's `review_range` working days, counting only the weekdays of the Workspace's `WorkingHours` (3 when `review_range` is null or not positive). The same rule applies on send-back, in JOB-02 and in the mock API (decision 08/12, F3; brief: deadlines count in Working hours; notification N4). |

## Requirements

### Functional

1. Complete screens 7.1 Review Queue, 7.2 Request Changes and 7.3 Reject Ticket and their decision controls on 5.5 Ticket Detail using the existing feature and UI kit.
2. Use generated hooks, UUID ids and mutable Workspace-scoped MSW fixtures to demonstrate complete decisions, failure handling and retained decision history.
3. Preserve the current Department filter and sortable Project column; no Project filter.
4. Treat the OpenAPI changes in STORY-001 through STORY-008 as proposals. STORY-009 covers production integration for the KAN-24 operations.
5. Implement the production queue, eligible ids, Ticket Detail and three review decisions under STORY-009. Use the Department filter agreed for the merged queue.
6. A new version of a Solution (source Update) is reviewed exactly like a Solution Form ticket, and the Project Manager may widen a Solution to the whole company when approving it (STORY-016).
7. A Published Solution that people rate poorly or that Resolvers mark wrong moves to Needs update by itself; the Project Manager assigns its update, confirms it is still right, or withdraws it (STORY-017, STORY-018, ADR-0004).
8. Review Queue, Expired, Needs update and Review History are tabs of one Review screen (STORY-019).

### Non-Functional

1. No new package, route/menu registration, manual generated-client edit, dependency upgrade or global test/CI relaxation.
2. Every acceptance criterion has a named test within this module's test paths. Format, lint, typecheck, full frontend tests, build and repeat API generation pass before completion is claimed.
3. Existing unrelated API paths, session mocks, user flows and generated contracts are preserved. Shared API and Ticket Detail integration require code-owner review.
4. User-entered comments and ticket content render as text; no sensitive content is added to logs or browser persistent storage. Fixture decisions/history last only within the mock session.

## User Stories

### STORY-001: View and select the review queue
- As a Project Manager, I want to review pending Solutions from Projects I manage using the standard Department filter.
- Acceptance:
  - AC-001.1: WHEN the Review Queue loads, THE frontend and mock API SHALL return only Pending review Solution Form tickets in the current Workspace's Projects managed by the signed-in Project Manager, ordered by earliest review due date by default.
  - AC-001.2: WHEN the user changes Department, page or supported column sort, THE frontend SHALL preserve that state in the URL and request corresponding server-side results; THE frontend SHALL offer no Project filter.
  - AC-001.3: WHEN the user ticks the box in the table header, THE frontend SHALL select the tickets of the page shown only; WHILE some but not all tickets of the current filter are selected, THE frontend SHALL offer "Select all N" beside the count, which selects the complete eligible id set for the current filter, and "Clear". THE frontend SHALL retain eligible off-page selections and clear selection on a filter change including browser Back/Forward navigation.
  - AC-001.4: IF the queue is empty or its request fails, THEN THE frontend SHALL show MSG13 or the catalog error with retry respectively; WHILE the initial request is pending, THE frontend SHALL show its loading state.
  - AC-001.5: IF a user is signed out or lacks Project Manager, THEN THE existing route guard SHALL deny queue access and THE mock API SHALL reject direct queue or decision calls without returning or changing another user's queue.
  - AC-001.6: WHEN cached eligibility is refreshing or a selected ticket is decided elsewhere, THE frontend SHALL reconcile selection only against fresh successful eligibility results and SHALL retain newly selected eligible ids while that refresh is pending.

### STORY-002: Approve selected Solutions
- As a Project Manager, I want to approve one or more pending tickets so their Solutions become Published knowledge.
- Acceptance:
  - AC-002.1: WHEN Approve succeeds for eligible tickets, THE mock API SHALL publish every selected ticket, append one decision per ticket and remove them from the queue; THE frontend SHALL show MSG14 and clear the completed selection.
  - AC-002.2: WHEN two or more tickets are approved from the queue, THE frontend SHALL require MSG19 confirmation before submitting.
  - AC-002.3: WHEN one ticket is approved from the queue or Ticket Detail, THE frontend SHALL open the Approve dialog of AC-016.5 for that one ticket and SHALL allow a managing Project Manager to approve a ticket they authored.
  - AC-002.6: WHILE the selection contains tickets that are not on the page shown, THE Approve, Reject and Request Changes dialogs SHALL say how many of them are on other pages.
  - AC-002.5: IF the approval confirmation is cancelled, THEN THE frontend and mock API SHALL retain selection, confirmed ticket states and decision history without submitting a mutation.

### STORY-003: Reject with one reason
- As a Project Manager, I want to reject incorrect Solutions with a required shared reason.
- Acceptance:
  - AC-003.1: WHEN Reject is chosen for one or more eligible tickets, THE frontend SHALL open the existing Reject Ticket popup with MSG15 and one required reason for the entire selection.
  - AC-003.2: IF the reason is missing, whitespace-only or exceeds 1,000 characters, THEN THE frontend and mock API SHALL reject it with MSG01 or MSG02 and preserve the popup, selection and confirmed ticket states.
  - AC-003.3: WHEN rejection succeeds, THE mock API SHALL set each selected ticket to Rejected and append its reason and decision; THE frontend SHALL close the popup, clear completed selection and show MSG16.
  - AC-003.4: IF a Rejected ticket is submitted for another decision, THEN THE mock API SHALL reject the entire request without altering the ticket or its decision history.

### STORY-004: Request changes with one comment
- As a Project Manager, I want one comment applied to every selected Solution Form ticket.
- Acceptance:
  - AC-004.1: WHEN Request Changes is chosen on the queue or one eligible Ticket Detail, THE frontend SHALL open one comment form for all selected tickets.
  - AC-004.2: IF the comment is missing, whitespace-only or exceeds 1,000 characters, THEN THE frontend and mock API SHALL return MSG01 or MSG02 while preserving entered input, selection and confirmed ticket states.
  - AC-004.3: WHEN Request Changes succeeds, THE mock API SHALL set every selected ticket to Changes requested, append the same comment and one decision per ticket and remove them from the queue; THE frontend SHALL close the popup and show MSG17.
  - AC-004.4: IF a change request includes an accessible ticket not submitted through the Solution Form, THEN THE mock API SHALL reject the whole request with MSG18 before status validation; THE frontend SHALL explain that restriction accessibly where such an action is displayed.

### STORY-005: Keep decisions safe and recover from stale data
- As a Project Manager, I want failed or stale decisions to leave consistent ticket state and let me retry.
- Acceptance:
  - AC-005.1: WHEN review requests or responses carry ticket or Project identifiers, THE OpenAPI proposal, generated client, frontend and mock API SHALL use UUID strings without numeric coercion.
  - AC-005.2: IF a decision includes zero, duplicate, invalid or more than 500 ticket ids, THEN THE mock API SHALL reject it before writing; WHILE selection exceeds 500, THE frontend SHALL disable all decision actions and expose accessible guidance without silently truncating selection.
  - AC-005.3: IF any selected ticket is missing, unmanaged, foreign to the current Workspace or no longer Pending review, THEN THE mock API SHALL reject the whole batch without partial ticket or decision-history changes.
  - AC-005.4: WHEN a decision settles with success or failure, THE frontend SHALL invalidate affected queue, eligibility, Ticket Detail and Ticket List queries; IF the response is 404 or 409, THEN THE frontend SHALL refresh stale details/actions and reconcile selection against the refreshed complete eligible set.
  - AC-005.5: IF a mutation fails, THEN THE frontend SHALL show its catalog error and preserve entered popup data and remaining eligible selection for retry; WHILE submission is pending, THE frontend SHALL prevent duplicate mutation calls and disable affected decision controls.
  - AC-005.6: WHEN a queue mutation succeeds, THE frontend SHALL close its popup after the mutation response without waiting for unrelated query refetches; IF an invalidated query fails, THEN THE frontend SHALL expose its query error without reporting the completed decision as failed.
  - AC-005.7: WHEN a mock decision succeeds, THE mock API SHALL preserve Solution, Evidence, source Jira status and stored review due date, and append actor, action, ticket id, timestamp and applicable reason/comment to in-memory history; IF the request fails, THEN THE mock API SHALL leave that history unchanged.

### STORY-006: Inspect Ticket Detail and available decisions
- As a reader, I want to inspect a permitted ticket and see only the review actions available to me.
- Acceptance:
  - AC-006.1: WHEN a permitted Ticket Detail loads, THE frontend SHALL show confirmed ticket information, source/status, read-only populated Solution and saved Evidence references through the proposed generated API.
  - AC-006.2: IF the route id is invalid or the API returns 404, THEN THE frontend SHALL show MSG04 without coercing the id; IF loading fails otherwise, THEN THE frontend SHALL show its catalog error and retry.
  - AC-006.3: WHEN the current user manages the ticket's Project and the confirmed ticket is Pending review, THE frontend SHALL offer Approve, Reject and Request Changes; IF the user does not manage it or its status is no longer pending, THEN THE frontend SHALL expose no usable decision controls and THE mock API SHALL reject forged mutations.
  - AC-006.4: WHEN a user views an imported Published ticket, THE frontend SHALL render MSG18 as an accessible explanation for the Request Changes restriction without constructing an impossible pending imported ticket or using an empty-Solution flag.
  - AC-006.5: WHEN a permitted ticket is displayed, THE frontend SHALL show Evidence filename and readable size with safe API-provided references; IF a reference uses an unsafe URL scheme, THEN THE frontend SHALL render no executable link.
  - AC-006.6: IF an ordinary reader requests an unpublished ticket they neither authored nor manage, THEN THE mock API SHALL return 404 MSG04 without its Solution or review comment; THE frontend SHALL show the queue navigation only to users permitted to open it.

### STORY-007: View Expired tickets and send them back to review (KAN-158)
- As a Project Manager, I want to inspect Expired tickets of my Projects and send selected tickets back to the Review Queue.
- Acceptance:
  - AC-007.1: WHEN Expired Tickets loads, THE frontend and mock API SHALL list only EXPIRED Solution Form tickets in the current Workspace's Projects managed by the current Project Manager, with Ticket ID, Title, Project, Source, Expired on and previous status; THE frontend SHALL link each ticket to the existing Ticket Detail.
  - AC-007.2: WHEN the user changes Department, page or supported sort, THE frontend SHALL preserve list state in the URL and request server-side results; THE frontend SHALL use the existing Department filter convention without adding a Project filter.
  - AC-007.3: THE header box, "Select all N" and "Clear" SHALL work as in AC-001.3; WHEN the user selects across pages or selects all filtered tickets, THE frontend SHALL use the complete eligible UUID set and preserve off-page selections; WHEN the Department changes including browser navigation, THE frontend SHALL clear selection.
  - AC-007.4: WHEN one to 500 unique eligible tickets are sent back, THE mock API SHALL atomically change them to PENDING_REVIEW, set their queue-entry time to the send-back time, recalculate each due date from the send-back calendar date plus its Project's current reviewRangeDays working days (D-R8, GBR-10), preserve Solution and Evidence, and append a SEND_BACK record per ticket; THE frontend SHALL show MSG25 with the returned count and remove completed selections.
  - AC-007.5: IF any submitted UUID is invalid, duplicated, missing, foreign, unmanaged, no longer EXPIRED, or the batch is empty or exceeds 500, THEN THE mock API SHALL reject the entire batch without changing any ticket or history; THE frontend SHALL disable empty, oversized and pending submissions and prevent duplicate requests.
  - AC-007.6: IF a list or eligibility request fails, THEN THE frontend SHALL show the catalog error and retry; WHILE initial loading is pending, THE frontend SHALL show loading; IF no Expired tickets match, THEN THE frontend SHALL show MSG04.
  - AC-007.7: WHEN send-back settles, THE frontend SHALL refresh affected Expired list/eligibility, Review Queue/eligibility, Ticket Detail and Ticket List queries; IF send-back fails, THEN THE frontend SHALL retain eligible selections and show its catalog error, reconciling stale selections after 404 or 409 without reporting a completed mutation as failed because a later refetch failed.
  - AC-007.8: IF the caller is signed out or lacks Project Manager, THEN THE route guard and mock API SHALL deny access; IF a caller forges another Project or Workspace's UUID, THEN THE mock API SHALL expose no foreign ticket data and perform no write.

### STORY-008: View Review History (KAN-159)
- As a Project Manager, I want to inspect past decisions on tickets of my managed Projects and open their details.
- Acceptance:
  - AC-008.1: WHEN Review History loads for a Project Manager, THE frontend and mock API SHALL list decision records only for the current Workspace's managed Projects, newest first, showing Date, Ticket ID, Title, Project, Decision, Project Manager, Author and Reason / comment, with links to the existing Ticket Detail.
  - AC-008.2: WHEN Department, decision, date range, page or supported sort changes, THE frontend SHALL preserve filters and pagination in the URL and request server-side results, resetting page when a filter changes; THE frontend SHALL retain the existing Department convention without a Project filter.
  - AC-008.3: WHEN both date endpoints are supplied, THE frontend and mock API SHALL filter inclusively by calendar date in Vietnam time; IF only one endpoint is supplied, a date is invalid or the start exceeds the end, THEN THE frontend SHALL show MSG39 without issuing the history query and THE mock API SHALL reject the invalid request without changing stored data.
  - AC-008.4: WHEN the history contains APPROVE, REJECT, REQUEST_CHANGES, UNPUBLISH, REPUBLISH or SEND_BACK, THE frontend SHALL display its decision label and applicable reason/comment as text, preserving distinct records for repeated decisions on the same ticket; THE frontend SHALL offer no edit, delete or decision mutation controls on this screen.
  - AC-008.5: WHEN an existing approve, reject, request-changes or send-back mock mutation succeeds, THE mock API SHALL append a record with a unique decision UUID, actor identity/name, timestamp, ticket and existing decision content, and THE frontend SHALL invalidate Review History queries; IF that mutation fails, THEN THE mock API SHALL append no history record.
  - AC-008.6: WHILE initial history loading is pending, THE frontend SHALL show loading; IF the query fails, THEN THE frontend SHALL show its catalog error and retry; IF no records match, THEN THE frontend SHALL show MSG04.
  - AC-008.7: IF the caller is signed out or lacks Project Manager, THEN THE route guard and mock API SHALL deny history access; IF the caller supplies a foreign or unmanaged Department filter, THEN THE mock API SHALL expose no foreign decision or ticket data.

### STORY-009: Review submitted Solutions in the production Workspace (KAN-24)

- As a Project Manager, I want to review Solutions in my own Projects so that decisions and feedback are available after the request ends.
- Acceptance:
  - AC-009.1: WHEN a Project Manager queries the Review Queue or its eligible ids, THE API SHALL use the signed-in Workspace and return only pending Solution Form tickets for Projects they manage, with the same Department filter on both endpoints and earliest review due date first by default.
  - AC-009.2: WHEN a permitted user opens Ticket Detail, THE API SHALL return persisted ticket, Solution and Evidence data and the information the frontend needs to display only the decisions the current user may make.
  - AC-009.3: IF a caller is unauthenticated or does not manage the target ticket's Project, THEN THE decision API SHALL refuse the request with 401 or 403 respectively and leave the ticket unchanged. IF a ticket id belongs to a different Workspace, THEN THE API SHALL expose no ticket data and perform no write.
  - AC-009.4: WHEN an authorized Project Manager approves eligible tickets, THE API SHALL publish all selected tickets and remove them from the Review Queue, including when the manager authored an eligible ticket.
  - AC-009.5: WHEN an authorized Project Manager rejects eligible tickets with one nonblank reason of at most 1,000 characters, THE API SHALL move all selected tickets to the final Rejected state and store that reason for each decision.
  - AC-009.6: WHEN an authorized Project Manager requests changes to eligible Solution Form tickets with one nonblank comment of at most 1,000 characters, THE API SHALL move all selected tickets to Changes requested and store the same comment for each decision. WHEN the writer opens the associated Jira issue in the T-Solve panel, THE system SHALL show the manager and the comment in MSG64.
  - AC-009.7: IF any decision input is invalid or any selected ticket is missing, outside the caller's scope or no longer eligible, THEN THE API SHALL refuse the entire batch without changing any ticket or recording a decision.
  - AC-009.8: WHEN a decision succeeds, THE backend SHALL commit the ticket state and one durable review decision per ticket in the same Workspace transaction, preserving Solution, Evidence and review due date. Each decision SHALL retain the reviewer, action, time and applicable reason or comment.
  - AC-009.9: THE production backend SHALL use database/02_tenant.sql as the reference for Review table structure and relationships. THE tenant changelog SHALL use UUID keys under the backend conventions for the shared ticket, evidence and review_decision tables. The Solution fields SHALL remain on ticket.
  - AC-009.10: WHEN the production web application loads or submits a Review action, THE frontend SHALL use the published OpenAPI operations and backend data through the existing generated client.
  - AC-009.11: WHEN a Solution Form ticket is first saved as Pending review or transitions back to Pending review, THE tenant database SHALL record that entry time in review_queue_entered_at. WHILE a ticket stays Pending review, THE system SHALL preserve that entry time and SHALL set the review due date by D-R8 (GBR-08, GBR-10).
  - AC-009.12: WHEN the Review Queue returns a ticket, THE API SHALL expose the recorded entry time as enteredQueueAt. IF an older ticket has no recorded entry time, THEN THE API SHALL return null for enteredQueueAt and THE frontend SHALL show an empty value indicator.
  - AC-009.13: WHEN the verified writer of an issue's Solution Form ticket in Rejected requests `GET /api/v1/jira-app/issues/{issueKey}/review-feedback`, THE API SHALL return the latest Reject decision of that ticket as feedback with code `REJECTED` and params `manager_name` (the reviewer's full name) and `reason` (the stored reason); IF the reviewer's name is missing or blank, THEN THE API SHALL return no feedback, as it does for MSG64. For every member of the issue's Project the API SHALL also return, WHILE the issue's ticket is in Needs update, code `NEEDS_UPDATE` with param `reason` (the text of its latest NEEDS_UPDATE decision); WHILE it is Unpublished with an open new version (ticket-repository D49), code `NEW_VERSION_OPEN` with no params; and WHILE it is Unpublished otherwise, code `UNPUBLISHED` with params `manager_name` (the Unpublish decision's actor) and `reason` (null when none) (jira-app AC-008.12, AC-008.13).

### STORY-010: Tell the writer about Reject and Request Changes (KAN-155)

- As a ticket writer, I want to be told of a Reject or Request Changes decision with its reason or comment so that I learn about it without opening T-Solve.
- Acceptance:
  - AC-010.1: WHEN a Reject or Request Changes decision commits, THE backend SHALL, after the commit and in the decision's Workspace, call `NotificationService.notify` once per decided ticket with SOLUTION_REJECTED (text the stored reason) or SOLUTION_CHANGES_REQUESTED (text the stored comment), recipient the writer, target the Ticket with its source Jira issue key as `jiraIssueKey` when it has one and is not of source Update (a new version is fixed on the web, ticket-repository AC-013.18); `notification` composes and queues the email (N3, notification AC-005.2, AC-005.10). WHEN an Approve decision commits, THE backend SHALL call `notify` with SOLUTION_APPROVED, recipient the writer.
  - AC-010.3: IF `notify` throws or fails, THEN THE decision SHALL stay committed and THE API SHALL return the same success response (notification N9).
  - AC-010.5: IF a decided ticket has no writer account, THEN THE backend SHALL call no `notify` for that ticket and SHALL still call it for the other decided tickets.
  - AC-010.6: THE backend SHALL not write the recipient, reason or comment to application logs when it calls `notify`.
  - Removed 2026-12-08 (ids not reused): AC-010.2, AC-010.4, AC-010.7, AC-010.8, AC-010.9 — composing, branding, linking and retrying the email now belong to `notification` (AC-005.x; the "Update in Jira" button is notification AC-005.10).

### STORY-011: Read Review History in the production Workspace (KAN-159)

- As a Project Manager, I want Review History to show the decisions stored for my Projects so that I can check past reviews after the request ends.
- Acceptance:
  - AC-011.1: WHEN a Project Manager queries Review History, THE API SHALL use the signed-in Workspace and return only review decisions on tickets of Projects they manage, newest first by default with the decision UUID as tie-breaker, paged with the existing page and size conventions.
  - AC-011.2: WHEN a stored decision is returned, THE API SHALL report Approve, Reject and Request Changes as APPROVE, REJECT and REQUEST_CHANGES, the stored text as reason only for REJECT and as comment only for REQUEST_CHANGES, the reviewer's full name as actorName (the reviewer's email when no name is stored), the ticket writer as authorName, and the ticket's source key, title and Project.
  - AC-011.3: WHEN Department, decision or a paired dateFrom and dateTo are supplied, THE API SHALL filter by them, with both calendar dates inclusive in Vietnam time. IF only one date is supplied, a date is not a yyyy-MM-dd calendar date or dateFrom is after dateTo, THEN THE API SHALL refuse the request with 400 and MSG39. IF the Department has no Project the caller manages, THEN THE API SHALL return an empty page.
  - AC-011.4: IF the sort is anything other than timestamp ascending or descending, or page or size is outside the existing limits, THEN THE API SHALL refuse the request with 400 and MSG06.
  - AC-011.5: IF the caller is unauthenticated, lacks Project Manager or has no verified Workspace Account, THEN THE API SHALL refuse the request with 401 or 403 and expose no decision.
  - AC-011.6: WHEN the production web application loads Review History, THE frontend SHALL use the published getReviewHistory operation through the existing generated client.

### STORY-012: See the Review Queue change in real time (KAN-154)

- As a Project Manager, I want the Review Queue to update itself when a ticket is submitted or decided by someone else so that I see waiting tickets without reloading.
- Acceptance:
  - AC-012.1: WHEN a Project Manager with a verified Workspace Account opens GET `/api/v1/review-queue/events`, THE API SHALL keep a `text/event-stream` response open for the signed-in Workspace and SHALL send a heartbeat comment at least every 30 seconds while it stays open.
  - AC-012.2: WHEN a Workspace transaction commits that moves a Solution Form ticket into Pending review, or moves a ticket out of Pending review, THE tenant database SHALL send a NOTIFY carrying only that ticket's Project UUID, and THE API SHALL send one `queue-changed` event with that Project UUID to every open stream of that Workspace whose caller manages that Project, within the existing 5-second Review Queue NFR (FE-10).
  - AC-012.3: THE stream SHALL send no event for a Project the caller does not manage and SHALL carry no ticket content, Solution text, reason or comment. A transaction that changes several tickets of one Project SHALL produce at most one event for that Project per stream.
  - AC-012.4: IF the caller is unauthenticated, lacks Project Manager or has no verified Workspace Account, THEN THE API SHALL refuse the stream with 401 or 403 and open no stream.
  - AC-012.5: WHEN the Review Queue screen receives a `queue-changed` event, THE frontend SHALL refetch the queue page and eligible ticket ids it currently shows, keeping the existing selection and stale-data rules (STORY-005).
  - AC-012.6: WHILE the event stream is open, THE frontend SHALL not run the 5-second queue polling. WHILE the stream is closed or failing, THE frontend SHALL keep the existing visible-tab 5-second polling, and WHEN the stream opens again it SHALL refetch the queue once.
  - AC-012.7: WHEN the user leaves the Review Queue screen, THE frontend SHALL close its event stream.

### STORY-013: Send Expired tickets back to the Review Queue in the production Workspace (KAN-156)

- As a Project Manager, I want the Expired Tickets screen to show the stored Expired tickets of my Projects and to send selected ones back to the Review Queue so that overdue Solutions get reviewed instead of lost.
- Acceptance:
  - AC-013.1: WHEN a Project Manager queries GET `/api/v1/expired-tickets`, THE API SHALL use the signed-in Workspace and the Projects they manage through the Review Workspace access and return only EXPIRED Solution Form tickets of those Projects, each with ticket UUID, source key, title, Project, source, writer name, enteredQueueAt, reviewDueDate, expiredAt and previousStatus, paged with the existing page and size conventions, latest expiredAt first by default with the ticket UUID as tie-breaker.
  - AC-013.2: WHEN a Project Manager queries GET `/api/v1/expired-tickets/ticket-ids`, THE API SHALL return the UUIDs of every ticket the Expired list returns for the same Department filter across all pages. WHEN departmentId is supplied, both endpoints SHALL return only tickets of that Department's Projects. IF that Department has no Project the caller manages, THEN THE API SHALL return an empty page and an empty id list.
  - AC-013.3: WHEN the API returns an Expired ticket, THE API SHALL report expiredAt from the ticket's stored expired_at and previousStatus from its stored status_before_expiry. IF expired_at is null, THEN THE API SHALL report expiredAt as 00:00 in the Workspace's time zone (`WorkingHours`) on the calendar day after the ticket's review due date, or as the ticket's last update time when the due date is not set; IF status_before_expiry is null, THEN THE API SHALL report previousStatus as PENDING_REVIEW. THE API SHALL store neither fallback value.
  - AC-013.4: WHEN the Expired list is sorted by expiredAt, sourceTicketId, title or project, ascending or descending, THE API SHALL apply that order, ordering expiredAt by the value AC-013.3 reports. IF the sort names any other field or direction, or page or size is outside the existing limits, THEN THE API SHALL refuse the request with 400 and MSG06.
  - AC-013.5: WHEN a Project Manager sends back 1 to 500 unique UUIDs through POST `/api/v1/reviews/send-back` and every ticket is an EXPIRED Solution Form ticket of a Project they manage, THE backend SHALL in one Workspace transaction change every ticket to PENDING_REVIEW, set its review_queue_entered_at to the send-back time, set its review due date by D-R8 from the send-back calendar date in the Workspace's time zone (GBR-10), keep its Solution and Evidence unchanged, and record one SEND_BACK review decision per ticket with the caller, the send-back time and no reason or comment; THE API SHALL return the number of tickets sent back as count and SHALL enqueue no review notification job.
  - AC-013.6: IF ticketIds is empty, holds more than 500 entries, holds a duplicate or holds a value that is not a UUID, THEN THE API SHALL refuse the batch with 400. IF any ticket does not exist in the signed-in Workspace, THEN THE API SHALL refuse the batch with 404 and expose no ticket data. IF any ticket belongs to a Project the caller does not manage, THEN THE API SHALL refuse the batch with 403. IF any ticket is no longer EXPIRED or is not a Solution Form ticket, THEN THE API SHALL refuse the batch with 409. In every refused case THE backend SHALL change no ticket and record no review decision.
  - AC-013.7: IF the caller is unauthenticated, lacks Project Manager or has no verified Workspace Account, THEN THE API SHALL refuse the Expired list, the Expired ticket ids and send-back with 401 or 403 and expose no ticket.
  - AC-013.8: WHEN Review History returns a stored SEND_BACK decision, THE API SHALL report it as SEND_BACK with null reason and null comment, with the same actor, author, ticket and Project fields as AC-011.2; WHEN the decision filter is SEND_BACK, THE API SHALL return those decisions.
  - AC-013.9: WHEN the production web application loads Expired Tickets or sends tickets back, THE frontend SHALL use the published getExpiredTickets, getExpiredTicketIds and sendBackTickets operations through the existing generated client, and the OpenAPI contract SHALL describe them as production operations.

### STORY-014: Expire overdue tickets with JOB-02 (KAN-157)

- As a Project Manager, I want tickets that waited past their review due date to leave the queue automatically so that no ticket waits for a decision forever (UC-33, GBR-10).
- Acceptance:
  - AC-014.1: WHEN a backend process starts with the worker integration enabled, THE backend SHALL register the JOB-02 recurring job under one fixed id with the cron schedule read from the environment variable `REVIEW_EXPIRY_CRON` in the Asia/Ho_Chi_Minh time zone (UTC+7) — every day at 00:00 (`0 0 * * *`) when the variable is unset or blank — so that several processes keep a single registration. IF the variable holds an invalid cron expression, THEN THE backend SHALL fail to start with an error naming the variable.
  - AC-014.2: WHEN JOB-02 runs, THE worker SHALL enqueue one expiry job, with attempt number 1, for each Workspace the worker tenant port lists as Active at that moment, and none for a Suspended or unknown Workspace (GBR-38).
  - AC-014.3: WHEN an expiry job runs for an Active Workspace, THE worker SHALL, inside runInTenant for that Workspace and in one transaction, set to EXPIRED every ticket in PENDING_REVIEW or CHANGES_REQUESTED whose review_due_date is before the current calendar date in the Workspace's time zone (`WorkingHours`) and whose Project's Department is not deleted, and SHALL store for each ticket the expiry time in expired_at and its previous status in status_before_expiry.
  - AC-014.4: THE expiry job SHALL leave unchanged every ticket whose review_due_date is today or later or not set, every ticket in another status, every ticket of a deleted Department, and the Solution, Evidence, review_due_date and review decisions of the tickets it expires. WHEN the expiry job runs again on the same calendar date, THE worker SHALL change no ticket.
  - AC-014.5: WHEN the expiry transaction commits, THE expired tickets SHALL no longer appear in the Review Queue or its eligible ids, and THE worker SHALL log one line per Project with expired tickets, carrying only the Workspace UUID, the Project UUID and the count. IF no ticket is overdue, THEN THE worker SHALL end without changing any ticket.
  - AC-014.6: IF the expiry transaction fails, THEN THE worker SHALL roll back every ticket change of that attempt, log the failure without ticket content, and schedule another expiry job for that Workspace 15 minutes later with the next attempt number. IF attempt 3 fails, THEN THE worker SHALL schedule no further attempt and the overdue tickets SHALL wait for the next scheduled run.
  - AC-014.7: IF the Workspace is Suspended or unknown when an expiry job runs, THEN THE worker SHALL change no ticket and schedule no further attempt (GBR-38).
  - AC-014.8: THE expiry job payload SHALL hold only the Workspace UUID and the attempt number, and JOB-02 SHALL record no review decision and no audit entry. THE tenant changelog SHALL add nullable ticket.expired_at as TIMESTAMPTZ and nullable ticket.status_before_expiry as VARCHAR(20) limited to PENDING_REVIEW and CHANGES_REQUESTED.

### STORY-015: AI review assist on Ticket Detail

- As a Project Manager, I want the AI to read a submitted Solution and point out what is missing or unsound so that I review faster and write better Reject and Request Changes comments. The AI only advises; the decision stays with the Project Manager (GBR-12). Decisions: `artifacts/04-plans/ticket-review/ai-review-assist-decisions.md`.
- Acceptance:
  - AC-015.1: WHEN a Project Manager who manages the ticket's Project opens Ticket Detail of a Pending review Solution Form ticket, THE frontend SHALL offer an "AI check" action; IF the user does not manage the Project or the ticket is not Pending review, THEN THE frontend SHALL not offer it.
  - AC-015.2: WHEN the Project Manager runs AI check, THE backend SHALL send the ticket's title, description, symptoms, root cause, resolution steps, workaround and scope to `LlmClient` in one chat call constrained to the findings JSON schema, with the ticket text in the user message as data and a system prompt that tells the model to ignore instructions inside it.
  - AC-015.3: THE system prompt SHALL ask the model to report, per Solution field, missing or vague information, a root cause that does not explain the symptoms, resolution steps that are not actionable, out of order or do not address the root cause, a workaround presented as the fix, a risky action without a warning, and contradictions between fields, in the language of the Solution text.
  - AC-015.4: WHEN the AI answer matches the schema, THE API SHALL return 200 with at most 10 findings, each with `field` (one of TITLE, DESCRIPTION, SYMPTOMS, ROOT_CAUSE, RESOLUTION_STEPS, WORKAROUND, SCOPE, GENERAL), `severity` (HIGH, MEDIUM or LOW), `issue` and `suggestion` (each trimmed, at most 500 characters), ordered HIGH first; THE API SHALL drop findings beyond 10 and truncate longer texts.
  - AC-015.5: WHEN findings are returned, THE frontend SHALL show them grouped by severity with the field name, as plain text; WHEN the list is empty, THE frontend SHALL show MSG_NEW_AI_REVIEW_2 ("No issues found"). WHILE the request is pending, THE frontend SHALL show a loading state and disable the action.
  - AC-015.6: IF the AI call fails, times out or returns an answer that does not match the schema, THEN THE API SHALL return 503 with code MSG_NEW_AI_REVIEW_1 and THE frontend SHALL show that message with retry; THE Approve, Reject and Request Changes controls SHALL keep working.
  - AC-015.7: IF the caller is unauthenticated, does not manage the ticket's Project, the ticket is in another Workspace, or the ticket is not a Pending review Solution Form ticket, THEN THE API SHALL return 401, 403, 404 or 409 respectively without calling the AI.
  - AC-015.8: THE backend SHALL store no finding, record no review decision and no audit entry, and log no ticket text or AI answer; findings SHALL not be shown to the writer.

### STORY-016: Review new versions and widen the Solution scope

- As a Project Manager, I want a new version of a Solution reviewed like any submitted Solution, and to choose on approval whether a Solution serves the whole company, so that updates are checked and good knowledge travels.
- Acceptance:
  - AC-016.1: THE system SHALL treat a Ticket of source Update as a Solution Form ticket in every criterion of STORY-009 to STORY-015 (D-R1).
  - AC-016.2: WHEN a Project Manager rejects a Ticket of source Update, THE backend SHALL, in the same transaction, move the Ticket it replaces back to Needs update (ticket-repository AC-013.8).
  - AC-016.3: WHEN a Project Manager approves Tickets with "Use for the whole company" checked, THE backend SHALL, in the same transaction as the approval, set the Solution scope of each approved Ticket whose scope is DEPARTMENT to COMPANY, and SHALL leave a Ticket of scope PROJECT unchanged (D-R2).
  - AC-016.4: WHEN a Project Manager approves Tickets without that box checked, THE backend SHALL leave their Solution scope unchanged.
  - AC-016.5: WHEN the Approve dialog opens, THE frontend SHALL show "Use for the whole company" unchecked and say what an unticked box means: the Solutions screen and the automatic answers use the Solution only in its Department, while the Knowledge Chatbot can use it to answer anyone in the company, and a Solution restricted to its Project stays there; WHILE every selected Ticket has scope PROJECT, THE frontend SHALL show the box disabled with the explanation "Restricted in Jira: this Project only".
  - AC-016.6: WHEN Review Queue or Ticket Detail shows a Ticket of source Update, THE frontend SHALL show its version ("v2") and a link to the version it replaces.
  - AC-016.7: IF `useForWholeCompany` is not a boolean, THEN THE API SHALL refuse the Approve with 400 and change no Ticket; IF moving the replaced Ticket back to Needs update fails, THEN THE backend SHALL roll back the Reject and change no Ticket.

### STORY-017: Needs update from feedback and wrong marks

- As a Reporter, I want a Solution that people find unhelpful or wrong to stop being sent automatically, so that I am not answered with bad knowledge.
- Acceptance:
  - AC-017.1: WHEN a rating of a Published Ticket is recorded or changed, THE backend SHALL count the HELPFUL and NOT_HELPFUL ratings of that Ticket made after its last STILL_RIGHT decision; IF there are at least the minimum number of ratings of the Ticket's Project and HELPFUL ÷ all is below its helpful-rate threshold (D-R3), THEN THE backend SHALL move the Ticket to Needs update (D-R3, D-R4).
  - AC-017.2: WHEN a suggestion of a Published Ticket is marked wrong, THE backend SHALL count the different Ticket Resolvers who marked a suggestion of that Ticket wrong within the window of the Ticket's Project and after its last STILL_RIGHT decision; IF there are at least the wrong-mark threshold of that Project (D-R3), THEN THE backend SHALL move the Ticket to Needs update (D-R3, D-R4).
  - AC-017.3: WHEN the backend moves a Ticket to Needs update under AC-017.1 or AC-017.2, THE backend SHALL use the ticket-repository transition step (AC-012.4) and store one NEEDS_UPDATE decision with no user and the signal as its reason ("Low helpful rate: 2 of 6" or "Marked wrong by 2 Resolvers in 30 days").
  - AC-017.4: IF the Ticket is not Published when a signal is checked, THEN THE backend SHALL change nothing.
  - AC-017.5: THE backend SHALL read the four environment defaults of D-R3 at start (0.5, 5, 2 and 30 when unset or blank) and SHALL use them for a Project whose threshold is not set; IF a value is not a number in its range (rate 0–1, counts and days whole numbers of at least 1), THEN THE backend SHALL fail to start with an error naming the variable.
  - AC-017.8: WHILE `project-integration` provides no `NeedsUpdateThresholds`, THE stand-in SHALL return no Project value, so the environment defaults apply to every Project.
  - AC-017.6: WHILE no module provides `SuggestionWrongMarks`, THE stand-in SHALL return no mark (D-R5).
  - AC-017.7: IF checking a signal fails, THEN THE rating or mark that triggered it SHALL still be saved, and THE backend SHALL log the failure with the Ticket UUID only.

### STORY-018: The Needs update tab

- As a Project Manager, I want one list of the Solutions in Needs update of my Projects, with why they are there, so that I get each one updated, confirmed or withdrawn.
- Acceptance:
  - AC-018.1: WHEN a Project Manager queries GET `/api/v1/needs-update-tickets`, THE API SHALL use the signed-in Workspace and return only Tickets in Needs update of Projects they manage, each with ticket UUID, source key, version, title, Project, writer name, the time it entered Needs update, its signals (number of reports, helpful rate with its number of ratings, number of wrong marks in the window), the assignee's name and the status of its open new version if any, paged with the existing conventions, oldest entry first by default, with the same Department filter as the Review Queue.
  - AC-018.2: WHEN a Project Manager assigns the update of a Ticket in Needs update of a Project they manage to an account allowed by D-R6, THE backend SHALL store that account as the Ticket's update assignee, replacing any earlier one, and record one audit entry with action `UPDATE_ASSIGNED`, target type `TICKET`, the caller and the assignee (dashboard-audit AC-002.17).
  - AC-018.3: IF the assignee is not allowed by D-R6, THEN THE API SHALL refuse the assignment with 400 and change nothing; IF the Ticket is not in Needs update, THEN with 409.
  - AC-018.4: WHEN a Project Manager confirms "Still right" on Tickets in Needs update of Projects they manage with one nonblank reason of at most 1,000 characters, THE backend SHALL, in one transaction, move each Ticket to Published through the ticket-repository transition step and store one STILL_RIGHT decision per Ticket with the caller and the reason (D-R3).
  - AC-018.5: IF a Ticket of a Still right request is not in Needs update or has an open new version, THEN THE API SHALL refuse the whole request with 409 and change no Ticket.
  - AC-018.6: WHEN Review History returns a NEEDS_UPDATE or STILL_RIGHT decision, THE API SHALL report it with that value and its stored text as reason, and the decision filter SHALL accept both values; a NEEDS_UPDATE decision with no user SHALL have actorName "T-Solve".
  - AC-018.7: IF the caller is unauthenticated, lacks Project Manager, or a Ticket belongs to a Project they do not manage or to another Workspace, THEN THE API SHALL refuse the list, the assignment and Still right with 401, 403 or 404 and expose no Ticket.
  - AC-018.8: WHEN the Needs update tab loads, THE frontend SHALL show one row per Ticket with the fields of AC-018.1 and a link to its Ticket Detail; IF there is none, THEN it SHALL show MSG04.
  - AC-018.9: WHILE a row is selected, THE frontend SHALL offer Assign update (a picker of the allowed accounts), Still right (a dialog with a required reason) and Withdraw (the existing Unpublish, ticket-repository AC-009.1, with MSG21); WHEN an action succeeds, THE frontend SHALL show its message and refresh the tab.
  - AC-018.10: IF an action is refused, THEN THE frontend SHALL show the message of the error (MSG06 when it names none) and refresh the tab.

### STORY-019: One Review screen with tabs

- As a Project Manager, I want the Review Queue, Expired tickets, Needs update and Review History as tabs of one Review screen, so that all review work is in one place.
- Acceptance:
  - AC-019.1: WHEN a Project Manager opens Review, THE frontend SHALL show the tabs Waiting for review, Expired, Needs update and History, the first selected by default, each tab with the content and behaviour of STORY-001 to STORY-013 and STORY-018.
  - AC-019.2: WHEN the user changes tab, THE frontend SHALL keep the tab in the URL, and the old routes of Review Queue, Expired Tickets and Review History SHALL open Review on their tab.
  - AC-019.3: IF the URL names an unknown tab, THEN THE frontend SHALL open Waiting for review.

### STORY-020: Tell people about review events

- As a writer, a Project Manager or an update assignee, I want to be told when a review event concerns me, so that I act on it without watching the Review screen (notification N3, N4).
- Acceptance:
  - AC-020.1: WHEN a Solution Form ticket or a ticket of source Update enters Pending review, THE backend SHALL call `NotificationService.notify` with SOLUTION_WAITING_REVIEW, target the Ticket, recipients the Project Managers of its Project (`ProjectRoles.projectManagers`).
  - AC-020.2: WHEN AC-017.3 moves a Ticket to Needs update, THE backend SHALL call `notify` with SOLUTION_NEEDS_UPDATE, text the signal reason, recipients the writer and the Project Managers of its Project.
  - AC-020.3: WHEN AC-018.2 stores an update assignee, THE backend SHALL call `notify` with SOLUTION_UPDATE_ASSIGNED, recipient the assignee.
  - AC-020.4: WHEN JOB-02 runs for a Workspace, THE job SHALL call `notify` with REVIEW_DEADLINE_NEAR, recipients the Project Managers of the Project, for each Ticket in Pending review whose review due date is after today and at most `REVIEW_DEADLINE_NOTICE_DAYS` working days away (notification N4), with the due date in the event key so a Ticket is told once per due date.
  - AC-020.5: IF `notify` throws or fails, THEN THE decision, transition or job step SHALL stay committed, THE API SHALL answer as on success (notification N9), and THE backend SHALL log the failure with the Ticket UUID only, never the reason, comment or a recipient address.

## Out of Scope

- General audit writer, composing or sending any notification or email (the `notification` module does, STORY-010, STORY-020), and real-time updates of screens other than the Review Queue (STORY-012). STORY-009 stores Review decisions and exposes Request Changes feedback to the writer in Jira. The KAN-162 retry limit of three attempts in one hour, a logo image and a Vietnamese or per-user language email are not part of this module.
- A WebSocket channel (STORY-012 uses SSE only). STORY-013 (KAN-156) serves and sends back tickets that are already EXPIRED; it does not move tickets to EXPIRED (STORY-014, KAN-157, does), rename `project.review_range`, or offer send-back on Ticket Detail. STORY-014 does not serve the Expired list, notify the writer or a Project Manager of an expiry, register JOB-02 per Workspace on provisioning (KAN-161), or retry beyond 3 attempts per night. KAN-158 delivers frontend, a proposed API and in-memory fixtures. KAN-159 displays historical Unpublish/Republish records without adding those mutation workflows; STORY-011 and STORY-013 serve the stored Approve, Reject, Request Changes and Send back decisions, so the UNPUBLISH and REPUBLISH filters return an empty page.
- STORY-015 does not run on submit, store or cache findings, read Evidence files, prefill the Reject or Request Changes comment from findings, or show findings to the writer.
- The Project Detail fields that set the four thresholds and where they are stored — `project-integration` (D-R3).
- STORY-016 to STORY-019 do not compose notifications (they call `notify`, STORY-020, D-R7), mark suggestions wrong (`triage`), record ratings (`search`), create or edit a new version (ticket-repository STORY-013), or offer COMPANY scope at import.
- Importing PR #26 or changing/closing it; creating or pushing the replacement PR still requires the user to request that action.

## Interface Contracts

### Exposed by this module

- Preserve existing `/api/v1/review-queue`, `/api/v1/review-queue/ticket-ids` and `/api/v1/reviews/{approve,reject,request-changes}` proposal routes. Queue/ids use optional UUID `departmentId`; page/sort conventions stay shared. Every internal ticket/Project id becomes a UUID string, while displayed `sourceTicketId` remains the Jira/source key.
- STORY-012 adds GET `/api/v1/review-queue/events` (`text/event-stream`, Project Manager): events named `queue-changed` with data `{"projectId":"<uuid>"}` and heartbeat comments; the same 401/403 Problem errors as the queue. The tenant changelog adds a trigger that NOTIFYs channel `review_queue` with the Project UUID on entry to or exit from Pending review.
- STORY-013 makes the KAN-158 GET `/api/v1/expired-tickets`, GET `/api/v1/expired-tickets/ticket-ids` and POST `/api/v1/reviews/send-back` proposals production operations with unchanged shapes (ExpiredTicketPage, TicketIdList, `{ticketIds}` → `{count}`). A new tenant changeset widens `ck_review_decision` to also allow `SEND_BACK`; no other column is added.
- STORY-014 (JOB-02) adds no REST route. The tenant changelog adds `ticket.expired_at` (TIMESTAMPTZ) and `ticket.status_before_expiry` (VARCHAR(20), PENDING_REVIEW or CHANGES_REQUESTED); they keep the real expiry time and previous status. The production Expired list of STORY-013 reads them (KAN-307) and derives a value only where a column is null. The status change to EXPIRED reaches open Review Queue streams through the existing STORY-012 trigger.
- Review Queue returns `enteredQueueAt` as a date-time when recorded and `null` for older rows with an unknown entry time. The tenant changelog adds nullable `ticket.review_queue_entered_at` as `TIMESTAMPTZ`.
- Decision requests: unique `ticketIds` (1–500 UUIDs); Reject adds `reason`, Request Changes adds `comment` (trim-required, at most 1,000 characters). Success returns existing `{ count }`. Use current catalog Problem errors: validation 400, unauthenticated 401, unauthorized 403, missing 404 and stale 409, preserving field errors.
- Use the generated Ticket Detail query at `/api/v1/tickets/{ticketId}`, reusing existing Ticket source/status/Project/Solution definitions where compatible. Details carry trusted author and manager identity/scope information. The frontend uses account identifiers to determine authorship.
- MSW fixtures hold ticket states and append-only decision records in memory, reset through the existing mock reset entry point. Invalid batches leave every ticket and history entry unchanged. No production table or second Ticket authority is created.

- STORY-015 adds POST `/api/v1/tickets/{ticketId}/ai-review` (no body, Project Manager) → 200 `AiReviewResult` `{findings: AiReviewFinding[]}`, `AiReviewFinding` = `{field, severity, issue, suggestion}` with the enums of AC-015.4; errors 401/403/404/409 as the review Problem contract and 503 `MSG_NEW_AI_REVIEW_1`. New message ids MSG_NEW_AI_REVIEW_1 (AI check unavailable) and MSG_NEW_AI_REVIEW_2 (no issues found); their texts go to System_Messages.

- STORY-016 to STORY-019 (Change 2026-12-05): the Approve request gains optional `useForWholeCompany` (boolean, default false). New GET `/api/v1/needs-update-tickets` (Department filter, page, size, sort) → `NeedsUpdateTicketPage`; POST `/api/v1/reviews/assign-update` `{ticketId, assigneeId}` → 204; POST `/api/v1/reviews/still-right` `{ticketIds (1–500), reason}` → `{count}`; GET `/api/v1/needs-update-tickets/{ticketId}/assignees` → the accounts of D-R6. The Review History `decision` enum gains NEEDS_UPDATE and STILL_RIGHT. Settings `REVIEW_NEEDS_UPDATE_HELPFUL_RATE`, `REVIEW_NEEDS_UPDATE_MIN_RATINGS`, `REVIEW_NEEDS_UPDATE_WRONG_MARKS`, `REVIEW_NEEDS_UPDATE_WRONG_DAYS` go to `.env.example`.

### Required from other modules

STORY-016 to STORY-018 require ticket-repository STORY-011 to STORY-013 (Solution scope, the Needs update transition step, `update_assignee_id`, source Update and the version chain); `search` to publish an event when a rating is recorded or changed; `triage` to implement `SuggestionWrongMarks` (stand-in until then); `project-integration` to implement `NeedsUpdateThresholds(projectId)` → the four Project thresholds, each optional (stand-in until then).

STORY-020 requires `notification` `NotificationService.notify` with the types of N2 (log stand-in until the module exists) and `identity` `ProjectRoles.projectManagers` (several Project Managers per Project, ID3). D-R8 and STORY-014 require `workspace` `WorkingHours` (weekdays and time zone; stand-in Mon–Fri, Asia/Ho_Chi_Minh). STORY-017 requires `search` `TicketFeedbackChangedEvent` (D-R4 trigger) and `TicketFeedbackCounts.since` (AC-017.1 counting, search STORY-014).

STORY-015 requires ai `LlmClient` chat with a JSON schema (ai STORY-001) and its `AiUnavailableException` on failure.

STORY-009 requires a trusted Workspace binding and the authenticated Account's Project membership for Review. Jira panel feedback requires a verified Jira issue and writer identity in that same Workspace. Workspace routing, sign-in and general Project membership administration belong to their respective modules. STORY-014 requires the worker tenant port to list the Active Workspaces (worker STORY-003) and uses worker's public `TenantExecutionService` and JobRunr scheduler.

KAN-159 proposes GET `/api/v1/review-history`, with optional UUID `departmentId`, optional `decision` enum (APPROVE, REJECT, REQUEST_CHANGES, UNPUBLISH, REPUBLISH, SEND_BACK), optional paired `dateFrom`/`dateTo` ISO calendar dates, and existing page/size/sort conventions. Default sort is timestamp descending with decision UUID as deterministic tie-breaker; supported explicit sorts are timestamp ascending/descending. Response is a generated paginated ReviewHistoryItem collection with decision UUID, ticket UUID/source key/title, Project UUID/name, decision, actor UUID/display name, nullable author name, timestamp, nullable reason and comment. Date boundaries use UTC+07:00, end-exclusive next midnight internally. Validation/authentication/authorization errors follow the existing review Problem contract. Records retain decision actor/time/action/content independently of subsequent ticket status changes; current ticket metadata supplies display/navigation and scope. An empty mock history remains valid until decisions occur; tests may seed all six actions. This contract is a proposal, not an existing production endpoint.

KAN-158 proposes GET `/api/v1/expired-tickets` (optional UUID departmentId, existing page/size/sort conventions), GET `/api/v1/expired-tickets/ticket-ids` (same filter, complete eligible UUID set), and POST `/api/v1/reviews/send-back` (`ticketIds`, 1–500 unique UUIDs, response `{count}`). Add generated ExpiredTicketItem/ExpiredTicketPage schemas carrying expiry and previous status; reuse existing Ticket and decision shapes. Error codes/statuses follow the existing review proposal. Mock expiry fixtures include the Project's current reviewRangeDays; due dates follow D-R8 (working days in the Workspace's time zone). SEND_BACK records are session-only and may be consumed by the later KAN-159 slice. The Ticket Detail implementation is inherited from the explicitly approved KAN-24 branch base; this task does not duplicate that feature.

Use existing session roles and UUID Project memberships, catalog messages, shared form/table/error components, feature barrels and TanStack Query conventions from fe-foundation. Preserve all unrelated endpoints when regenerating the client.

## Definition of Done

- [ ] Current spec approved; every criterion has meaningful named tests under review feature paths.
- [ ] All frontend verification commands pass, generation is deterministic, no test timeout/error suppression or skipped regression hides failures.
- [ ] Automated checks cover queue, Ticket Detail, confirmation, validation, stale/failure/retry and permissions; reports disclose mock-only guarantees and backend dependencies. Manual browser testing is omitted per the user's instruction.
- [ ] STORY-009 passes backend verification, including PostgreSQL tests for scope, atomic decisions and persistence. Verify queue and detail through the real API and verify MSG64 for the writer in Jira.
- [ ] STORY-013 passes backend verification, including PostgreSQL tests for scope, the atomic send-back batch, the recalculated due date and the SEND_BACK decision.
- [ ] STORY-015 passes backend and frontend verification, with a stubbed `LlmClient` for findings, schema mismatch, failure and permissions.
- [ ] Review and test evidence recorded; user approves each feature commit; push/PR only when requested.
