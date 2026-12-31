---
module: knowledge-gap
date: 2026-12-06
owner: BA
---

# Spec: knowledge-gap

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-12-31 | STORY-010 | AC-010.1: the menu entry is "Knowledge Gaps"; AC-010.4: the link is "Back to Knowledge Gaps" | BUG-824 (KAN-717): the rule for capitals of fe-foundation AC-005.6. User decision 31/12 |
| 2026-12-27 | STORY-010 | AC-010.2: an open topic shows "Open" as a tag in the list, as on the detail page; this replaces the "Open" as text part of the 2026-12-24 row; the criterion wording is unchanged | KAN-693 (BUG-696); user decision 27/12 |
| 2026-12-27 | KG2 | A Chatbot question has no Department, so its topics are "No Department" topics, which only Knowledge Managers and the assignee see; topics of Issues keep the Department of their Project. Topics made before keep their Department. No criterion changed (KAN-676) | chatbot AC-018.3. The asker's Department does not tell what a question is about. User decision 27/12; to be reviewed by the module owner in the pull request |
| 2026-12-26 | STORY-001 | AC-001.2 and KG10: the signal of an Issue is stored in the publisher's transaction, not after its commit; AC-001.7 now covers the Chatbot signal and the job queue; new AC-001.10: when the signal of an Issue cannot be stored, the publisher rolls back and its retried job reports the gap again | BUG-516: the signal was lost for good when storing it failed after the commit. User decision 26/12 (KAN-657) |
| 2026-12-24 | STORY-010 | New AC-010.11 and AC-010.12: a topic leads to its answer (Write Solution, Upload document, or how to write it in Jira) | UI review of 24/12: the screen said what is missing but not how to add it. User decision 24/12 |
| 2026-12-24 | STORY-010 | AC-010.2: the two signal columns become one, "Signals (30 days)" with "9 (14 total)"; an open topic shows "Open" as text, and only Closed, Reopened and Overdue are tags | UI review of 24/12: the table was wider than a 1366 px screen and every row carried a tag. User decision 24/12 |
| 2026-12-06 | STORY-001..STORY-010 | Initial spec (WP-13, KAN-512): gap signals from the Chatbot and from Issues without a suggestion, grouping into topics per Department, the Knowledge gap list and detail, assign, close by a link, reopen, rename, hand-over on a Project Manager change, the open count for the Dashboard, and the Knowledge gap screen. Decisions KG1–KG12 | Brief `02-discovery/issue-assist-redesign.md` stories 56–60, 68, 77 and "New modules"; handoff WP-13; chatbot STORY-018 (`ChatbotKnowledgeGapEvent`, WP-05 branch); identity STORY-016 (`ProjectHandedOver`); dashboard-audit AC-006.15 (`KnowledgeGapTopics`, WP-06 branch); notification catalogue N2. User decisions 06/12 (KG1–KG12) |
| 2026-12-08 | STORY-005 | `GapLinks` split into `GapSolutionLinks` (ticket-repository AC-014.6) and `GapWikiLinks` (wiki AC-001.13), one implementer each; AC-005.1 names them. "Proposed shared changes" for triage, identity, ticket-repository and wiki removed: triage STORY-011, identity AC-015.8 and those two criteria now provide them | Cross-check of the Issue Assist specs (`02-discovery/issue-assist-spec-conflicts.md` B4, B8, B9). User, 08/12: fix them all |
| 2026-12-24 | STORY-010 | AC-010.4: a Solution link is plain text for a user who cannot open Ticket Detail | It led a Knowledge Manager to "no permission". System audit, under the user's delegation of 23/12 |

## Decisions (2026-12-06)

| # | Question | Decision |
|---|----------|----------|
| KG1 | Issues without a suggestion | `triage` publishes `TriageKnowledgeGapEvent` after commit for every new Issue whose Confidence is null or below its Project's confidence threshold, Assist on or off (user decision 06/12, 1A). triage STORY-011 publishes it (08/12). |
| KG2 | Topic scope and who sees what | Topics belong to one Department; a signal joins only a topic of its own Department, and a signal with no Department joins only "No Department" topics. A Chatbot question has no Department (27/12, KAN-676); the signal of an Issue has the Department of its Project. A Project Manager sees the topics of the Departments of the Projects they manage (`ProjectMembershipLookup`, `PROJECT_MANAGER`); a Knowledge Manager sees every topic, "No Department" included; an assignee sees the topics assigned to them; an Admin alone sees none (user decision 06/12, 2A). |
| KG3 | Reopen (brief story 59) | A closed topic keeps receiving signals. It reopens when `KNOWLEDGE_GAP_REOPEN_SIGNALS` (default 3) signals that occurred after it was closed fall within `KNOWLEDGE_GAP_REOPEN_DAYS` (default 14) days of each other, at any time after closing (user decision 06/12, 3A). |
| KG4 | Title and centre | The title is the text of the signal that started the topic, at most 120 characters; a Project Manager or Knowledge Manager who sees the topic may rename it. The centre is the mean of the vectors of all the topic's signals, recomputed on every join (user decision 06/12, 4A). |
| KG5 | Examples and privacy (stories 56, 60) | No masking of the text (user decision 06/12, 5): an example shows the question or Issue summary as received. "Anonymised" means no asker: the module never receives, stores or shows who asked (no user id, name or email; no Reporter). An Issue example also shows its Issue key. The detail shows the 5 newest examples. Signals are kept as long as their topic; no retention job. |
| KG6 | Assign and close (stories 57, 58) | A Project Manager or Knowledge Manager who sees the topic assigns it, with a required due date of today or later, to an Active Account holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER; reassigning is allowed. The assignee, or a Project Manager or Knowledge Manager who sees the topic, closes it by linking one Published Solution or one Wiki page that the closer can open (user decision 06/12, 6A). |
| KG7 | Topics that are noise | No Dismiss action (user decision 06/12, 7A): a topic is closed only by a link. Out of Scope. |
| KG8 | Notifications | `KNOWLEDGE_GAP_ASSIGNED` (catalogue N2) on assignment, reassignment and hand-over; a new type `KNOWLEDGE_GAP_REOPENED` to the assignee of a reopened topic (user decision 06/12, 8B; "Proposed shared changes" to notification). No notification for a new topic. |
| KG9 | Hand-over (identity AC-016.6, brief story 77) | On `ProjectHandedOver`, the open topics of the Project's Department assigned to the previous Project Manager move to the first recipient by full name (else email), keeping their due dates; nothing moves while the previous Project Manager still manages another Project of that Department (user decision 06/12, 9A). |
| KG10 | Processing | The listener stores a Chatbot signal after the publisher's commit, in its own transaction, and the signal of an Issue in the publisher's transaction (user decision 26/12, BUG-516); after the commit it queues a `worker` job that groups it; a failed grouping is retried by the worker queue; a signal already received (same `answerId` or Issue key) is ignored; an ungrouped signal is not shown (user decision 06/12, 10A). |
| KG11 | Settings | `KNOWLEDGE_GAP_JOIN_SIMILARITY` (default 0.8), `KNOWLEDGE_GAP_REOPEN_SIGNALS` (default 3), `KNOWLEDGE_GAP_REOPEN_DAYS` (default 14), set by the operator in `.env`; the brief calls these values configurable proposals (user, 06/12: defaults accepted). |
| KG12 | Screen | `/knowledge-gaps`: filters Open / Closed / All (Open by default), "Assigned to me" and Department; sorted by signals of the last 30 days, then by the last signal; each row shows the total count and the last signal time (user, 06/12: defaults accepted). `KnowledgeGapTopics.openCount` with an empty set counts the whole Workspace, as dashboard-audit AC-006.15 expects. |

## Requirements

### Functional
1. The module receives Knowledge gap signals as Spring application events, never by a call from the publisher:
   a Chatbot answer with outcome `NO_SOURCE` (chatbot STORY-018) and a new Issue without a suggestion (triage, KG1).
   Search queries without results are not a signal (brief, Out of Scope).
2. It groups the signals of one Department into topics by the cosine similarity of their vectors with each topic's
   centre (KG2, KG4) in a background job of the `worker` queue (KG10).
3. A Project Manager or Knowledge Manager sees the topics of their scope with how often each was met and examples
   without the asker (KG2, KG5), assigns a topic with a due date (KG6) and may rename it (KG4).
4. A topic is closed only by linking a Published Solution or a Wiki page (KG6, KG7), and reopens when people keep
   asking (KG3).
5. Other modules read from it: dashboard-audit the number of open topics (`KnowledgeGapTopics`), and it moves
   Knowledge gaps on a Project Manager change (identity `ProjectHandedOver`, KG9).
6. It tells people through `NotificationService.notify` only (KG8).

### Non-Functional
1. Tenant isolation: every signal and topic lives in the database of the Workspace bound when the signal was
   received; no endpoint takes a Workspace, and no query reads another Workspace's database.
2. Privacy: no table, response, notification or log line of this module holds the user id, name or email of an
   asker or the Reporter of an Issue (KG5).
3. Logging: the module never writes a signal's text or vector, a topic title or an example to the application log;
   a log line names at most the Workspace id, a signal id or a topic id.
4. Grouping is serialised per Workspace, so two similar signals received together never start two topics (AC-002.7).

## User Stories

### STORY-001: Receive Knowledge gap signals
- As a Project Manager or a Knowledge Manager, I want every Chatbot question without a source and every Issue
  without a suggestion recorded as a signal, so that I see where knowledge is missing (brief story 56).
- Acceptance:
  - AC-001.1: WHEN a `ChatbotKnowledgeGapEvent` is published and its transaction commits, THE backend SHALL store
    in the bound Workspace one signal with kind `CHATBOT_WEB` (source `WEB`) or `CHATBOT_JIRA_APP` (source
    `JIRA_APP`), the `answerId` as its source reference, the `question` as its text, the `queryVector`, the Department
    of AC-001.4, the `projectId` and the `occurredAt` of the event, and no topic.
  - AC-001.2: WHEN a `TriageKnowledgeGapEvent` is published, THE backend SHALL store in the publisher's transaction, in
    the bound Workspace, one signal with kind `ISSUE`, the `issueKey` as its source reference, the `summary` as its
    text, the `issueVector`, the Department of AC-001.4, the `projectId` and the `occurredAt` of the event, and no
    topic.
  - AC-001.3: WHEN a signal is stored, THE backend SHALL queue one `worker` job of handler type
    `knowledge-gap.group` for that signal after the signal's transaction commits.
  - AC-001.4: THE signal's Department SHALL be the first id of the event's `departmentIds`, and none when the list
    is empty.
  - AC-001.5: IF a signal of the same kind group (Chatbot or Issue) with the same source reference is already stored, THEN THE backend SHALL store no second signal and queue no job.
  - AC-001.6: IF the event's text is blank or its vector is null or does not have 1024 dimensions, THEN THE backend SHALL store no signal and SHALL log one WARN naming only the event kind and the Workspace id.
  - AC-001.7: IF storing a Chatbot signal or queueing the job of any signal fails, THEN THE backend SHALL log one ERROR
    naming only the event kind and the Workspace id and SHALL not throw to the publisher, whose stored answer or suggestion result
    stays unchanged (chatbot AC-018.5).
  - AC-001.8: IF the publisher's transaction rolls back, THEN THE backend SHALL store no signal.
  - AC-001.9: THE stored signal SHALL hold no user id, name or email (KG5, Non-Functional 2).
  - AC-001.10: IF storing the signal of a `TriageKnowledgeGapEvent` fails, THEN THE backend SHALL log one ERROR naming
    only the event kind and the Workspace id and SHALL let the publisher's transaction roll back, so that the retried
    suggestion job (tracker AC-011.6) publishes the event again.

### STORY-002: Group signals into topics
- As a Project Manager or a Knowledge Manager, I want similar signals gathered into one topic, so that I see what
  people ask about rather than single questions (brief story 56).
- Acceptance:
  - AC-002.1: WHEN the `knowledge-gap.group` job runs for an ungrouped signal, THE backend SHALL compare its vector
    by cosine similarity with the centre of every topic of the signal's Department (or every "No Department" topic
    when it has none), open and closed alike.
  - AC-002.2: WHEN at least one topic reaches `KNOWLEDGE_GAP_JOIN_SIMILARITY` (default 0.8, inclusive), THE backend SHALL add the signal to the topic with the highest similarity, raise its signal count by one, set its last
    signal time to the latest `occurredAt` of its signals, and recompute its centre as the mean of the vectors of
    all its signals (KG4).
  - AC-002.3: WHEN no topic reaches `KNOWLEDGE_GAP_JOIN_SIMILARITY`, THE backend SHALL create an open topic of the
    signal's Department (or "No Department") with the signal as its only signal, its vector as the centre, a signal
    count of 1, no assignee, and as title the signal's text trimmed and, when longer than 120 characters, cut to
    its first 119 characters followed by "…" (120 characters in all) (KG4).
  - AC-002.4: WHEN two topics reach the same highest similarity, THE backend SHALL add the signal to the topic
    created first.
  - AC-002.5: IF the job runs for a signal that is already grouped or no longer exists, THEN THE backend SHALL change
    nothing and end without error.
  - AC-002.6: IF grouping fails, THEN THE backend SHALL roll back the whole grouping of that signal, leave the signal
    stored and ungrouped, and let the `worker` queue retry the job (worker STORY-002).
  - AC-002.7: WHILE a grouping runs in a Workspace, THE backend SHALL run no other grouping of that Workspace, so
    that two similar signals never start two topics.
  - AC-002.8: THE backend SHALL read `KNOWLEDGE_GAP_JOIN_SIMILARITY` as a number from 0 to 1, and IF it is missing,
    THEN THE backend SHALL use 0.8; IF it is not a number from 0 to 1, THEN THE application SHALL fail to start.
  - AC-002.9: THE backend SHALL show an ungrouped signal in no topic, count, example or response.

### STORY-003: See the Knowledge gaps of my scope
- As a Project Manager or a Knowledge Manager, I want the topics of the Departments I manage with how often each was
  met and examples without the names of the askers, so that I see where knowledge is missing while privacy is kept
  (brief stories 56, 60).
- Acceptance:
  - AC-003.1: WHEN a signed-in user calls `GET /api/v1/knowledge-gaps`, THE backend SHALL return one page of the
    topics the user sees (AC-003.2), each with its id, title, Department (id and name, or null for "No Department"),
    status (`OPEN` or `CLOSED`), `reopened` (true when it was ever reopened), signal count, signal count of the last
    30 days, last signal time, assignee (id and full name, else email, or null), due date (or null) and `overdue`.
  - AC-003.2: THE user SHALL see a topic WHEN the topic's Department is the Department of a Project the user manages
    (`ProjectMembershipLookup.findProjects`, `roleInProject` `PROJECT_MANAGER`), or the user holds
    KNOWLEDGE_MANAGER, or the topic is assigned to the user.
  - AC-003.3: WHEN `status` (`OPEN`, the default; `CLOSED`; `ALL`), `assignedToMe=true` or `departmentId` is given, THE backend SHALL combine them with AND over the topics of AC-003.2; `departmentId=none` SHALL select the
    "No Department" topics.
  - AC-003.4: THE backend SHALL order the topics by signal count of the last 30 days, highest first, then by last
    signal time, newest first, then by id, and SHALL page them with `page` from 0 and `size` default 20, a `size`
    above 100 read as 100.
  - AC-003.5: WHEN a user who sees a topic calls `GET /api/v1/knowledge-gaps/{gapId}`, THE backend SHALL return the
    fields of AC-003.1, the 5 newest examples (each with its text, kind `CHATBOT_WEB`, `CHATBOT_JIRA_APP` or
    `ISSUE`, `occurredAt`, and the Issue key for `ISSUE`), the creation time, and when closed the closing time, the
    closer's name and the link (type `SOLUTION` or `WIKI_PAGE`, id and title), and when reopened the last reopening
    time and the previous link.
  - AC-003.6: THE `overdue` flag SHALL be true only WHILE the topic is open and its due date is before today in the
    Workspace's time zone (`WorkingHours`, stand-in Asia/Ho_Chi_Minh).
  - AC-003.7: WHEN a user calls `GET /api/v1/knowledge-gaps/departments`, THE backend SHALL return the Departments
    of AC-003.2 the user may filter by, by name, and "No Department" only for a Knowledge Manager.
  - AC-003.8: IF the request has no session, THEN THE backend SHALL answer 401 MSG07; IF the user holds none of
    PROJECT_MANAGER, TICKET_RESOLVER and KNOWLEDGE_MANAGER, THEN THE backend SHALL answer 403 MSG08.
  - AC-003.9: IF `gapId` names no topic the user sees, or is not a UUID, THEN THE backend SHALL answer 404 MSG04,
    the same for a topic of another scope as for none.
  - AC-003.10: IF `status`, `assignedToMe`, `departmentId`, `page` or `size` is not a valid value, THEN THE backend SHALL answer 400 MSG06 and read no topic.
  - AC-003.11: THE responses SHALL carry no user id, name or email of an asker or Reporter (KG5); the only people
    named are the assignee and the closer.

### STORY-004: Assign a Knowledge gap
- As a Project Manager or a Knowledge Manager, I want to assign a Knowledge gap to a person with a due date, so that
  someone is responsible for filling it (brief story 57).
- Acceptance:
  - AC-004.1: WHEN a Project Manager or Knowledge Manager who sees an open topic (AC-003.2, not only as its assignee) calls `PUT /api/v1/knowledge-gaps/{gapId}/assignment` with `assigneeId` and `dueDate`, THE backend SHALL store the assignee, the due date, the assigner and the time, replacing an earlier assignment, and SHALL
    return the topic as AC-003.5.
  - AC-004.2: WHEN an assignment is stored with an assignee other than the earlier one, THE backend SHALL call
    `NotificationService.notify` after the commit with that assignee, type `KNOWLEDGE_GAP_ASSIGNED`, target
    `KNOWLEDGE_GAP` (the topic id, its title as title, its Department name as `projectName`), the text "Due <due
    date>", and the event key `assign:<assignment time>`.
  - AC-004.3: WHEN the same assignee is stored with a new due date, THE backend SHALL store it and call no `notify`.
  - AC-004.4: WHEN a user calls `GET /api/v1/knowledge-gaps/assignees?q=`, THE backend SHALL return at most 20
    Active Accounts of the Workspace holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER whose full name
    or email contains `q` (trimmed, case-insensitive), with id, full name and email, ordered by full name.
  - AC-004.5: IF `assigneeId` is missing or `dueDate` is missing, THEN THE backend SHALL answer 400 MSG01 with the
    field, and IF `dueDate` is before today in the Workspace's time zone, THEN 400 `MSG_NEW_KG_1`; nothing SHALL be
    stored.
  - AC-004.6: IF `assigneeId` names no Active Account holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER in the Workspace, THEN THE backend SHALL answer 400 MSG06 and store nothing.
  - AC-004.7: IF the topic is closed, THEN THE backend SHALL answer 409 `MSG_NEW_KG_2` and store nothing.
  - AC-004.8: IF the caller sees the topic only as its assignee, or holds neither PROJECT_MANAGER nor KNOWLEDGE_MANAGER, THEN THE backend SHALL answer 403 MSG08 and store nothing; IF the caller does not see it,
    THEN 404 MSG04 (AC-003.9).
  - AC-004.9: IF the `notify` call fails, THEN THE backend SHALL keep the stored assignment and answer as AC-004.1
    (notification N9).

### STORY-005: Close a Knowledge gap by linking knowledge
- As an assignee, I want to see my Knowledge gaps and close one only by linking a Solution or a Wiki page, so that
  the gap is really filled (brief story 58).
- Acceptance:
  - AC-005.1: WHEN the assignee, or a Project Manager or Knowledge Manager who sees the open topic, calls `POST /api/v1/knowledge-gaps/{gapId}/close` with `linkType` `SOLUTION` and the id of a Published Solution the caller can open (`GapSolutionLinks.solution`), or `linkType` `WIKI_PAGE` and the id of a Wiki page the caller can view (`GapWikiLinks.wikiPage`), THE backend SHALL set the topic to `CLOSED` with the closing time, the closer and the
    link (type, id, title), and SHALL return it as AC-003.5.
  - AC-005.2: WHEN a topic is closed, THE backend SHALL keep its assignee, due date, signals and centre.
  - AC-005.3: IF `linkType` or `linkId` is missing, THEN THE backend SHALL answer 400 MSG01 with the field; IF the
    id names no Published Solution or no Wiki page the caller can open, THEN 400 `MSG_NEW_KG_3`; nothing SHALL be
    stored.
  - AC-005.4: IF the topic is already closed, THEN THE backend SHALL answer 409 `MSG_NEW_KG_2` and store nothing.
  - AC-005.5: IF the caller is neither the assignee nor a Project Manager or Knowledge Manager who sees the topic, THEN THE backend SHALL answer 403 MSG08, or 404 MSG04 when the caller does not see it, and store nothing.
  - AC-005.6: THE backend SHALL offer no other way to close a topic (KG7).

### STORY-006: Reopen a Knowledge gap when people keep asking
- As a Project Manager, I want a closed Knowledge gap reopened when new signals keep arriving, so that a false fix
  is caught (brief story 59).
- Acceptance:
  - AC-006.1: WHEN a signal joins a closed topic (AC-002.2) and the topic then has at least `KNOWLEDGE_GAP_REOPEN_SIGNALS` (default 3) signals with an `occurredAt` after its closing time whose newest and oldest `occurredAt` among the `KNOWLEDGE_GAP_REOPEN_SIGNALS` newest of them are at most `KNOWLEDGE_GAP_REOPEN_DAYS` (default 14) days apart, THE backend SHALL set the topic to `OPEN`, mark it
    `reopened`, store the reopening time, keep the link as the previous link and clear the current link.
  - AC-006.2: WHEN a topic reopens and its assignee is an Active Account, THE backend SHALL keep that assignee,
    clear the due date, and call `NotificationService.notify` after the commit with that assignee, type
    `KNOWLEDGE_GAP_REOPENED`, target `KNOWLEDGE_GAP` (as AC-004.2), the text "Reopened after <n> new signals", and
    the event key `reopen:<reopening time>`.
  - AC-006.3: IF a topic reopens with no assignee or an assignee who is not Active, THEN THE backend SHALL leave it
    unassigned with no due date and call no `notify`.
  - AC-006.4: WHILE fewer than `KNOWLEDGE_GAP_REOPEN_SIGNALS` signals after closing fall within `KNOWLEDGE_GAP_REOPEN_DAYS` days of each other, THE topic SHALL stay closed while its signal counts still rise.
  - AC-006.5: IF the `notify` call fails, THEN THE backend SHALL keep the topic reopened (notification N9).
  - AC-006.6: THE backend SHALL read `KNOWLEDGE_GAP_REOPEN_SIGNALS` as a whole number of at least 1 and
    `KNOWLEDGE_GAP_REOPEN_DAYS` as a whole number of at least 1, 3 and 14 when missing; IF either is invalid, THEN
    THE application SHALL fail to start.

### STORY-007: Rename a Knowledge gap
- As a Project Manager or a Knowledge Manager, I want to give a topic a clear title, so that the list reads well
  even though the first question started it (KG4).
- Acceptance:
  - AC-007.1: WHEN a Project Manager or Knowledge Manager who sees a topic (not only as its assignee) calls `PUT /api/v1/knowledge-gaps/{gapId}/title` with a `title` of 1 to 120 characters after trimming, THE backend SHALL store the trimmed title and return the topic as AC-003.5.
  - AC-007.2: IF the trimmed `title` is empty, THEN THE backend SHALL answer 400 MSG01; IF it is longer than 120
    characters, THEN 400 MSG02 with `max_length` 120; nothing SHALL be stored.
  - AC-007.3: IF the caller sees the topic only as its assignee or not at all, THEN THE backend SHALL answer 403
    MSG08 or 404 MSG04 as AC-004.8 and store nothing.
  - AC-007.4: WHEN a signal later joins a renamed topic, THE backend SHALL keep the stored title.

### STORY-008: Move Knowledge gaps when a Project Manager changes
- As an Admin, I want the Knowledge gaps of a Project Manager who leaves a Project handed to the new Project Manager,
  so that nothing is orphaned (brief story 77; identity AC-016.6).
- Acceptance:
  - AC-008.1: WHEN identity publishes `ProjectHandedOver` and its run commits, THE backend SHALL take as the
    Project's Department the `departmentId` of that Project in `ProjectMembershipLookup.findProjects` of a
    recipient, and as the new assignee the recipient first by full name, else email, then by id.
  - AC-008.2: WHEN the previous Project Manager manages no other Project of that Department, THE backend SHALL
    assign to the new assignee every open topic of that Department assigned to the previous Project Manager,
    keeping each due date, and SHALL call `NotificationService.notify` once per moved topic as AC-004.2 with the
    event key `handover:<previous Account id>:<event time>`.
  - AC-008.3: IF the previous Project Manager still manages another Project of that Department, THEN THE backend SHALL move no topic.
  - AC-008.4: IF the event has no recipient, or the Project's Department cannot be found, THEN THE backend SHALL
    move no topic and log one WARN naming only the Project id.
  - AC-008.5: WHEN the same `ProjectHandedOver` is published again (identity AC-016.4), THE backend SHALL move no
    topic a second time and send no second notification.
  - AC-008.6: IF moving fails, THEN THE backend SHALL roll back all moves of that event, log one ERROR naming only
    the Project id, and not throw to identity.

### STORY-009: The number of open Knowledge gaps for the Dashboard
- As a Project Manager or an Admin, I want the Dashboard to show the number of Knowledge gaps, so that I know where
  to improve (brief story 68; dashboard-audit AC-006.15).
- Acceptance:
  - AC-009.1: WHEN dashboard-audit calls `KnowledgeGapTopics.openCount(departmentIds)` with a non-empty set, THE backend SHALL return the number of open topics of those Departments in the bound Workspace.
  - AC-009.2: WHEN `openCount` is called with an empty set, THE backend SHALL return the number of open topics of
    the whole Workspace, "No Department" topics included.
  - AC-009.3: IF `departmentIds` is null or no Workspace is bound, THEN THE service SHALL throw an
    `IllegalArgumentException`, or the exception `TenantScope` throws, and count nothing.
  - AC-009.4: THE service SHALL only read and SHALL not check the caller's access; the caller applies its own
    scope rules (dashboard-audit AC-004.2 to AC-004.7).

### STORY-010: The Knowledge gap screen
- As a Project Manager, a Knowledge Manager or an assignee, I want one screen to see, assign, rename and close
  Knowledge gaps, so that I act on them without leaving T-Solve (brief stories 56–58, 60).
- Acceptance:
  - AC-010.1: WHERE the user holds PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER, THE web app SHALL show a
    menu entry "Knowledge Gaps" that opens `/knowledge-gaps`.
  - AC-010.2: WHEN `/knowledge-gaps` opens, THE web app SHALL list the topics of AC-003.1 in the server's order
    with title, Department (or "No Department"), status with a "Reopened" mark, signals of the last 30 days, total
    signals, last signal time, assignee and due date, an overdue due date shown as overdue.
    Labels: the Department filter's empty choice "All Departments"; the columns "Signals (30 days)", which shows
    "<last 30 days> (<total> total)", and "Last signal"; the overdue mark "Overdue". The table SHALL fit a 1366 px wide
    screen without sideways scroll.
  - AC-010.3: WHEN the user changes the status filter (Open, Closed, All), "Assigned to me" or the Department filter, THE web app SHALL reload the list from page 0 with those filters and keep them in the URL.
  - AC-010.4: WHEN the user opens a topic, THE web app SHALL show its detail (AC-003.5): the examples with their
    kind and time, an Issue example's key as a link to its Issue Assist detail, and the link or previous link as a
    link to the Solution (`/tickets/<id>`) or Wiki page; a user with neither the Ticket Resolver nor the Project
    Manager role, who cannot open Ticket Detail, sees the Solution's title as text. The detail offers a "Back to Knowledge Gaps" link.
  - AC-010.5: WHERE the user may assign the topic (AC-004.1), THE web app SHALL offer "Assign" with an assignee
    search (AC-004.4) and a required due date no earlier than today, and WHERE the user may rename it (AC-007.1),
    "Rename" with a 120-character limit.
  - AC-010.6: WHERE the user may close the open topic (AC-005.1), THE web app SHALL offer "Close" asking for a
    Published Solution or a Wiki page to link, with no way to close without one. The dialog's tabs are "Solution", "Wiki page"
    and "Paste a link" (OD4 C, labels agreed 11/12).
  - AC-010.7: IF an action answers an error, THEN THE web app SHALL show the error's message from the catalog
    (MSG01, MSG02, MSG04, MSG06, MSG08, `MSG_NEW_KG_1` to `MSG_NEW_KG_3`) and keep the dialog's input.
  - AC-010.8: IF the list or the detail fails to load, THEN THE web app SHALL show MSG06 with a retry, and IF the
    list is empty, THEN it SHALL show `MSG_NEW_KG_4`.
  - AC-010.9: THE web app SHALL show every title and example as text, never as HTML.
  - AC-010.10: THE MSW mock SHALL serve the endpoints of Interface Contracts with seeded topics of two Departments,
    one "No Department" topic, a closed and a reopened topic, and the errors of STORY-003 to STORY-007.
  - AC-010.11: WHERE the user is a Project Manager, THE detail of an open topic SHALL offer "Write Solution", which opens
    Manual entry with the topic's title and its first example as Title and Description; WHEN that entry is published,
    THE web app SHALL offer "Close the Knowledge gap", which opens the topic with the Close dialog.
  - AC-010.12: WHERE the user is a Knowledge Manager, THE detail of an open topic SHALL offer "Upload document", which
    opens Upload Documents; WHERE the user is only a Ticket Resolver, it SHALL say that the Solution is written on a
    Jira issue in the T-Solve panel, with a link to an example issue when there is one.

## Out of Scope
- Search queries without results as a signal (brief, Out of Scope); a Not helpful rating, a Complex reason other
  than KG1 and a failed Chatbot answer (chatbot Requirement 4).
- Dismissing a topic that is not a real gap, merging or splitting topics, moving a signal between topics (KG7).
- Masking personal data inside a question or Issue summary (KG5); a retention job for signals.
- A notification for a new topic; email for Knowledge gap notifications (catalogue N2: no email); reminders before
  a due date.
- An AI-written topic title; recomputing topics when the join similarity setting changes (existing topics keep
  their signals).
- Reassigning the topics of an Account that is deactivated (the Project Manager or Knowledge Manager reassigns them
  by hand), and moving topics of a Department that is deleted.
- Deleting a topic; the Admin's access to the screen (KG2).
- Writing the Solution or Wiki page itself (ticket-review, wiki).

## Interface Contracts

### Exposed by this module

**Event listeners** (no module calls this one; module.md decompose decision):
- `ChatbotKnowledgeGapEvent` (chatbot STORY-018), listened to after commit, as is.
- `TriageKnowledgeGapEvent` (KG1, triage STORY-011), listened to after commit.
- `ProjectHandedOver` (identity STORY-016), listened to after commit.

**Service for dashboard-audit** (AC-006.15 there), in `vn.tsolve.knowledgegap.service`:

```java
public interface KnowledgeGapTopics {
    /** Open topics of these Departments (Department public ids); an empty set = the whole Workspace. */
    long openCount(Set<UUID> departmentIds);
}
```

**REST** (each in `frontend/openapi/tsolve-api.yaml`, tag `knowledge-gap`; 401 MSG07; roles PROJECT_MANAGER,
TICKET_RESOLVER, KNOWLEDGE_MANAGER, else 403 MSG08):
- `GET /api/v1/knowledge-gaps?status=OPEN|CLOSED|ALL&assignedToMe=&departmentId=<uuid>|none&page=&size=` →
  `KnowledgeGapPage` (`PagedModel` of `KnowledgeGap`).
- `GET /api/v1/knowledge-gaps/{gapId}` → `KnowledgeGapDetail`.
- `GET /api/v1/knowledge-gaps/departments` → `[{id (null for No Department), name}]`.
- `GET /api/v1/knowledge-gaps/assignees?q=` → `[{id, fullName, email}]`.
- `PUT /api/v1/knowledge-gaps/{gapId}/assignment` `{assigneeId, dueDate (yyyy-MM-dd)}` → `KnowledgeGapDetail`.
- `PUT /api/v1/knowledge-gaps/{gapId}/title` `{title}` → `KnowledgeGapDetail`.
- `POST /api/v1/knowledge-gaps/{gapId}/close` `{linkType: SOLUTION | WIKI_PAGE, linkId}` → `KnowledgeGapDetail`.

```yaml
KnowledgeGap:
  id: uuid
  title: string
  department: {id: uuid, name: string} | null      # null = No Department
  status: OPEN | CLOSED
  reopened: boolean
  signalCount: integer
  signalCountLast30Days: integer
  lastSignalAt: date-time
  assignee: {id: uuid, name: string} | null        # full name, else email
  dueDate: date | null
  overdue: boolean
KnowledgeGapDetail: KnowledgeGap +
  createdAt: date-time
  examples: [{text: string, kind: CHATBOT_WEB | CHATBOT_JIRA_APP | ISSUE, occurredAt: date-time, issueKey: string | null}]  # 5 newest
  closedAt: date-time | null
  closedBy: string | null                           # full name, else email
  link: {type: SOLUTION | WIKI_PAGE, id: uuid, title: string} | null
  reopenedAt: date-time | null
  previousLink: {type, id, title} | null
```

Errors follow the Problem contract: 400 MSG01 (required, with field), MSG02 (too long), MSG06 (bad parameter),
`MSG_NEW_KG_1`, `MSG_NEW_KG_3`; 401 MSG07; 403 MSG08; 404 MSG04; 409 `MSG_NEW_KG_2`.

Messages (provisional keys, decision D3; texts for the fe-foundation catalog):
- `MSG_NEW_KG_1`: "The due date cannot be in the past."
- `MSG_NEW_KG_2`: "This Knowledge gap is closed."
- `MSG_NEW_KG_3`: "Choose a Published Solution or a Wiki page you can open."
- `MSG_NEW_KG_4`: "No Knowledge gaps here."

**Tenant tables** (Liquibase changeset `NNN-knowledge-gap.sql`, author `knowledge-gap`; one database per Workspace,
so no `workspace_id`):

```sql
knowledge_gap_topic
  knowledge_gap_topic_id UUID PK DEFAULT gen_random_uuid()
  department_id     UUID NULL          -- Department public id; NULL = No Department
  title             VARCHAR(120) NOT NULL
  centre            vector(1024) NOT NULL
  status            VARCHAR(10) NOT NULL CHECK (status IN ('OPEN','CLOSED'))
  signal_count      INTEGER NOT NULL
  last_signal_at    TIMESTAMPTZ NOT NULL
  assignee_id       UUID NULL          -- Account id
  due_date          DATE NULL
  assigned_by       UUID NULL
  assigned_at       TIMESTAMPTZ NULL
  closed_at         TIMESTAMPTZ NULL
  closed_by         UUID NULL
  link_type         VARCHAR(10) NULL CHECK (link_type IN ('SOLUTION','WIKI_PAGE'))
  link_id           UUID NULL
  link_title        TEXT NULL
  reopened_at       TIMESTAMPTZ NULL
  previous_link_type VARCHAR(10) NULL
  previous_link_id  UUID NULL
  previous_link_title TEXT NULL
  created_at        TIMESTAMPTZ NOT NULL
knowledge_gap_signal
  knowledge_gap_signal_id UUID PK DEFAULT gen_random_uuid()
  kind              VARCHAR(20) NOT NULL CHECK (kind IN ('CHATBOT_WEB','CHATBOT_JIRA_APP','ISSUE'))
  source_ref        TEXT NOT NULL      -- answerId for the Chatbot, Issue key for ISSUE
  department_id     UUID NULL
  project_id        UUID NULL
  text              TEXT NOT NULL
  vector            vector(1024) NOT NULL
  occurred_at       TIMESTAMPTZ NOT NULL
  received_at       TIMESTAMPTZ NOT NULL
  topic_id          UUID NULL FK knowledge_gap_topic  -- NULL = not grouped yet
  UNIQUE (source_group, source_ref)   -- source_group: CHATBOT for both Chatbot kinds, ISSUE (AC-001.5)
```

**Worker job:** handler type `knowledge-gap.group` (`TenantJobHandler`, record id = signal id).

**Settings** (`.env.example`, `application.yml`): `KNOWLEDGE_GAP_JOIN_SIMILARITY=0.8`,
`KNOWLEDGE_GAP_REOPEN_SIGNALS=3`, `KNOWLEDGE_GAP_REOPEN_DAYS=14`.

**Frontend:** `frontend/src/features/knowledge-gap/**`, route `/knowledge-gaps` (and `/knowledge-gaps/<id>` for a
notification's link, notification "Targets and links").

### Required from other modules
- `platform`: `TenantContext` / `TenantScope`, the bound Workspace in listeners and jobs.
- `chatbot` (WP-05): `vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent(UUID answerId, String question,
  float[] queryVector, List<UUID> departmentIds, UUID projectId, Source source, Instant occurredAt)`, published in
  the transaction that stores a `NO_SOURCE` answer (chatbot AC-018.1–018.6).
- `triage` (WP-17, KG1; triage STORY-011):

  ```java
  package vn.tsolve.triage.event;
  public record TriageKnowledgeGapEvent(
          String issueKey,          // Jira issue key
          UUID projectId,           // project.public_id
          List<UUID> departmentIds, // the Project's Department; empty when none
          String summary,           // the Issue summary as triaged; no description, no Reporter
          float[] issueVector,      // bge-m3, 1024 dims: the vector triage embedded (triage AC-005.3)
          Instant occurredAt) {}    // when the suggestion result was stored
  ```

  published once per Issue key, in the transaction that stores the suggestion result, when the Confidence is null or
  below the Project's confidence threshold, Assist on or off. Until then: no Issue signals; tests publish it.
- `identity`: `ProjectMembershipLookup.findProjects(userId)` (the Departments of a Project Manager's Projects,
  AC-003.2, AC-008.1); the Account's Roles and Active state (AC-003.8, AC-004.6); `AccountDirectory` (STORY-015:
  name, email, Active) for assignees and closers; `ProjectHandedOver` (STORY-016); and the port below.
- Ports declared by this module (consumer names the port, handoff §5), in `vn.tsolve.knowledgegap.service`, each with
  a fail-closed stand-in `@ConditionalOnMissingBean` in `service/impl/`:

  ```java
  public interface KnowledgeGapAssignees {      // identity implements (AC-015.8); stand-in: List.of()
      /** Active Accounts holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER matching q, at most limit. */
      List<AssigneeOption> search(String q, int limit);
      boolean isEligible(UUID accountId);
  }
  public record AssigneeOption(UUID id, String fullName, String email) {}

  public interface GapSolutionLinks {          // ticket-repository implements (AC-014.6); stand-in: Optional.empty()
      /** Title of a Published Solution (Ticket UUID) the Account may open (ticket-repository AC-008.1). */
      Optional<String> solution(UUID accountId, UUID solutionId);
  }
  public interface GapWikiLinks {              // wiki implements (AC-001.13); stand-in: Optional.empty()
      /** Title of a Wiki page the Account may view (wiki AC-001.8 rules). */
      Optional<String> wikiPage(UUID accountId, UUID pageId);
  }
  ```

- `ai`: none at run time (the vectors come in the events, bge-m3, 1024 dimensions, ai STORY-002).
- `worker`: `TenantJobService.enqueue("knowledge-gap.group", signalId)` and its retries (worker STORY-002).
- `notification` (WP-14): `NotificationService.notify` with `KNOWLEDGE_GAP_ASSIGNED` and the new
  `KNOWLEDGE_GAP_REOPENED`, target `KNOWLEDGE_GAP`.
- `workspace`: `WorkingHours` for the Workspace's time zone (stand-in Asia/Ho_Chi_Minh).
- `fe-foundation`: the path `knowledgeGaps: '/knowledge-gaps'`, its route and menu entry (AC-010.1), the UI kit, the
  message catalog and the generated transport.

### Proposed shared changes (for the PO; not edited in this work package)
- notification (WP-14): catalogue N2 gains `KNOWLEDGE_GAP_REOPENED` (sender knowledge-gap AC-006.2, target Knowledge
  gap, recipient the assignee, email no, sentence "Knowledge gap reopened"); the Knowledge gap link is
  `/knowledge-gaps/<uuid>`; the `KNOWLEDGE_GAP_ASSIGNED` row names knowledge-gap AC-004.2 and AC-008.2.
- chatbot (WP-05): none; the event is used as is.
- dashboard-audit (WP-06): `KnowledgeGapTopics.openCount(Set<UUID>)` as above, `long` instead of a nullable answer
  (its stand-in keeps answering null).
- fe-foundation: `knowledgeGaps: '/knowledge-gaps'` in `shared/routing/paths.ts`, the menu entry of AC-010.1, and
  `MSG_NEW_KG_1` to `MSG_NEW_KG_4` in `frontend/src/shared/messages/catalog.ts`.
- Brief, "Modules touched" / module.md: Search queries without results stay out (no change); module.md
  "Responsibilities" reads "Tell the assignee about an assignment or a reopened topic through `notification`".

## Definition of Done
- [ ] Every acceptance criterion has a test whose name starts with its AC id
- [ ] `bun harnessclaude/hooks/sdd.ts trace knowledge-gap` passes
- [ ] Listener and job tests publish both events and `ProjectHandedOver` and run the grouping through real JobRunr
      and PostgreSQL with pgvector (Seam 2), two Workspaces included
- [ ] Screen tests with MSW behind the generated client (Seam 3)
- [ ] Backend quick checks and the frontend checks pass; `npm run generate:api` leaves no diff

<!-- ACCEPTANCE CRITERIA: one testable statement per item, id AC-<story>.<n> (never reuse a
     removed id), in EARS form: THE <system> SHALL <response>, optionally led by
     WHEN <trigger>, WHILE <state>, IF <unwanted condition> THEN, or WHERE <feature is included>.
     A story with a WHEN criterion also gets an IF … THEN criterion for its failure path.
     SPEC EDIT RULE: Any edit to this file that changes business logic, requirements, stories, or
     acceptance criteria MUST add a new row to the Changelog table above. Once the user has approved
     the spec, any edit locks the module's code until they approve the new version. -->
