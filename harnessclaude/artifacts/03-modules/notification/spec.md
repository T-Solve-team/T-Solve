---
module: notification
date: 2026-12-05
owner: BA
---

# Spec: notification

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2027-01-01 | N2 | N2: fourteen types — new `JIRA_APP_REMOVED` with the new target Workspace (KAN-731) | Admins must learn at once that Issue Assist stopped (workspace AC-023.6); user decision 01/01: in T-Solve and by email |
| 2026-12-14 | STORY-004, STORY-005 | AC-004.4 reworded: only a notification whose `link` is null is shown without a link; the Knowledge gap screen has shipped, so its notifications follow AC-004.1 (BUG-468). New AC-005.11: an Issue Assist notice with a blank issue key is still stored and emailed, keyed by its event key, with no in-app link and neither email button (BUG-459); AC-003.2 and the `Notification.link` field become nullable for that case; table "Targets and links" follows | Notification module evaluation (#553): BUG-459 and BUG-468. User decision 14/12 (Phạm Tùng Dương): send the email without "Open in Jira" for a blank key; link Knowledge gap notifications |
| 2026-12-09 | — (N4) | N4: the deadline notice covers tickets due after today and at most N working days away, as ticket-review AC-020.4 | Review of PR #464 (ticket-review changelog 2026-12-09); approved by the user |
| 2026-12-08 | STORY-001 (N2) | Catalogue senders name the ticket-review criteria (AC-010.1, AC-020.1–020.4); the two "Proposed shared changes" for ticket-review are removed, because ticket-review now calls `notify` itself. No criterion changed | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A1, A7, fix F1), applied in ticket-review 08/12 |
| 2026-12-05 | STORY-001..STORY-007 | Initial spec (WP-14, KAN-513): `NotificationService.notify` and the shared catalogue of ten notification types (N2), the in-app bell, the notification list, opening the target, action emails for seven types through the `worker` outbox, retention, access and privacy. Decisions N1–N10 (N10 from the builder check) | Issue Assist redesign, brief `02-discovery/issue-assist-redesign.md` stories 35, 43, 57, 61–64, 77, 96 and `module.md`; user decisions 05/12 (N1 no shared event table, N2 catalogue, N3 notification sends the review emails, N4 deadline notice from JOB-02 with N working days, N5 polling, N6 list filter and retention, N7 links and English emails) |
| 2026-12-05 | STORY-002, STORY-007 | N5: the bell is updated in real time over Server-Sent Events fed by PostgreSQL `LISTEN/NOTIFY` instead of 60-second polling; AC-002.3 and AC-002.5 reworded; AC-002.7 to AC-002.10 and AC-007.6 added; `GET /api/v1/notifications/stream` added; real-time push removed from Out of Scope; Caddy timeout exemption proposed to `platform`. N2 says eleven types | PO review of PR #398 (Hiếu, "realtime"); user decision 05/12 (SSE + `LISTEN/NOTIFY`) |
| 2026-12-07 | STORY-005 | Merge with the cross-check (#428): the Reject and Request Changes emails keep "Update in Jira" (AC-005.10, KAN-464) next to "Open in T-Solve"; AC-005.3 and AC-005.9 follow; the Issue link stays `/issue-assist/<issueKey>` | user decision 07/12 (Duong), revising the button decision of the row below |
| 2026-12-07 | STORY-005, N2 | N2: thirteen types — new `KNOWLEDGE_GAP_REOPENED` (knowledge-gap AC-006.2) and `DEFAULT_RESOLVER_CLEARED` (project-integration AC-020.3); the `KNOWLEDGE_GAP_ASSIGNED` row names its senders. "Targets and links": the Knowledge gap link is `/knowledge-gaps/<uuid>`, a Project's link depends on the type. `NotificationTarget` gains the optional `jiraIssueKey` of a Solution; new AC-005.10: the Reject and Request Changes emails also carry "Update in Jira" (was ticket-review AC-010.8), so the move of the review emails (N3) keeps the KAN-464 button. Table `notification` gains `jira_issue_key` | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` A1, B12, fixes F1 and F-B B12): knowledge-gap KG8 and project-integration AC-020.3 call types the catalogue did not have; KAN-464 sends the author to the Jira issue. Asked by the user (Đặng Nhật Minh) 07/12; module owner Phạm Tùng Dương to be told |
| 2026-12-07 | STORY-001, STORY-002, STORY-003, STORY-004, STORY-005 | Return immediately for empty recipients, use background fetch-based SSE and stop retries on stream 401, use the Issue Assist detail permalink, and settle the migrated review email buttons and subject fallback | user decision 07/12 (Duong) |

## Decisions (2026-12-05)

| # | Question | Decision |
|---|----------|----------|
| N1 | The "shared event table" of the brief | No shared table (user decision 05/12). Each module keeps its own history: the Issue timeline in `issue_assist_event` (tracker TR8), review history in `ticket_decision` (ticket-review), the Audit Log in `audit_log_entry` (dashboard-audit). This module owns only the table `notification` and receives events by a direct call to `NotificationService.notify` from the sender. The shared part is the **catalogue of notification types** (N2), which every sender uses by name. The brief's wording goes to "Proposed shared changes". |
| N2 | The notification types | The fourteen types of the table "Notification types" below, with their target, recipients and whether an email is sent (user decision 05/12; `KNOWLEDGE_GAP_REOPENED` and `DEFAULT_RESOLVER_CLEARED` added 07/12 for knowledge-gap and project-integration; `JIRA_APP_REMOVED` added 01/01 for workspace). The sender picks the recipients; this module never computes them. |
| N3 | The existing review email (ticket-review STORY-010, KAN-155) | This module sends every email of the catalogue, the Reject and Request Changes emails included, with one shared layout taken from the KAN-155 email (user decision 05/12). ticket-review stops composing them and calls `notify` with SOLUTION_REJECTED or SOLUTION_CHANGES_REQUESTED instead ("Proposed shared changes"). |
| N4 | Who detects REVIEW_DEADLINE_NEAR | ticket-review's nightly JOB-02 calls `notify` for each Ticket in Pending review whose review due date is after today and at most N working days away, N = `REVIEW_DEADLINE_NOTICE_DAYS` (default 1), once per Ticket and due date (user decision 05/12; "Proposed shared changes"). This module has no job reading another module's table. |
| N5 | How the bell refreshes | Real time (PO review of PR #398; user decision 05/12): the browser keeps one Server-Sent Events stream open to the web process, `GET /api/v1/notifications/stream`. Whatever process changes an Account's notifications (web or worker) runs `pg_notify` on the Workspace database after its transaction commits, naming only the recipient Account UUIDs; each web replica `LISTEN`s on the database of every Workspace that has at least one open stream on it, and pushes the new unread count to that Account's open streams. No WebSocket, no new Maven or npm dependency (Spring MVC `SseEmitter`, the PostgreSQL JDBC driver, and the browser's fetch-based SSE transport). The stream carries the unread count only; the dropdown and the list reload through the REST endpoints. |
| N6 | List filter, read state and retention | Filter Unread / All only, no type filter; newest first; mark one as read (opening it also marks it read) and mark all as read; a nightly job deletes notifications older than `NOTIFICATION_RETENTION_DAYS` (default 90); the bell's dropdown shows the 5 newest and "See all" (user decision 05/12). |
| N7 | Where a notification leads, and the email language | The in-app item and the email both open the T-Solve screen of the target (table "Targets and links"); emails of an Issue type also carry "Open in Jira". Emails are in English (user decision 05/12). |
| N8 | Access (brief story 63) | From `module.md`: the sender passes only recipients who may see the target; this module drops recipients who are not Active Accounts of the bound Workspace; the target's own screen checks access again when the notification is opened. A notification stores only the target's title and the short text the sender passes, never the target's content. |
| N9 | When `notify` writes, and its failures | The notification rows are written after the sender's transaction commits (at once when there is none), in their own transaction; the emails are queued after those rows commit. A failure of this module never fails or rolls back the sender's action. |
| N10 | The sentence of each type | The column "Sentence" of the catalogue; the in-app item shows "<sentence>: <target title>" (Decided in planning, builder check 05/12). |

### Notification types

| Type | Sender (criterion) | Target | Recipients chosen by the sender | Email | Sentence (AC-003.4, AC-005.2) |
|------|--------------------|--------|---------------------------------|-------|-------------------------------|
| ISSUE_HANDED_OVER | tracker AC-021.1, AC-021.2 | Issue | the Resolver the Issue is handed to, or every Resolver of the Project when there is none | yes | Issue handed to you |
| ISSUE_ACTION_FAILED | tracker AC-017.6, AC-018.8, AC-019.5, AC-021.5 | Issue | the Project Managers of the Project | yes | Action failed in Jira |
| SOLUTION_WAITING_REVIEW | ticket-review AC-020.1 | Solution | the Project Managers of the Project | no | Solution waiting for your review |
| REVIEW_DEADLINE_NEAR | ticket-review AC-020.4, JOB-02 (N4) | Solution | the Project Managers of the Project | yes | Review deadline is near |
| SOLUTION_CHANGES_REQUESTED | ticket-review AC-010.1 (N3) | Solution | the author | yes | Changes requested |
| SOLUTION_REJECTED | ticket-review AC-010.1 (N3) | Solution | the author | yes | Solution rejected |
| SOLUTION_APPROVED | ticket-review AC-010.1 | Solution | the author | no | Solution approved |
| SOLUTION_NEEDS_UPDATE | ticket-review AC-020.2 (on AC-017.3) | Solution | the author and the Project Managers of the Project | yes | Solution needs update |
| SOLUTION_UPDATE_ASSIGNED | ticket-review AC-020.3 (on AC-018.2) | Solution | the assignee | yes | Solution update assigned to you |
| KNOWLEDGE_GAP_ASSIGNED | knowledge-gap AC-004.2, AC-008.2 (brief story 57) | Knowledge gap | the assignee | no | Knowledge gap assigned to you |
| KNOWLEDGE_GAP_REOPENED | knowledge-gap AC-006.2 (brief story 59) | Knowledge gap | the assignee | no | Knowledge gap reopened |
| PROJECT_HANDED_OVER | identity AC-016.2 (brief story 77) | Project | the previous and the new Project Manager | no | Project handed over |
| DEFAULT_RESOLVER_CLEARED | project-integration AC-020.3 | Project | the Project Managers of the Project | no | Default Resolver cleared |
| JIRA_APP_REMOVED | workspace AC-023.6 | Workspace | every active Admin of the Workspace | yes | Jira App removed |

### Targets and links

| Target | Identified by | In-app link (path on the Workspace site) | Email buttons |
|--------|---------------|-------------------------------------------|---------------|
| Issue | Jira issue key; without one, the event key (AC-005.11) | Issue Assist detail, `/issue-assist/<issueKey>` (triage AC-009.10); none without an issue key (AC-005.11) | "Open in T-Solve"; "Open in Jira" (<Jira site URL>/browse/<key>, as ticket-review AC-010.8); neither without an issue key (AC-005.11) |
| Solution | Ticket UUID | Solution Detail, `/tickets/<uuid>` | "Open in T-Solve"; for SOLUTION_REJECTED and SOLUTION_CHANGES_REQUESTED also "Update in Jira" (AC-005.10) |
| Knowledge gap | Knowledge gap UUID | the Knowledge gap's detail, `/knowledge-gaps/<uuid>` (knowledge-gap AC-010.4) | "Open in T-Solve" |
| Project | Project UUID | PROJECT_HANDED_OVER: Review, `/review-queue`; DEFAULT_RESOLVER_CLEARED: Project Detail, `/jira-integration/projects/<uuid>` (project-integration AC-013.9) | "Open in T-Solve" |
| Workspace | Workspace UUID | Workspace Settings with the tracker open, `/workspace-settings?tracker=jira` (workspace AC-015.5) | "Open in T-Solve" |

The email link is the Workspace site origin (`TSOLVE_SITE_ORIGIN_TEMPLATE` with the Workspace slug, as the identity
Jira link request builds it) followed by the in-app path.

## Requirements

### Functional
1. Other modules tell a person about work through one service call, `NotificationService.notify`, with a type from
   the shared catalogue (STORY-001).
2. Every signed-in user sees a bell with their unread count in the app header and a dropdown of their newest
   notifications (STORY-002).
3. Every signed-in user lists their notifications, filters them Unread / All and marks them as read (STORY-003).
4. A notification opens the Issue, Solution, Knowledge gap or Review screen it is about (STORY-004).
5. The types that need action are also sent as an email through the `worker` email outbox, the review emails of
   ticket-review included (STORY-005).
6. Old notifications are deleted after the retention period (STORY-006).
7. A notification never reaches or shows anything to a person who may not see it (STORY-007).

### Non-Functional
1. Each acceptance criterion has a test named with its id, and `sdd.ts trace notification` passes.
2. The backend code lives in `vn.tsolve.notification`, adds no Maven dependency and writes only the table
   `notification` of the Workspace database (new tenant changeset); it never reads or writes another module's table.
3. The frontend code lives in `features/notifications`, uses the generated API client, TanStack Query, MSW and the UI
   kit, and adds no npm dependency; the header slot and the new path `/notifications` are `fe-foundation`'s
   (registration files, FE Lead review).
4. The backend `mvn verify` (tests and `spotless:check`) and the frontend `format:check`, `lint`, `typecheck`, `test`,
   `build` and deterministic `generate:api` pass.
5. `notify` returns to the sender without waiting for an email to be sent, and never logs a recipient address, a
   title or the sender's text; logs name only the type, the target id and the number of recipients.
6. The unread count answers in under 200 ms at the 95th percentile for an Account with 10,000 notifications (index on
   recipient and read state).

## User Stories

### STORY-001: Receive a notification from another module
- As a module that needs to tell a person about work, I want one call that stores a notification for each recipient
  and sends the email when the type needs one, so that I never build my own notification or email.
- Acceptance:
  - AC-001.1: WHEN a sender calls `NotificationService.notify` with recipient Account UUIDs and a type of the catalogue (N2) and a target and an optional text, THE backend SHALL store in the bound Workspace one unread notification per distinct recipient with the type, the target type, the target id, the target title, the text, the creation time and no read time.
  - AC-001.2: WHEN `notify` is called inside a sender's transaction, THE backend SHALL store the notifications only after that transaction commits, in their own transaction, and SHALL store nothing when it rolls back (N9).
  - AC-001.3: WHEN `notify` is called with an event key that the same recipient already has for the same type and target, THE backend SHALL store no second notification and queue no second email for that recipient.
  - AC-001.4: IF a recipient UUID names no Active Account of the bound Workspace, THEN THE backend SHALL skip that recipient and still store the notifications of the others (N8).
  - AC-001.5: IF `notify` is called with a nonempty recipient set and any of the following applies: no bound Workspace, a type outside the catalogue, no target id, a blank target title or text longer than 1,000 characters, THEN THE backend SHALL throw an `IllegalArgumentException` before storing anything.
  - AC-001.6: IF storing the notifications fails after the sender's transaction committed, THEN THE backend SHALL log the failure with the type, the target id and the number of recipients only, and SHALL not throw to the sender (N9).
  - AC-001.7: WHEN `notify` is called with an empty recipient set, THE backend SHALL return immediately without validating the other arguments, throwing an error, storing a notification or queueing an email.
  - AC-001.8: THE backend SHALL keep the target title at most 255 characters, cutting a longer title and adding "…".

### STORY-002: See my unread notifications in the bell
- As any signed-in user, I want a bell in the app header with my unread count and my newest notifications, so that I
  know when I have work.
- Acceptance:
  - AC-002.1: WHEN a signed-in user calls `GET /api/v1/notifications/unread-count`, THE backend SHALL return `{count}`, the number of their unread notifications in the signed-in Workspace.
  - AC-002.2: WHEN the app shell loads for a signed-in user, THE frontend SHALL show the bell in the header slot with the unread count as a badge, no badge at 0 and "99+" above 99.
  - AC-002.3: WHILE the app is open, THE frontend SHALL keep one stream `GET /api/v1/notifications/stream` open and SHALL show each unread count it receives as the badge, reloading the open dropdown, without a page reload (N5).
  - AC-002.4: WHEN the user opens the bell, THE frontend SHALL show their 5 newest notifications (read and unread, unread ones marked), each with its text of AC-003.4 and its age, and a link "See all" to `/notifications`; IF they have none, THEN it SHALL show MSG04.
  - AC-002.5: IF the unread count request fails, THEN THE frontend SHALL keep the last count shown (none at first load) and try again when the stream next connects (AC-002.9), without an error message.
  - AC-002.6: IF the caller has no session, THEN THE backend SHALL return 401 (MSG07).
  - AC-002.7: WHEN a signed-in user opens `GET /api/v1/notifications/stream`, THE backend SHALL answer `text/event-stream`, send at once an event `unread-count` with `{count}`, and send a comment line every 25 seconds while the stream is open.
  - AC-002.8: WHEN the unread count of an Account changes because a notification is stored (AC-001.1), marked as read (AC-003.5) or all are marked as read (AC-003.6), in the web or the worker process, THE backend SHALL send an event `unread-count` with the new `{count}` to every open stream of that Account, on any web replica, within 5 seconds of the commit (N5).
  - AC-002.9: IF the stream closes or fails, THEN THE frontend SHALL open it again after 3 seconds, then after doubling waits up to 60 seconds, without an error message, and SHALL show the count the new stream sends first.
  - AC-002.10: WHEN the web app opens or reopens the stream, THE frontend SHALL use a fetch-based SSE transport and send `X-TSolve-Background: 1`. IF the request has no valid session, THEN THE backend SHALL return 401 (MSG07). IF the stream request itself returns 401, THEN THE frontend SHALL stop reconnecting immediately and follow the app's signed-out handling. WHEN the session of an open stream ends, THE backend SHALL close that stream.

### STORY-003: List my notifications and mark them as read
- As any signed-in user, I want a list of my notifications that I can filter and mark as read, so that I keep track
  of what still needs me.
- Acceptance:
  - AC-003.1: WHEN a signed-in user calls `GET /api/v1/notifications` with optional `unread` (boolean) and `page` and `size`, THE backend SHALL return only their notifications of the signed-in Workspace, newest first with the notification UUID as tie-breaker, paged with page 0 and size 20 by default and size at most 100, and only the unread ones when `unread` is true.
  - AC-003.2: WHEN the backend returns a notification, THE backend SHALL include its UUID, type, target type, target id, target title, text, creation time, read time (null when unread) and its in-app link (table "Targets and links"), using `/issue-assist/<issueKey>` for an Issue; the link SHALL be null for an Issue stored without an issue key (AC-005.11).
  - AC-003.3: WHEN the user opens Notifications (`/notifications`), THE frontend SHALL show the list with the filter Unread / All (All by default) kept in the URL, unread rows marked, and "Mark all as read".
  - AC-003.4: WHEN the frontend shows a notification, THE frontend SHALL show the sentence of its type with the target title (for example "Changes requested: <title>"), the sender's text when there is one, and the age, all as plain text.
  - AC-003.5: WHEN the user marks one notification as read, THE frontend SHALL call `POST /api/v1/notifications/{notificationId}/read` and THE backend SHALL set its read time when it has none and return 204; marking a read notification again SHALL return 204 and keep the first read time.
  - AC-003.6: WHEN the user chooses "Mark all as read", THE frontend SHALL call `POST /api/v1/notifications/read-all` and THE backend SHALL set the read time of all their unread notifications in the signed-in Workspace and return `{count}`, the number changed.
  - AC-003.7: IF the notification belongs to another Account or another Workspace or does not exist, THEN THE backend SHALL return 404 (MSG04) and change nothing.
  - AC-003.8: IF `unread`, `page` or `size` is malformed or out of range, THEN THE backend SHALL return 400 (MSG06); IF the caller has no session, THEN 401 (MSG07).
  - AC-003.9: WHILE the list loads, THE frontend SHALL show LoadingState; IF there is no notification, THEN MSG04; IF a request fails, THEN ErrorState with retry; IF a mark-as-read fails, THEN the message of the error (MSG06 when it names none) and the row stays unread.

### STORY-004: Open what a notification is about
- As any signed-in user, I want a notification to open the Issue, Solution, Knowledge gap or Review it is about, so
  that I act at once.
- Acceptance:
  - AC-004.1: WHEN the user opens a notification in the bell or the list, THE frontend SHALL mark it as read (AC-003.5) and navigate to its in-app link (table "Targets and links"), opening `/issue-assist/<issueKey>` for an Issue.
  - AC-004.2: IF marking it as read fails, THEN THE frontend SHALL still navigate to its link.
  - AC-004.3: WHEN the target screen opens, THE target's own module SHALL check the user's access; THE notification module SHALL not decide access to the target (N8).
  - AC-004.4: IF a notification has no in-app link (its `link` is null, AC-005.11), THEN THE frontend SHALL show it without a link and SHALL not mark it as read when it is clicked. A Knowledge gap notification has a link (`/knowledge-gaps/<uuid>`) and follows AC-004.1.

### STORY-005: Get an email for work that needs action
- As a Project Manager, a Resolver or an author, I want an email for events that need my action, so that I act
  without opening T-Solve.
- Acceptance:
  - AC-005.1: WHEN `notify` stores a notification of a type marked "Email: yes" in the catalogue (N2), THE backend SHALL queue after those notifications commit one email per stored notification in the `worker` email outbox (worker STORY-004), addressed to the recipient Account's email; a type marked "no" SHALL queue no email.
  - AC-005.2: WHEN the backend composes an email, THE backend SHALL write it in English with an HTML body and a plain-text body holding the same facts, and the subject "[<target key or title>] <sentence of the type>", where the target key is the Jira issue key of an Issue or the source ticket key of a Solution. For SOLUTION_REJECTED and SOLUTION_CHANGES_REQUESTED, THE backend SHALL use "[<source ticket key or target title>] Your ticket was rejected" and "[<source ticket key or target title>] Changes requested for your ticket", respectively. IF the source ticket key is missing from either review email, THEN THE backend SHALL put the target title in the brackets.
  - AC-005.3: THE HTML part SHALL use the layout of ticket-review AC-010.7 for every type: the T-Solve header, a status badge naming the type, a greeting with the recipient's full name ("Hi there" when none is stored), a card with the target key or title, the Project name when the sender passes one and the event time in the Workspace's time zone, the sender's text under a label of the type ("Rejection reason", "Review comment", "Reason"), the buttons of the table "Targets and links", and a footer naming the Workspace and saying the message is automated; table layout, inline styles, no images or external resources. WHEN the email is for SOLUTION_REJECTED or SOLUTION_CHANGES_REQUESTED, THE HTML part SHALL carry "Open in T-Solve" (subject to AC-005.5) and "Update in Jira" as AC-005.10 states.
  - AC-005.4: THE backend SHALL HTML-escape every stored value placed in the HTML part, keep the line breaks of the sender's text, and replace any line break in the subject with a space.
  - AC-005.5: WHEN the backend includes "Open in T-Solve" in an Issue email, THE link SHALL be the Workspace site origin followed by `/issue-assist/<issueKey>`. IF the Workspace site origin cannot be built (`TSOLVE_SITE_ORIGIN_TEMPLATE` unset or without `{slug}`), THEN THE backend SHALL compose the email without "Open in T-Solve".
  - AC-005.9: IF the Workspace has no usable Jira service account or its site URL is not https or the issue key is blank, THEN THE backend SHALL compose the email without "Open in Jira" (as ticket-review AC-010.8).
  - AC-005.11: IF an Issue Assist hand-over or action-failure notice (ISSUE_HANDED_OVER, ISSUE_ACTION_FAILED) arrives with a blank issue key, THEN THE backend SHALL still store the notification for each recipient, with the Issue's title as target title ("Jira issue" when the title is blank too), the notice's event key as target id, no target key and a null in-app link, and SHALL compose its email without "Open in Jira" (AC-005.9) and without "Open in T-Solve"; WHEN the event key is blank as well, THE backend SHALL store nothing and log the type and the recipient count only.
  - AC-005.10: WHEN the email of SOLUTION_REJECTED or SOLUTION_CHANGES_REQUESTED is composed for a target with a `jiraIssueKey` and the Workspace's Jira site URL is https, THE backend SHALL add the button "Update in Jira" to `<Jira site URL>/browse/<jiraIssueKey>` before "Open in T-Solve"; IF the target has no `jiraIssueKey`, or AC-005.9's conditions hold, THEN THE email SHALL carry only "Open in T-Solve" (as ticket-review AC-010.8, KAN-464).
  - AC-005.6: IF queueing an email fails or job queueing is disabled in the process, THEN THE stored notification SHALL stay and THE backend SHALL log the failure with the type and the notification UUID only.
  - AC-005.7: IF SMTP delivery of a queued email fails, THEN THE `worker` outbox SHALL retry it under worker AC-004.7, and the stored notification SHALL be unaffected.
  - AC-005.8: IF the recipient Account has no email address, THEN THE backend SHALL queue no email for it and keep its in-app notification.

### STORY-006: Delete old notifications
- As a Workspace, I want notifications older than the retention period deleted, so that the table does not grow
  without end.
- Acceptance:
  - AC-006.1: WHEN the nightly notification retention job runs, THE backend SHALL, in each Active Workspace (worker STORY-003), delete the notifications created more than `NOTIFICATION_RETENTION_DAYS` days before the run, read or unread.
  - AC-006.2: THE backend SHALL read `NOTIFICATION_RETENTION_DAYS` at start (90 when unset or blank); IF it is not a whole number of at least 1, THEN THE backend SHALL fail to start with an error naming the variable.
  - AC-006.3: IF the job fails in one Workspace, THEN THE backend SHALL log the Workspace UUID and the error and SHALL still run in the other Workspaces.

### STORY-007: Never show a notification to the wrong person
- As any user, I want T-Solve to check my access when it sends a notification, so that a notification never shows
  what I may not see.
- Acceptance:
  - AC-007.1: THE backend SHALL return, count and change only the signed-in Account's own notifications of the signed-in Workspace in every endpoint of STORY-002 and STORY-003.
  - AC-007.2: THE backend SHALL store a notification only in the database of the Workspace bound when `notify` is called, and SHALL queue its email only to an Account of that Workspace (N8).
  - AC-007.3: THE backend SHALL store of the target only its type, id, title and the sender's text, and SHALL not copy the Solution, Issue or Knowledge gap content (N8).
  - AC-007.4: WHEN an Account is deactivated, THE backend SHALL keep its notifications but queue no new email to it (AC-001.4).
  - AC-007.5: IF a request names a notification of another Account or another Workspace, THEN THE backend SHALL answer as for a missing one (AC-003.7) without saying whether it exists.
  - AC-007.6: THE backend SHALL send on a stream only the unread count of the signed-in Account of that stream's Workspace, and its `pg_notify` payload SHALL carry only recipient Account UUIDs, never a title, a text or an email address (N5, N8).

## Out of Scope
- A shared event table for notifications, Audit Log, review history and the Issue timeline (N1): each sender module
  keeps its own history.
- Choosing recipients or checking their access to the target: the sender does it (N8, `module.md`).
- WebSocket, and pushing the notification itself on the stream: the stream carries the unread count only (N5).
- Operating-system or mobile push notifications.
- A type filter on the list (N6); deleting a single notification by hand.
- Daily email digests and per-type notification settings (brief Out of Scope).
- Email in Vietnamese or per-user language; notification channels other than in-app and email (Slack, push).
- Detecting the review deadline: ticket-review JOB-02 does it (N4).

## Interface Contracts

### Exposed by this module

- `NotificationService.notify(Set<UUID> recipientAccountIds, NotificationType type, NotificationTarget target,
  String text, String eventKey)` — Java service of `vn.tsolve.notification`. It implements the "tell a person" ports
  declared by `tracker` ("Tell a person about a hand-over or a failed action"), `ticket-review` (D-R7, STORY-010 per
  N3) and `ticket-repository`; their log stand-ins are replaced by calls to it. `NotificationType` is the catalogue
  of N2 (ISSUE_HANDED_OVER, ISSUE_ACTION_FAILED, SOLUTION_WAITING_REVIEW, REVIEW_DEADLINE_NEAR,
  SOLUTION_CHANGES_REQUESTED, SOLUTION_REJECTED, SOLUTION_APPROVED, SOLUTION_NEEDS_UPDATE, SOLUTION_UPDATE_ASSIGNED,
  KNOWLEDGE_GAP_ASSIGNED, KNOWLEDGE_GAP_REOPENED, PROJECT_HANDED_OVER, DEFAULT_RESOLVER_CLEARED, JIRA_APP_REMOVED). `NotificationTarget` = (`targetType` ISSUE | SOLUTION | KNOWLEDGE_GAP
  | PROJECT | WORKSPACE, `targetId` — the Jira issue key for ISSUE, else the UUID as text, `title`, optional `key` — the source
  ticket key of a Solution, optional `jiraIssueKey` — the Jira issue of a Solution written from it, for AC-005.10, optional `projectName`). `text` is optional (reason, comment or signal, at most 1,000
  characters). `eventKey` is optional; with it a repeated call is ignored (AC-001.3).
- `GET /api/v1/notifications?unread=&page=&size=` → `NotificationPage` of `Notification` {`id` UUID, `type`,
  `targetType`, `targetId`, `targetTitle`, `text` nullable, `createdAt`, `readAt` nullable, `link` nullable} (AC-003.1,
  AC-003.2).
- `GET /api/v1/notifications/unread-count` → `{count}` (AC-002.1).
- `GET /api/v1/notifications/stream` → `text/event-stream`: event `unread-count`, data `{count}`; a comment line every
  25 seconds (AC-002.7, AC-002.8).
- PostgreSQL channel `notification_changed` on each Workspace database; payload: the changed recipient Account UUIDs
  only (N5, AC-007.6).
- `POST /api/v1/notifications/{notificationId}/read` → 204 (AC-003.5).
- `POST /api/v1/notifications/read-all` → `{count}` (AC-003.6).
- Errors follow the existing Problem contract: 400 MSG06, 401 MSG07, 404 MSG04.
- Tenant table `notification`: `notification_id` UUID PK, `recipient_account_id` UUID, `type`, `target_type`,
  `target_id`, `target_title`, `target_key` nullable, `jira_issue_key` nullable, `project_name` nullable, `text` nullable, `event_key` nullable,
  `created_at`, `read_at` nullable; unique (`recipient_account_id`, `type`, `target_id`, `event_key`) where
  `event_key` is not null; index (`recipient_account_id`, `read_at`, `created_at`).
- Settings `NOTIFICATION_RETENTION_DAYS` (default 90) go to `.env.example`.

### Required from other modules
- `platform`: the bound Workspace (`TenantContext`) and its slug for the email link.
- `identity`: the Account of a UUID with its active state, full name and email, in the bound Workspace.
- `worker`: `EmailOutboxService.queue(OutboundEmail)` (worker STORY-004), the Active Workspaces for the retention job
  (`WorkerTenantService.activeWorkspaceIds()`, STORY-003) and the JobRunr recurring scheduler.
- `workspace`: the Workspace's Jira service account site URL for "Open in Jira" (`JiraServiceAccount.current()`) and
  its time zone for the email time (`WorkingHours`, stand-in Asia/Ho_Chi_Minh).
- `fe-foundation`: the header slot for the bell, the path `/notifications` and its route (every signed-in role), the
  UI kit, the message catalog and the generated transport.
- Senders: `tracker`, `ticket-review`, `ticket-repository`, `knowledge-gap`, `identity` and `project-integration` call
  `notify` with the types of N2 and only recipients who may see the target.

### Proposed shared changes (for the PO; not edited in this work package)
- Brief `issue-assist-redesign.md`, "New modules" and the `notification` row: replace "one shared event table also
  feeding Audit Log, review history and the Issue timeline" by "a shared catalogue of notification types; each module
  keeps its own history" (N1).
- tracker: the `notification` port of "Required from other modules" is `NotificationService.notify` with
  ISSUE_HANDED_OVER and ISSUE_ACTION_FAILED.
- platform (Caddy, AC-014.11): exempt `GET /api/v1/notifications/stream` from the request timeout and response
  buffering, so a stream stays open (N5).
- fe-foundation: add `notifications: '/notifications'` to `shared/routing/paths.ts`, its route and the header slot
  for the bell.
- triage / fe-foundation: expose `/issue-assist/<issueKey>` as the Issue Assist detail route for triage AC-009.10.
- knowledge-gap (WP-13), identity (WP-09) and project-integration (WP-07) already call `notify` with the types of N2
  in their specs; nothing more is asked of them.

## Definition of Done
- [ ] Every acceptance criterion has a test whose name starts with its AC id
- [ ] `bun harnessclaude/hooks/sdd.ts trace notification` passes
- [ ] The log stand-ins of the "tell a person" ports of tracker, ticket-review and ticket-repository are replaced by
      `NotificationService`
- [ ] Backend `mvn verify` and the frontend checks pass; `npm run generate:api` leaves no diff

<!-- ACCEPTANCE CRITERIA: one testable statement per item, id AC-<story>.<n> (never reuse a
     removed id), in EARS form: THE <system> SHALL <response>, optionally led by
     WHEN <trigger>, WHILE <state>, IF <unwanted condition> THEN, or WHERE <feature is included>.
     A story with a WHEN criterion also gets an IF … THEN criterion for its failure path.
     SPEC EDIT RULE: Any edit to this file that changes business logic, requirements, stories, or
     acceptance criteria MUST add a new row to the Changelog table above. Once the user has approved
     the spec, any edit locks the module's code until they approve the new version. -->
