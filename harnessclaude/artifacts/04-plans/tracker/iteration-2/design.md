---
module: tracker
date: 2026-12-09
iteration: 2
---

# Design: tracker — iteration 2 (KAN-544: hand-over, Possible duplicate, reminder and closing)

Master: artifacts/04-plans/tracker/design.md
Spec: artifacts/03-modules/tracker/spec.md (approved; not edited by this plan) · Tasks: `iteration-2/tasks.md`

Scope: STORY-021 (hand-over, reassign, outcome and timeline, `IssueOutcomes`), STORY-020 (the tracker side of
confirming or dismissing a Possible duplicate), STORY-018 (reminder and Closed for no response), and the decisions
they use (TR2, TR4–TR9). Backend only. Out of scope: KAN-543 (Đặng Tấn Bình) — STORY-016 Automatic comment,
STORY-017 answer page, STORY-019 reopen. On `main` (28a33fa6) and on every branch there is no STORY-016 code yet
(`git branch -a`, `git log --all --grep`), so nothing is reused; this plan leaves the seams of "Seams with KAN-543".

## Decisions (OD1–OD11, user decision 09/12)

The spec left these gaps. On 09/12 the user accepted every recommendation; the chosen option is in the "Decided"
column and the other options stay as a record. Only OD9 changes an interface contract: its spec change goes in a
separate PR (Change Mode, Changelog row, `sdd.ts approve tracker`) that the user must approve before Task 28. This
worktree does not edit the spec.

| # | Question (blocks) | Options | Decided (user decision 09/12) and why |
|---|-------------------|---------|----------------|
| OD1 | AC-020.3: how does triage show "the Duplicate link type does not exist / Jira refused the link"? (Task 29) | (a) `confirmDuplicate` throws `IssueAssistActionException` with a failure code (`LINK_TYPE_MISSING`, `JIRA_REFUSED`, `JIRA_UNAVAILABLE`, `NOT_FOUND`); triage maps it to 409 MSG06 (502/503 MSG06 for unavailable) and shows MSG06; the reason is on the timeline · (b) return a result enum and let triage decide · (c) fall back to a "Relates" link when Duplicate is missing | **Decided: (a)**, user decision 09/12. Was the recommendation: triage's design already expects "a Jira refusal throws (AC-020.3)"; the timeline reason (`DUPLICATE_LINK_TYPE_MISSING`, `JIRA_REFUSED_<status>`) says why, so the PM can ask the Jira admin to restore the type. (c) writes a link nobody asked for |
| OD2 | AC-021.2: what does "tell every Resolver" send, and to whom when the Project has no Resolver? (Task 27) | (a) one `ISSUE_HANDED_OVER` to each Resolver of the Project (`ProjectResolvers.resolvers`), text "No Resolver is assigned yet: assign it in Jira", one event key; with no Resolver at all, `ISSUE_ACTION_FAILED` to the Project Managers (reason `NO_RESOLVER`) · (b) the Resolvers and the Project Managers, both `ISSUE_HANDED_OVER` · (c) only the Project Managers | **Decided: (a)**, user decision 09/12. Was the recommendation: it is the recipient rule of the notification catalogue (N2, "every Resolver of the Project when there is none"); the fallback keeps an Issue of a Project without Resolvers from reaching nobody |
| OD3 | AC-021.1: the current Jira assignee is linked to no T-Solve Account — whom does the tracker tell? (Task 27) | (a) keep the assignee, `resolver_id` null, timeline HANDED_OVER with reason `ASSIGNEE_NOT_IN_TSOLVE`, tell nobody (the person already has the Issue in Jira) · (b) also tell every Resolver as in AC-021.2 · (c) tell the Project Managers | **Decided: (a)**, user decision 09/12. Was the recommendation: the Jira assignee owns the Issue where they work; the Issue Assist screen shows the reason |
| OD4 | AC-021.1/021.3: the default Resolver and a reassign target are T-Solve Accounts, but the Jira assignee needs their Jira `accountId`; identity exposes only Jira → Account (`JiraAccountLinkLookup`). (Tasks 25, 27, 28) | (a) identity adds `Optional<String> trackerAccountId(UUID accountId)` to `JiraAccountLinkLookup` (identity spec change, owner Phạm Tùng Dương); the tracker reads it through its port `ResolverJiraAccounts`, adapter in `vn.tsolve.integration`; while no bean exists the inline default answers empty · (b) a tracker class reads `jira_account_links` directly until identity adds the method · (c) no Jira assignment for a T-Solve-chosen Resolver until identity adds it | **Decided: (a)**, user decision 09/12. Was the recommendation: one-method change in the module the user owns, no read of another module's table. While no bean exists (inline default: empty), a hand-over to the default Resolver takes the AC-021.5 path (Resolver kept in T-Solve, reason `RESOLVER_NOT_LINKED`, Project Managers told) |
| OD5 | TR5 "a Resolver has been assigned **by a person**": how is it detected? Jira projects often set a default assignee at creation. (Tasks 31, 33) | (a) an `assignee` change in the issue changelog after the Automatic comment whose author is not the Jira App's own account · (b) any assignee at step time · (c) an assignee different from the one at comment time (needs KAN-543 to store it) | **Decided: (a)**, user decision 09/12. Was the recommendation: a project-lead default assignee and T-Solve's own hand-over assignment (AC-016.2 then dismiss, AC-020.2) do not stop the countdown; a person's assignment does. Two Jira reads per step, two steps per Issue |
| OD6 | AC-018.4/018.5: when is a Reporter or Resolver comment noticed? (Tasks 32, 33) | (a) at each countdown step only (TR4: "each step first reads the Issue"), so at most X or Y working hours late · (b) every tick reads the comments of every running countdown · (c) a Forge `avi:jira:commented:issue` trigger in `jira-app` calls a new tracker endpoint | **Decided: (a)**, user decision 09/12. Was the recommendation for this card: no new trigger, no extra Jira load; the hand-over after a Reporter comment can wait up to X working hours. (c) is the real-time fix and needs jira-app and spec changes — a later change if the user wants it |
| OD7 | AC-018.6 "its Jira connection is lost": what counts? (Task 32) | (a) no Jira App account (`JiraServiceAccount.current()` empty) or a step's Jira call answers 401 → the Workspace's countdown pauses (marker `jira_lost_at`, cleared when `/myself` answers 2xx again); 403/404 are per-Issue refusals; 5xx/429/timeout retry the step at the next tick (at most 3 attempts) · (b) also 5xx/429/timeout pause the whole countdown · (c) only the missing account | **Decided: (a)**, user decision 09/12. Was the recommendation: a lost credential is the case where T-Solve "cannot hear" the Reporter; a transient error costs at most one tick (15 min) and AC-018.8 covers a lasting one |
| OD8 | AC-020.2 "the stored Confidence reaches the Project's threshold and no label `tsolve-asked`": read the current threshold, or use the stored reason? (Task 30) | (a) post only when the stored complex reason is `POSSIBLE_DUPLICATE` and a suggested solution is stored — by T4's reason order that means Assist on, not asked before, Confidence ≥ threshold and no PROJECT-scope source · (b) read the current threshold (triage's `AssistSettings`; a tracker → triage dependency, a cycle) and the label · (c) both | **Decided: (a)**, user decision 09/12. Was the recommendation: no cycle; it also keeps a Security-Level Solution (reason RESTRICTED_SOURCE) from being posted, which a literal (b) would allow |
| OD9 | AC-021.3/021.4 "respond 403 with MSG08": the reassign request needs an entry point the spec's "Exposed" table does not list (jira-app spec: "reassigning the Resolver (tracker AC-021.3, web)"). (Task 28) | (a) tracker endpoint `PUT /api/v1/issue-assist/{issueKey}/resolver` `{resolverId}` → 204 (session auth), plus `IssueAssistActions.reassign(...)` · (b) Java method only; triage adds the endpoint (triage spec change) · (c) both endpoints | **Decided: (a)**, user decision 09/12; spec change in a separate PR, approved by the user before Task 28. Was the recommendation: the action and its checks are the tracker's; a spec Change Mode adds the row to "Exposed by this module" and the OpenAPI path before code (backend rule 8); the button on the Issue Assist detail is a frontend change for triage |
| OD10 | AC-011.4 storage (Confidence, classification, reason, Possible duplicate, `bestTicketId`) is needed by AC-020.2 and by the `IssueClosedEvent` of ticket-repository, but is in neither KAN-543 nor KAN-544 as written. (Tasks 24, 30, 35) | (a) KAN-543 adds the columns and the job change with STORY-016 (which needs them first); KAN-544 reads them · (b) this card's changeset (Task 24) adds the columns, KAN-543 writes them from the job · (c) a separate small card | **Decided: (b)**, user decision 09/12. Was the recommendation: one tracker changeset for all Issue Assist columns of `suggestion_result`, so the two cards do not race on the same table; writing them stays with the job change (KAN-543). Agree with Bình before Task 24 |
| OD11 | AC-018.1 "a reminder comment that names the close time": its text (no SRS message). (Task 34) | (a) "T-Solve reminder: we have not heard back about the suggestion above. If there is no answer, this issue will be closed on {close time}. Please answer with one of the links in the T-Solve comment above, or add a comment here." — close time as `EEE d MMM yyyy, HH:mm (<time zone>)` in the Workspace's time zone · (b) the same with new answer links (needs new tokens from KAN-543's token store) · (c) a shorter text without the call to act | **Decided: (a)**, user decision 09/12. Was the recommendation: tokens are stored only as hashes, so the earlier links cannot be repeated; a comment already hands the Issue over (AC-018.4). Tell the SRS author (new message) |

**Tell teammates** (in the PR description and on KAN-543 / the triage card):
- Bình (KAN-543): OD10 (b) — Task 24's changeset adds `confidence`, `classification`, `complex_reason`,
  `duplicate_issue_key`, `duplicate_similarity`, `best_ticket_id` to `suggestion_result`; KAN-543's suggestion-job
  change writes them and adds no columns of its own. Also: use `IssueAssistRecorder` (COMMENTED starts the
  countdown), `IssueHandover`, `IssueClosedEvent`, implement `AutomaticCommentPoster` as a bean, and agree the
  `tsolve.assist` value format (`reminded` = ISO instant; any present non-null value counts).
- Hải Anh (triage): OD1 (a) — `confirmDuplicate` / `dismissDuplicate` throw `IssueAssistActionException` with
  `LINK_TYPE_MISSING`, `JIRA_REFUSED`, `JIRA_UNAVAILABLE` or `NOT_FOUND`; map them to 409 / 503 / 404 with MSG06
  (MSG04 for 404). OD8 (a): the tracker decides dismiss eligibility from the stored reason, so triage need not read
  the threshold. The records `IssueClosedEvent` and `IssueTimelineEntry` are supersets of triage's planned shapes
  (see "Constructor supersets"); `outcome`, `resolver_id` and the OD10 columns are on `suggestion_result`.

## Architecture Overview

```
                        ┌──────────────── tracker (vn.tsolve.tracker) ───────────────────────────────────┐
triage ── IssueAssistActions.confirmDuplicate / dismissDuplicate (AC-020.1..3) ─┐                       │
web ───── PUT /api/v1/issue-assist/{key}/resolver ─► reassign (AC-021.3/4, OD9) ├─► IssueAssistActionsImpl│
triage ── IssueOutcomes.of / timeline (AC-021.6) ◄──────────────────────────────┼── IssueOutcomesImpl     │
KAN-543 (016/017/019) ── IssueHandover.handOver(...) / IssueAssistRecorder.record(...) ──► (seams)       │
                                                                                                         │
 worker (JobRunr, like JOB-02)                                                                           │
   CountdownRegistration  "*/15 * * * *" ─► CountdownDispatchHandler ─► CountdownJobHandler(workspace)   │
                                                                         └─► CountdownService.tick(now)   │
                                                                              ├─ pause/resume (marker)    │
                                                                              ├─ start PENDING countdowns │
                                                                              └─ due steps: reminder,close│
                                                                                                         │
 IssueHandover ─► TicketTrackerClient (issueState, assign) ─► IssueAssistRecorder (one transaction)      │
              └─► IssueAssistNotifier (port) ─────────────► vn.tsolve.integration.IssueAssistNotificationBridge
                                                              └─► NotificationService.notify (N2 types)  │
 ports read through ObjectProvider with inline defaults: AutoCloseSettings, ProjectResolvers               │
   (project-integration), common.workspace.WorkingHours / WorkspaceSuspension (workspace),
   ResolverJiraAccounts (identity, OD4), AutomaticCommentPoster (KAN-543)
 platform events WorkspaceSuspended / WorkspaceReactivated ─► CountdownPauseListener (pause marker)
 events: tracker.event.IssueClosedEvent (AFTER_COMMIT listeners: triage, ticket-repository)              │
                        └─────────────────────────────────────────────────────────────────────────────────┘
```

- **One writer for outcome and timeline.** `IssueAssistRecorder.record(issueKey, outcome, resolverId, events)` is
  the only code that changes `suggestion_result.outcome` / `resolver_id` and inserts `issue_assist_event` rows, in
  one short transaction. KAN-543 calls it for COMMENTED, ANSWERED, CLOSED, REOPENED.
- **Jira first, then one transaction, then notifications.** Every action reads or writes Jira with no database
  transaction open, then records the result, then tells people through the `IssueAssistNotifier` port. A failed
  notification never undoes the action (notification N9).
- **The countdown is a polled state on `suggestion_result`**, advanced by a recurring JobRunr job per Active
  Workspace every 15 minutes, as JOB-02 is (`ReviewExpiryRegistration` → `ReviewExpiryDispatchHandler` →
  `ReviewExpiryJobHandler`). Due times are computed in working time through workspace's `WorkingHours`.
- **No ticket content in logs, stored errors or the timeline** (AC-021.7, Non-Functional 4): ids, issue keys,
  event types, reason codes and HTTP statuses only. Comment bodies are not parsed; only their author and time.

## Seams with KAN-543 (STORY-016, 017, 019)

| Seam | Owner here | What KAN-543 does with it |
|------|------------|---------------------------|
| `IssueAssistRecorder.record(...)` | Task 24 | AC-016.6 COMMENTED + WAITING_FOR_REPORTER; AC-017.1 ANSWERED + CLOSED + SOLVED_AUTOMATICALLY (+ `closedAt`); AC-017.3 the one-line comment in `text`; AC-019.x REOPENED |
| Countdown start | Task 24/32 | Nothing: recording a COMMENTED event sets `countdown_state = PENDING`, `countdown_from = event time`, whoever records it. Any outcome other than WAITING_FOR_REPORTER (an answer, a hand-over) sets a running countdown to STOPPED |
| `IssueHandover.handOver(issueKey, outcome, cause)` | Task 27 | AC-016.2, AC-017.2, AC-017.6, AC-019.1/019.2/019.5 |
| `IssueAssistNotifier.actionFailed(...)` | Task 25 | AC-017.6, AC-019.5 "tell the Project Manager" |
| `AutomaticCommentPoster.post(UUID suggestionId)` | Task 30 (port, read through `ObjectProvider`; inline default logs only) | Implements it with AC-016.1/016.3/016.4/016.6 as a bean; no tracker file changes |
| `tracker.event.IssueClosedEvent` | Task 35 | AC-017.1 publishes it too |
| Jira client: issue property `tsolve.assist` read/merge/write, `addComment(..., customerVisible)` | Task 31 | AC-016.1/016.3/016.4 use them; whichever card lands first adds them, the other reuses (same signatures) |

## Data Model

One changeset `075-tracker-issue-assist.sql` (author `tracker`; `074` is planned by ticket-repository
`074-ticket-solution-use.sql`; renumber to the next free number at merge, as the other plans do), included in
`db.changelog-master.xml`, forward-only:

```sql
ALTER TABLE suggestion_result
    ADD COLUMN outcome                 VARCHAR(30),   -- TR8; NULL = no Issue Assist outcome yet (rows before this change)
    ADD COLUMN resolver_id             UUID REFERENCES app_user (id) ON DELETE SET NULL,
    ADD COLUMN duplicate_decision      VARCHAR(10),   -- CONFIRMED | DISMISSED (AC-020.1/020.2)
    ADD COLUMN countdown_state         VARCHAR(20),   -- PENDING | REMINDER_DUE | CLOSE_DUE | STOPPED | FINISHED
    ADD COLUMN countdown_from          TIMESTAMPTZ,   -- the COMMENTED time
    ADD COLUMN countdown_due_at        TIMESTAMPTZ,   -- when the next step is due
    ADD COLUMN countdown_attempts      INT NOT NULL DEFAULT 0,
    ADD COLUMN countdown_claimed_until TIMESTAMPTZ,   -- a tick holds the row until then
    ADD COLUMN reminded_at             TIMESTAMPTZ,
    ADD COLUMN reminder_comment_id     VARCHAR(50),
    ADD COLUMN closed_at               TIMESTAMPTZ,   -- set by AC-018.2 here, AC-017.1 in KAN-543; TR6's Z counts from it
    ADD CONSTRAINT ck_suggestion_outcome CHECK (outcome IN ('WAITING_FOR_REPORTER','SOLVED_AUTOMATICALLY',
        'CLOSED_NO_RESPONSE','HANDED_TO_PERSON','REOPENED','NO_SUGGESTION')),
    ADD CONSTRAINT ck_suggestion_duplicate_decision CHECK (duplicate_decision IN ('CONFIRMED','DISMISSED')),
    ADD CONSTRAINT ck_suggestion_countdown_state CHECK (countdown_state IN
        ('PENDING','REMINDER_DUE','CLOSE_DUE','STOPPED','FINISHED'));
CREATE INDEX idx_suggestion_countdown_due ON suggestion_result (countdown_state, countdown_due_at)
    WHERE countdown_state IN ('PENDING','REMINDER_DUE','CLOSE_DUE');

CREATE TABLE issue_assist_event (
    event_id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    suggestion_id       UUID         NOT NULL REFERENCES suggestion_result (suggestion_id) ON DELETE CASCADE,
    event_type          VARCHAR(30)  NOT NULL,
    occurred_at         TIMESTAMPTZ  NOT NULL,
    actor_type          VARCHAR(10)  NOT NULL,   -- SYSTEM | ACCOUNT | REPORTER
    actor_account_id    UUID,                    -- ACCOUNT only
    resolver_id         UUID,                    -- HANDED_OVER / REASSIGNED: the Resolver it went to
    previous_resolver_id UUID,                   -- REASSIGNED: the one before
    reason              VARCHAR(40),             -- a code, never free text
    text                VARCHAR(500),            -- ANSWERED only: the Reporter's one-line comment (AC-017.3, AC-021.7)
    dedupe_key          VARCHAR(100),
    CONSTRAINT ck_issue_assist_event_type CHECK (event_type IN ('COMMENTED','ANSWERED','CLOSED','CLOSED_NO_RESPONSE',
        'REMINDED','HANDED_OVER','REASSIGNED','COUNTDOWN_STOPPED','DUPLICATE_LINKED','DUPLICATE_DISMISSED',
        'ACTION_FAILED','REOPENED')),
    CONSTRAINT ck_issue_assist_event_actor CHECK (actor_type IN ('SYSTEM','ACCOUNT','REPORTER')),
    CONSTRAINT ck_issue_assist_event_text CHECK (text IS NULL OR event_type = 'ANSWERED')
);
CREATE INDEX idx_issue_assist_event_timeline ON issue_assist_event (suggestion_id, occurred_at, event_id);
CREATE UNIQUE INDEX uq_issue_assist_event_dedupe ON issue_assist_event (suggestion_id, dedupe_key)
    WHERE dedupe_key IS NOT NULL;

CREATE TABLE tracker_countdown_pause (         -- at most one row per Workspace database (AC-018.6)
    pause_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    singleton      BOOLEAN NOT NULL DEFAULT TRUE UNIQUE CHECK (singleton),
    suspended_at   TIMESTAMPTZ,                   -- set while the Workspace is Suspended
    jira_lost_at   TIMESTAMPTZ,                   -- set while its Jira connection is lost (OD7)
    paused_since   TIMESTAMPTZ                    -- set when the first cause appears, cleared when both are gone
);
```

- If OD10 is (b), the same changeset also adds `confidence NUMERIC(4,3)`, `classification VARCHAR(10)`,
  `complex_reason VARCHAR(20)`, `duplicate_issue_key VARCHAR(50)`, `duplicate_similarity NUMERIC(4,3)`,
  `best_ticket_id UUID` (triage TP2 names; `reporter_email` stays with KAN-543's STORY-016/017 work).
- `SuggestionResult` maps the new columns read-only (`insertable = false, updatable = false`, as `jira_comment_id`);
  every change goes through conditional `@Modifying` updates in `SuggestionResultRepository`
  (`… WHERE countdown_state = :expected`, `… WHERE outcome = 'WAITING_FOR_REPORTER'`), the pattern of
  `fillSuggestion` / `markCommented`.
- Tell the DB owner and Trần Hải Anh (triage maps `outcome`, `resolver_id` read-only, TP2).

Java types (all records/enums in `tracker/dto` unless noted):
- `IssueOutcome` — the six TR8 values. `TimelineEventType` — the twelve event types above. `ActorType`.
- `TimelineEvent(TimelineEventType type, Instant at, ActorType actorType, UUID actorAccountId, UUID resolverId,
  UUID previousResolverId, String reason, String text, String dedupeKey)` — what callers record.
- `IssueTimelineEntry(String type, Instant at, String actorName, String reason, String resolverName,
  String previousResolverName, String text)` — what `IssueOutcomes.timeline` returns; superset of triage's
  `IssueTimelineEntry(type, at, actorName, reason)`. Names come from identity `AccountDirectory.findById` at read
  time (renames show; a deactivated Account keeps its name); SYSTEM → "T-Solve", REPORTER → "Reporter", an unknown
  id → null.
- `IssueOutcomeView(IssueOutcome outcome, UUID resolverId, String resolverName, String duplicateDecision,
  Instant closedAt)`.

## Components

### STORY-021: outcome, timeline, hand-over, reassign

| Interface (`tracker/service`) | Contract |
|-------------------------------|----------|
| `IssueAssistRecorder` | `void record(String issueKey, IssueOutcome outcome /* null = keep */, UUID resolverId /* null = keep */, List<TimelineEvent> events)`: one transaction; unknown issue key → `IllegalArgumentException`; an event whose `dedupe_key` already exists is skipped (`ON CONFLICT DO NOTHING`); a COMMENTED event sets the countdown to PENDING from its time; an outcome other than WAITING_FOR_REPORTER sets a PENDING/REMINDER_DUE/CLOSE_DUE countdown to STOPPED; `text` on a non-ANSWERED event → `IllegalArgumentException` (AC-021.7) |
| `IssueOutcomes` (for triage) | `Optional<IssueOutcomeView> of(String issueKey)`; `List<IssueTimelineEntry> timeline(String issueKey)` — oldest first, ordered by `(occurred_at, event_id)` ("newest last", AC-021.6); empty for an unknown key |
| `IssueHandover` | `HandoverResult handOver(String issueKey, IssueOutcome outcome /* null = keep */, String cause)` — AC-021.1, 021.2, 021.5 below. Throws `JiraUnavailableException` when Jira cannot be read, recording nothing, so a job caller retries |
| `IssueAssistActions` (for triage and the web) | `void confirmDuplicate(String issueKey, String duplicateOfKey)`, `void dismissDuplicate(String issueKey)` (spec signatures, triage TP design), `void reassign(String issueKey, UUID actorAccountId, UUID resolverAccountId)`; failures throw `tracker.exception.IssueAssistActionException(Failure)` (OD1) |

Hand-over (`IssueHandoverImpl.handOver`):

```
row = suggestion_result by key (none → IllegalArgumentException)
account = JiraServiceAccount.current()            empty → treat as Jira refused (AC-021.5 path, reason JIRA_NOT_CONNECTED)
state = client.issueState(account, key)           JiraUnavailableException → rethrow, nothing recorded
                                                  JiraRejectedException (403/404) → AC-021.5 path, reason JIRA_READ_REFUSED
assignee present  → resolver = JiraAccountLinkLookup.find(assignee) → Account id or null (OD3)
                    record(outcome, resolver, HANDED_OVER[reason null | ASSIGNEE_NOT_IN_TSOLVE], dedupe "handover:"+cause)
                    tell resolver ISSUE_HANDED_OVER (when linked)                                       AC-021.1
no assignee, default = ProjectResolvers.defaultResolver(projectId) present
                  → jiraId = ResolverJiraAccounts.jiraAccountId(default) (OD4)
                    empty → AC-021.5 path, reason RESOLVER_NOT_LINKED
                    client.assign(account, key, jiraId)  rejected → AC-021.5 path, reason ASSIGNEE_REFUSED
                                                         unavailable → rethrow, nothing recorded
                    ok → record(outcome, default, HANDED_OVER) + tell default ISSUE_HANDED_OVER        AC-021.1
no assignee, no default
                  → record(outcome, null, HANDED_OVER reason NO_DEFAULT_RESOLVER)
                    tell every Resolver ISSUE_HANDED_OVER; none → PMs ISSUE_ACTION_FAILED NO_RESOLVER    AC-021.2, OD2
AC-021.5 path     → record(outcome, the Resolver T-Solve chose (or null), HANDED_OVER + ACTION_FAILED reason)
                    tell the Resolver ISSUE_HANDED_OVER (when there is one), PMs ISSUE_ACTION_FAILED     AC-021.5
```

Notifications use event keys `handover:<suggestionId>:<cause>` and `failed:<suggestionId>:<reason>:<cause>`, so a
rerun of the same hand-over neither records nor tells twice (dedupe key + notification AC-001.3).

Reassign (`IssueAssistActionsImpl.reassign`, AC-021.3/021.4): row by key (none → `NOT_FOUND`, 404 MSG04);
`ProjectResolvers.projectManagers(projectId)` must contain the actor and `resolvers(projectId)` the target, else
`REFUSED` (403 MSG08), no Jira call, nothing stored (AC-021.4); `ResolverJiraAccounts` → `client.assign`;
success → record(resolver = target, REASSIGNED, actor = PM, previous = old `resolver_id`); Jira rejected or no
Jira account id → AC-021.5 (Resolver kept in T-Solve, ACTION_FAILED reason, PMs told) and the call returns
normally; Jira unavailable → `JIRA_UNAVAILABLE` (503 MSG06), nothing stored. No notification on a reassign (the
catalogue names AC-021.1/021.2 only for ISSUE_HANDED_OVER). Endpoint of OD9:
`tracker/controller/IssueAssistResolverController` `PUT /api/v1/issue-assist/{issueKey}/resolver`
`{resolverId: uuid}` → 204; the signed-in Account is the actor (session, as the other `/api/v1` controllers);
`issueKey` pattern `^[A-Z][A-Z0-9_]+-[0-9]+$` else 400 MSG06.

### STORY-020: Possible duplicate

The first decision wins (triage AC-009.7, BUG-582). Before any Jira call or event, both actions claim the decision with
one conditional update: `duplicate_claimed_until = now + 5 min … WHERE duplicate_decision IS NULL AND
(duplicate_claimed_until IS NULL OR duplicate_claimed_until < now)` (changeset `093-tracker-duplicate-claim.sql`). Zero
rows → `ALREADY_DECIDED` (409 MSG06). A dismissal may be repeated, so it is refused only by `CONFIRMED`
or another claim, and it holds the claim until the Automatic comment is posted: two overlapping dismissals never post
twice (AC-016.3). The claim is released when the action ends, and runs out by itself when the server stops in the middle.

`confirmDuplicate(issueKey, duplicateOfKey)` (AC-020.1, 020.3): both keys valid and different, row exists (else
`NOT_FOUND`); already decided or claimed → `ALREADY_DECIDED` (no second link); `client.issueLinkType(account,
"Duplicate")` (`GET /rest/api/3/issueLinkType`, match `name` ignoring case) empty → record ACTION_FAILED reason
`DUPLICATE_LINK_TYPE_MISSING`, throw `LINK_TYPE_MISSING`; `client.linkIssues(account, type, issueKey,
duplicateOfKey)` (`POST /rest/api/3/issueLink`) so that the Issue shows "duplicates <other>" in Jira — Task 29 checks
the inward/outward direction on the development site before merge; 4xx → ACTION_FAILED reason
`JIRA_REFUSED_<status>`, throw `JIRA_REFUSED`; 5xx/429/timeout → reason `JIRA_UNAVAILABLE`, throw
`JIRA_UNAVAILABLE`; success → `duplicate_decision = CONFIRMED`, DUPLICATE_LINKED. No comment is posted.

`dismissDuplicate(issueKey)` (AC-020.2): row exists; `duplicate_decision = CONFIRMED`, or claimed → `ALREADY_DECIDED` (the
first decision stands); else set DISMISSED (+ DUPLICATE_DISMISSED once, dedupe key `duplicate-dismissed`); then, when eligible
(OD8: stored reason POSSIBLE_DUPLICATE and a suggested solution), `AutomaticCommentPoster.post(suggestionId)`. A
second dismiss tries the post again, so a post that failed is retried by the Resolver; the poster itself never posts
twice (AC-016.3, `tsolve.assist`). The countdown starts when the poster records COMMENTED (seam above).

`AutomaticCommentPoster` (port, `tracker/service`): `void post(UUID suggestionId)` — "post the Automatic comment as
in STORY-016" and record AC-016.6. No stand-in class: `IssueAssistActionsImpl` takes
`ObjectProvider<AutomaticCommentPoster>`; `getIfAvailable()` null → logs `"Automatic comment not available yet for
{issueKey}"` and posts nothing. KAN-543's bean is then used with no tracker change. Until KAN-543 writes the stored
reason and suggestion columns (OD10 (b)), the eligibility check is covered by unit tests only.

### STORY-018: the countdown

States on `suggestion_result.countdown_state`:

```
(COMMENTED recorded) → PENDING ──tick, AutoClose on──► REMINDER_DUE (due = plus(from, X))
REMINDER_DUE ──due, checks pass──► reminder posted ──► CLOSE_DUE (due = plus(remindedAt, Y))
CLOSE_DUE ──due, checks pass──► transition to Done ──► FINISHED (outcome CLOSED_NO_RESPONSE)
any ──outcome leaves WAITING_FOR_REPORTER (answer, hand-over)──► STOPPED     (set by IssueAssistRecorder)
any ──stop condition without hand-over (AC-018.5, Issue not open)──► STOPPED
```

**Pause and resume (AC-018.6, OD7)** use the explicit marker row `tracker_countdown_pause`, set only for the two
causes the spec names:
- *Suspended*: the worker runs no job of a Suspended Workspace, so a tick cannot see a suspension begin.
  `CountdownPauseListener` listens to platform's `WorkspaceSuspended(workspaceId)` and
  `WorkspaceReactivated(workspaceId)` (platform AC-013.7/013.8, published after commit; `runIn` may bind a
  Suspended Workspace, platform AC-002.15), binds the Workspace and sets / clears `suspended_at`. As a backstop the
  tick also sets `suspended_at` when `WorkspaceSuspension.isSuspended()` answers true.
- *Jira connection lost* (OD7): the tick sets `jira_lost_at` when there is no Jira App account or a call answers
  401; at the next tick it calls `selfAccountId` and clears it on a 2xx.
- When the first cause is set, `paused_since = now`. When the last cause is cleared, every running countdown is
  shifted by the working time of the pause — `due = plus(due, between(paused_since, now))` (PENDING rows shift
  `countdown_from`) — and `paused_since` is cleared, in one transaction. While `paused_since` is set the tick does
  nothing else. A gap between ticks for any other reason (worker downtime) shifts nothing.

`CountdownService.tick(Instant now)` in the Workspace of the job:
1. **Pause check** as above; paused → return.
2. **Start** PENDING rows: `AutoCloseSettings.of(projectId)`; off → leave PENDING, look again next tick (AC-018.3);
   on → `REMINDER_DUE`, `due = plus(countdown_from, X)` (X read now; a later change of X does not recompute, as
   workspace AC-018.9).
3. **Due steps**: at most **50 rows per tick** (oldest due first), and new rows are taken only while less than
   **10 minutes** of the tick have passed. Each row is claimed just before its step with a conditional update
   `countdown_claimed_until = now + 12 min … WHERE countdown_claimed_until IS NULL OR countdown_claimed_until < now`.
   A step makes at most six Jira calls (connect 5 s + read 10 s each), so a claimed row is finished long before its
   claim ends and before the next 15-minute tick: ticks never overlap on a row. Each row runs in its own try/catch:
   - outcome ≠ WAITING_FOR_REPORTER → STOPPED (the Reporter answered; KAN-543).
   - AutoClose off now → release the row, nothing posted or closed (AC-018.3).
   - `CountdownStopCheck` (below) → stop or hand over.
   - REMINDER_DUE → reminder (AC-018.1, 018.7); CLOSE_DUE → close (AC-018.2, 018.8).
   - Jira 5xx/429/timeout → `countdown_attempts + 1`, release, retried next tick; the close step's third failure
     is AC-018.8. A 401 → `jira_lost_at`, the tick ends. Any other exception → logged (issue key + exception
     class), released, retried next tick.
   Rows left over (batch size or time budget) are taken by the next tick.

`CountdownStopCheck.check(row, state, account)` reads (OD5, OD6) and answers the first that applies:
1. status category is `done` (no longer open) → STOPPED, COUNTDOWN_STOPPED reason `ISSUE_NOT_OPEN`, outcome unchanged.
2. a comment by the Reporter (`state.reporterAccountId`) created after `countdown_from` →
   `IssueHandover.handOver(key, HANDED_TO_PERSON, "REPORTER_COMMENTED")` first (AC-018.4); its outcome change makes
   `IssueAssistRecorder` set the countdown STOPPED. If `handOver` throws `JiraUnavailableException`, nothing is
   recorded, the row is released still REMINDER_DUE / CLOSE_DUE and the next tick checks again.
3. an `assignee` changelog item after `countdown_from` whose author is not the Jira App (`client.selfAccountId`) →
   STOPPED, COUNTDOWN_STOPPED reason `RESOLVER_ASSIGNED` (AC-018.5).
4. a comment after `countdown_from` by a Jira account linked to an Account in `ProjectResolvers.resolvers(projectId)`
   → STOPPED, reason `RESOLVER_COMMENTED` (AC-018.5).
5. priority name `Highest` or `High` (ignoring case) → STOPPED, reason `PRIORITY_URGENT` (AC-018.5).
Comments are read by `client.commentAuthorsSince(account, key, since)` (author and created time only; the body is
never mapped, AC-021.7).

Reminder (AC-018.1, 018.7, TR2, TR9): read `tsolve.assist`; `reminded` present → no post, adopt its time;
else `client.findComment(account, key, "T-Solve reminder:")` present → adopt it; else post `ReminderText`
(OD11) with `closeAt = plus(now, Y)` formatted in `WorkingHours.current().timeZone()`, customer-visible when the
project type is `service_desk` (TR9, AC-016.4's reminder part); then merge `reminded: <ISO instant>` into
`tsolve.assist` keeping every other key (KAN-543 writes `commented`); then one transaction: `reminded_at`,
`reminder_comment_id`, CLOSE_DUE with `due = plus(reminded_at, Y)`, REMINDED event. A property read or write
failure is a retryable failure of the step (as AC-016.5). Never a second reminder: property, comment lookup and the
state each stop it.

Close (AC-018.2, 018.8): the stop check has just read the Issue; `client.doneTransition(account, key)`
(`GET /rest/api/3/issue/{key}/transitions`, the first whose `to.statusCategory.key` is `done`) empty → AC-018.8;
`client.transition(account, key, id)` → success: one transaction with the conditional update
`… SET outcome = 'CLOSED_NO_RESPONSE', closed_at = now, countdown_state = 'FINISHED' WHERE outcome =
'WAITING_FOR_REPORTER'` and the event CLOSED_NO_RESPONSE; publish `IssueClosedEvent(issueKey,
CLOSED_NO_RESPONSE, bestTicketId)` in that transaction (listeners run after commit). If the conditional update
changes nothing (the Reporter answered meanwhile) nothing more is recorded. AC-018.8: no Done transition, a 4xx,
or the third 5xx/429/timeout attempt → `handOver(key, HANDED_TO_PERSON, "CLOSE_FAILED")` first, with an
ACTION_FAILED event reason (`NO_DONE_TRANSITION`, `CLOSE_REFUSED_<status>`, `CLOSE_UNAVAILABLE`) and PMs told
`ISSUE_ACTION_FAILED`; only its recorded outcome change stops the countdown (STOPPED, by the recorder). If
`handOver` throws `JiraUnavailableException`, nothing is recorded, the row stays CLOSE_DUE and the next tick runs
the step again (the transition is tried once more; a success then closes normally). The Issue stays open.

`tracker.event.IssueClosedEvent(String issueKey, IssueOutcome outcome, UUID bestTicketId)` — one record satisfying
triage (`IssueClosedEvent(String issueKey)`, it reads the key) and ticket-repository U4 (outcome, `bestTicketId`).
`bestTicketId` is null until OD10's column exists. `IssueReopenedEvent` is KAN-543's (STORY-019).

**Constructor supersets triage must know about** (tell Trần Hải Anh in the PR; triage design "Provided by other
modules" names smaller shapes):
- `IssueClosedEvent(String issueKey, IssueOutcome outcome, UUID bestTicketId)` — triage planned
  `IssueClosedEvent(String issueKey)`.
- `IssueTimelineEntry(String type, Instant at, String actorName, String reason, String resolverName,
  String previousResolverName, String text)` — triage planned `IssueTimelineEntry(type, at, actorName, reason)`.
Triage reads the accessors it needs; its tests that build these records use the full constructors.

### Job design (worker, like JOB-02)

| Class (`tracker/service/impl`) | Role |
|--------------------------------|------|
| `CountdownRegistration` | `@ConditionalOnProperty(tsolve.worker.enabled)`; on `ApplicationReadyEvent` `scheduleRecurrently("tracker-countdown", "*/15 * * * *", Asia/Ho_Chi_Minh, new CountdownDispatchRequest())` |
| `CountdownDispatchHandler` | `JobRequestHandler<CountdownDispatchRequest>`: enqueue `CountdownJobRequest(workspaceId)` for each of `WorkerTenantService.activeWorkspaceIds()` (default retries; a duplicate tick is harmless — claims) |
| `CountdownJobHandler` | `@Job(name = "tracker countdown", retries = 0)`: inactive Workspace → skip; `TenantExecutionService.runInTenant(workspace, () -> countdown.tick(clock.instant()))`; a failure is logged with the Workspace id and exception class; the next tick is the retry |

No in-process fallback: with the worker off (local development) there is no countdown, as there is no JOB-02.
Request records in `tracker/dto`: `CountdownDispatchRequest()`, `CountdownJobRequest(UUID workspaceId)` — they carry
no ticket content (worker rule).

## Ports and inline defaults

No stand-in class and no `@ConditionalOnMissingBean` (as ai design Q5: a condition on a scanned `@Component`
depends on scan order and can leave two beans). Each consumer takes `ObjectProvider<Port>` and calls
`getIfAvailable()`; null → the inline default below, written in the consumer. When the owner's bean appears it is
used with no tracker change and no file to delete. Ports the owners name as the tracker's are declared in
`tracker/service` with the owner's exact shape; the workspace ports are used as their owner defines them, not
renamed.

| Port | Shape | Owner and reference | Inline default while no bean |
|------|-------|---------------------|------------------------------|
| `tracker.service.AutoCloseSettings` | `AutoClose of(UUID projectId)`; `tracker/dto/AutoClose(boolean enabled, int reminderHours, int closeHours)` | project-integration AC-022.2 (`ProjectAssistPorts`, KAN-542, Bình; W5, Task 18) | `new AutoClose(false, 8, 16)` — off (spec "Required from other modules") |
| `tracker.service.ProjectResolvers` | `Set<UUID> resolvers(UUID)`, `Set<UUID> projectManagers(UUID)`, `Optional<UUID> defaultResolver(UUID)` | project-integration AC-022.3 | Resolvers and Project Managers from identity `ProjectRoles` (on `main`); no default Resolver |
| `vn.tsolve.common.workspace.WorkingHours` | `WorkingHoursSettings current()`, `Instant plus(Instant, Duration)`, `Duration between(Instant, Instant)`; `WorkingHoursSettings(LocalTime start, LocalTime end, Set<DayOfWeek> weekdays, ZoneId timeZone)` | workspace AC-018.1–018.8; types in workspace Task 16, bean in Task 18 (KAN-507) | the tick starts and advances no countdown and logs `"Working hours not available"` once per tick (with AutoClose off by default nothing would run anyway); no hours are guessed |
| `vn.tsolve.common.workspace.WorkspaceSuspension` | `boolean isSuspended()` | workspace AC-018.10/018.11 | not Suspended (the platform events and the worker's Active-only dispatch still pause it) |
| `tracker.service.ResolverJiraAccounts` | `Optional<String> jiraAccountId(UUID accountId)` | identity (OD4) | empty |
| `tracker.service.AutomaticCommentPoster` | `void post(UUID suggestionId)` | KAN-543 (STORY-016) | log only, nothing posted |
| `tracker.service.IssueAssistNotifier` | `void handedOver(IssueNotice notice, Set<UUID> recipients, String eventKey)`; `void actionFailed(IssueNotice notice, Set<UUID> projectManagers, String reasonText, String eventKey)`; `tracker/dto/IssueNotice(String issueKey, String title, String projectKey)` | notification (on `main`) | none needed: the real bridge `vn.tsolve.integration.IssueAssistNotificationBridge` (like `ReviewDeadlineNearNotifier`) maps to `NotificationService.notify(recipients, ISSUE_HANDED_OVER / ISSUE_ACTION_FAILED, NotificationTarget(ISSUE, issueKey, title, issueKey, issueKey, projectKey), text, eventKey)`; empty recipients → no call |

Not on `main` yet: the three `common.workspace` types `WorkingHours`, `WorkingHoursSettings` and `WorkspaceSuspension`
(Task 32 waits for workspace Task 16, which owns them; the tracker never creates them and needs no calculator) and platform's `WorkspaceSuspended` / `WorkspaceReactivated` records (the listener part of
Task 32 waits for platform KAN-240; until then only the lost-Jira pause and the tick's `isSuspended()` backstop
exist).

The notice title is the stored `issue_summary` (the target title notification stores, N8), else the issue key.
The `reasonText` is a fixed English sentence per reason code (`IssueAssistReasons`, e.g. `NO_DONE_TRANSITION` →
"Closing for no response failed: the workflow has no transition to Done."), never a Jira body.

## Jira client additions (`TicketTrackerClient` / `JiraClient`)

Same gateway Bearer authentication, timeouts and status-only exceptions as AC-012.9/013.10; no body kept.

| Method | Jira call | Task |
|--------|-----------|------|
| `TrackerIssueState issueState(account, key)` → `(statusCategoryKey, priorityName, assigneeAccountId, reporterAccountId, projectKey, projectTypeKey)` | `GET /rest/api/3/issue/{key}?fields=status,priority,assignee,reporter,project` | 26 |
| `void assign(account, key, jiraAccountId)` | `PUT /rest/api/3/issue/{key}/assignee` | 26 |
| `String selfAccountId(account)` | `GET /rest/api/3/myself` (already used inside `findComment`) | 26 |
| `Optional<String> issueLinkType(account, name)` | `GET /rest/api/3/issueLinkType` | 29 |
| `void linkIssues(account, typeName, issueKey, otherKey)` | `POST /rest/api/3/issueLink` | 29 |
| `List<TrackerCommentMeta(authorAccountId, created)> commentAuthorsSince(account, key, since)` | `GET /rest/api/3/issue/{key}/comment?orderBy=-created&maxResults=100`, pages until older than `since`, at most 10 | 31 |
| `List<TrackerAssigneeChange(authorAccountId, created)> assigneeChangesSince(account, key, since)` | `GET /rest/api/3/issue/{key}/changelog?startAt=..&maxResults=100`, items with `field = assignee`, at most 10 pages | 31 |
| `Optional<JsonNode> issueProperty(account, key, propertyKey)` / `void setIssueProperty(account, key, propertyKey, JsonNode)` | `GET` (404 → empty) / `PUT /rest/api/3/issue/{key}/properties/{propertyKey}` | 31 (seam) |
| `String addComment(account, key, paragraphs, boolean customerVisible)` | as `addComment`, plus `properties: [{key: "sd.public.comment", value: {internal: false}}]` when visible | 31 (seam) |
| `Optional<String> doneTransition(account, key)` / `void transition(account, key, transitionId)` | `GET` / `POST /rest/api/3/issue/{key}/transitions` | 31 |

## Failure handling

| Failure | Where | Behaviour |
|---------|-------|-----------|
| No Jira App account | tick | pause (OD7) |
| | hand-over, reassign, duplicate | AC-021.5 path / `JIRA_UNAVAILABLE` / `JIRA_UNAVAILABLE`, reason on the timeline |
| Jira 401 | tick | `jira_lost_at` set, pause; rest of the tick skipped |
| Jira 403/404/400 | step | stop check cannot read → release and count an attempt; close → AC-018.8 |
| Jira 5xx/429/timeout | step | attempt + 1, retried next tick; third close attempt → AC-018.8 |
| | hand-over | `JiraUnavailableException` to the caller, nothing recorded; in a countdown step the row stays due and the next tick retries |
| Database failure | anywhere | the action's own transaction rolls back; a tick row is retried next tick; Jira side effects are guarded by `tsolve.assist`, the comment lookup and the conditional updates |
| Notification failure | after commit | logged by the bridge (type, issue key, recipient count, exception class); never undoes the action (N9) |
| Port bean absent | — | the inline default of "Ports and inline defaults", logged at INFO with the issue key only |

## Logging and privacy (AC-021.7, Non-Functional 4)

- Log lines carry only: Workspace id, issue key, suggestion id, event type, countdown state, reason code, HTTP
  status, attempt number and exception class. Never a comment body, the summary, the suggestion, names, emails,
  Jira account ids or the token.
- `commentAuthorsSince` maps only `author.accountId` and `created`; the body is not read into any object.
- The timeline stores reason codes; `text` only for ANSWERED (database CHECK + recorder guard).
- `IssueAssistActionException` and stored job failures carry the failure code and issue key, no cause (as
  `SuggestionJobFailedException`).
- Notification texts are fixed sentences; the title is the issue summary, which notification stores as the target
  title (N8) and never logs (notification Non-Functional 5).

## Key Decisions

| Decision | Choice | Alternatives Considered | Rationale |
|----------|--------|------------------------|-----------|
| Countdown scheduling | Polled state on `suggestion_result`, recurring JobRunr tick per Active Workspace every 15 min (JOB-02 pattern) | One scheduled JobRunr job per Issue at its due time; `@Scheduled` | Pausing and resuming is a shift of stored due times; no job to cancel when the Reporter answers; the worker already dispatches per Workspace (card: "like JOB-02") |
| Pause detection | Explicit marker row: `suspended_at` from platform's `WorkspaceSuspended` / `WorkspaceReactivated` (+ the `isSuspended()` backstop), `jira_lost_at` from the tick (OD7); due times shifted by the working time of `paused_since … now` once both are gone | A gap between ticks taken as a pause; per-row `paused_at` | AC-018.6 pauses for those two causes only; a gap would also shift for worker downtime. A Suspended Workspace gets no tick, so the start comes from the platform event |
| Tick size | At most 50 due rows and 10 minutes per tick; claim 12 minutes | Unbounded tick | Fits inside the 15-minute cron, so ticks never overlap on a row |
| Countdown start | Recording COMMENTED sets PENDING; the tick starts it | KAN-543 calls a start method | "Whoever writes it" (card); no call to forget |
| Outcome storage | Columns on `suggestion_result`; timeline in `issue_assist_event` (TR8) | A separate `issue_assist` table | Triage TP2 reads `outcome`, `resolver_id` from the result row in its own query |
| Actor names | Stored as Account ids, names read from `AccountDirectory` | Names stored | No personal data copied; renames show (AC-021.7) |
| Missing dependencies | `ObjectProvider<Port>.getIfAvailable()` with an inline default in the consumer; no stand-in class (ai design Q5) | `@Bean @ConditionalOnMissingBean` stand-ins; a `@Component` stand-in the owner deletes (`StandInNeedsUpdateThresholds`) | Nothing to delete later; owners' beans land in any order; no scan-order condition. A `@SpringBootTest` proves the app starts without them |
| Hand-over before stop | `handOver` first; the countdown stops only through the recorded outcome change | Mark STOPPED, then hand over | A Jira failure in the hand-over leaves the row running, so the next tick retries instead of dropping the Issue |
| Notifications | Tracker port `IssueAssistNotifier`, real bridge in `vn.tsolve.integration` | Tracker calls `NotificationService` directly; a Spring event | Same as `ReviewDeadlineNearNotifier`; the tracker chooses recipients, notification never computes them (N2) |
| Repeated hand-over | Dedupe key per cause on the event + notification event key | Read-then-write check | A job retry or a double call records and tells once |
| Done transition | First transition whose target status category is `done` | A configured status | TR4 says "a transition to the Done status category"; project-integration W7 checks one exists when auto-close is turned on |
| Urgent priority | Priority name `Highest` or `High`, ignoring case | Priority ids 1/2 | Names are what TR5 says; ids differ between sites |

Decided in planning (builder check, inline — no subagent tool in this run):
- `confirmDuplicate` keeps the spec's two-argument signature; its timeline event has actor SYSTEM.
- A reassign tells nobody (ISSUE_HANDED_OVER is catalogued for AC-021.1/021.2 only).
- A countdown whose Issue was closed by a person in Jira stops with reason `ISSUE_NOT_OPEN`; the outcome stays as
  it is (the spec names no outcome for it; KAN-543's STORY-019 handles moves out of Done).
- Turning automatic closing on later starts a waiting Issue's countdown from its Automatic comment, so a reminder
  may follow at the next tick (AC-018.1 counts "since the Automatic comment").
- The `tsolve.assist` value `reminded` is the reminder's ISO instant, so a restored database adopts its time; any
  present, non-null value counts as recorded (agree the format of `commented` with KAN-543).
- Test names cite the AC id with the suffix style of iteration 1 (`…_AC_018_2`).

## File Structure

```
backend/src/main/java/vn/tsolve/tracker/
├── controller/    IssueAssistResolverController (OD9)
├── dto/           IssueOutcome, TimelineEventType, ActorType, TimelineEvent, IssueTimelineEntry, IssueOutcomeView,
│                  AutoClose, IssueNotice, HandoverResult, TrackerIssueState, TrackerCommentMeta,
│                  TrackerAssigneeChange, CountdownDispatchRequest, CountdownJobRequest, ReassignRequest
├── entity/        SuggestionResult (+ columns), IssueAssistEvent, CountdownPause
├── event/         IssueClosedEvent
├── exception/     IssueAssistActionException (Failure enum)
├── repository/    SuggestionResultRepository (+ conditional updates, due rows), IssueAssistEventRepository,
│                  CountdownPauseRepository
├── service/       IssueAssistRecorder, IssueOutcomes, IssueHandover, IssueAssistActions, CountdownService,
│                  AutoCloseSettings, ProjectResolvers, ResolverJiraAccounts, AutomaticCommentPoster,
│                  IssueAssistNotifier
│   └── impl/      IssueAssistRecorderImpl, IssueOutcomesImpl, IssueHandoverImpl, IssueAssistActionsImpl,
│                  CountdownServiceImpl, CountdownStopCheck, ReminderText, AssistIssueProperty,
│                  IssueAssistReasons, CountdownRegistration, CountdownDispatchHandler, CountdownJobHandler,
│                  CountdownPauseListener (no stand-in classes)
└── client/        TicketTrackerClient, JiraClient (+ methods of "Jira client additions")
backend/src/main/java/vn/tsolve/integration/IssueAssistNotificationBridge.java   (module.md paths updated)
backend/src/main/resources/db/changelog/changes/075-tracker-issue-assist.sql (+ master include)
frontend/openapi/tsolve-api.yaml   (OD9 path, after the separate spec-change PR is approved; `npm run generate:api`)
```

## External Dependencies

No new library. Jira Cloud REST v3 calls listed above (scopes: the Jira App already reads and writes issues; the
link, assignee, transition and issue-property calls need `write:jira-work` / `read:jira-work`, which the app has for
comments — check `jira-app/TSolve_JiraApp/manifest.yml` in Task 26 and raise a jira-app change if a scope is
missing). JobRunr through `worker` (on `main`). identity `ProjectRoles`, `JiraAccountLinkLookup`,
`AccountDirectory` (on `main`). notification `NotificationService` (on `main`).

## Edge Cases & Risks

Dimensions analyzed: 1 User types, 2 Input extremes, 3 Timing, 4 Scale, 5 State transitions, 6 Environment,
7 Error cascades, 8 Authorization, 9 Data integrity, 10 Integration, 11 Compliance, 12 Business logic · Skipped:
none. Rows continue the master numbering (last: 68).

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 69 | STORY-021 | Timing | The same hand-over runs twice (job retry, double call) | High | One HANDED_OVER row, one notification (dedupe and event keys) | Task 27 |
| 70 | STORY-021 | User types | Current Jira assignee is linked to no Account | Medium | Assignee kept, `resolver_id` null, reason `ASSIGNEE_NOT_IN_TSOLVE`, nobody told (OD3) | Task 27 |
| 71 | STORY-021 | Integration | Jira refuses the default Resolver (403 no Assign permission, 400 not assignable) | High | Resolver kept in T-Solve, ACTION_FAILED reason, PMs told (AC-021.5) | Task 27 |
| 72 | STORY-021 | Error cascades | Jira 5xx/timeout reading the Issue during a hand-over | High | `JiraUnavailableException` to the caller, nothing recorded or told | Task 27 |
| 73 | STORY-021 | Business logic | No assignee, no default, and a Project with no Resolver | Medium | PMs get ISSUE_ACTION_FAILED `NO_RESOLVER` (OD2) | Task 27 |
| 74 | STORY-021 | Authorization | Reassign by a Resolver, by a PM of another Project, or to a non-Resolver | Critical | 403 MSG08, no Jira call, nothing stored (AC-021.4) | Task 28 |
| 75 | STORY-021 | Input extremes | Reassign with a malformed key, an unknown key, or no `resolverId` | Medium | 400 MSG06 / 404 MSG04 / 400 MSG01, nothing changed | Task 28 |
| 76 | STORY-021 | Compliance | A comment body, summary, email or token reaching a log, the timeline or an exception | Critical | Never: ids, keys, types, codes, statuses only; `text` only on ANSWERED (AC-021.7) | Tasks 24, 31 |
| 77 | STORY-021 | Data integrity | Account renamed or deactivated after an event | Low | Timeline shows the current name from `AccountDirectory` | Task 24 |
| 78 | STORY-021 | Scale | Many events with the same timestamp | Low | Oldest first by `(occurred_at, event_id)`, stable (AC-021.6) | Task 24 |
| 79 | STORY-020 | Integration | The site has no Duplicate link type (renamed or deleted) | High | `LINK_TYPE_MISSING`, reason on the timeline, nothing linked (AC-020.3) | Task 29 |
| 80 | STORY-020 | Integration | Jira refuses the link (no Link Issues permission, other Issue deleted) | High | `JIRA_REFUSED`, reason `JIRA_REFUSED_<status>` (AC-020.3) | Task 29 |
| 81 | STORY-020 | Timing | Confirm sent twice | Medium | One link; the second call gets `ALREADY_DECIDED` and makes no Jira call | Task 29 |
| 82 | STORY-020 | Input extremes | `duplicateOfKey` equal to the issue key, blank or malformed | Medium | `IllegalArgumentException` before any Jira call | Task 29 |
| 83 | STORY-020 | Business logic | Dismiss on an Issue whose reason is RESTRICTED_SOURCE, BELOW_THRESHOLD or ASKED_BEFORE | High | Dismissal recorded, no Automatic comment (OD8) | Task 30 |
| 84 | STORY-020 | State transitions | Dismiss after confirm, or dismiss twice | Medium | After confirm: `ALREADY_DECIDED`, no change; twice: one DUPLICATE_DISMISSED, the post retried only if no comment exists | Task 30 |
| 85 | STORY-020 | Error cascades | The comment poster fails (Jira down) on dismiss | Medium | Dismissal kept, exception to triage; dismissing again retries the post | Task 30 |
| 86 | STORY-018 | Timing | Two ticks overlap on the same due row; a tick finds 200 due rows | High | One claims it (conditional update); at most 50 rows and 10 minutes per tick with a 12-minute claim, the rest next tick; one reminder at most | Tasks 32, 36 |
| 87 | STORY-018 | Error cascades | Reminder posted, then the property write or the database write fails | High | Next tick finds the comment by its prefix, records it, posts nothing (AC-018.7) | Task 34 |
| 88 | STORY-018 | Data integrity | Database restored from a backup taken before the reminder | High | `tsolve.assist.reminded` found → no second reminder, its time adopted (AC-018.7, TR2) | Task 34 |
| 89 | STORY-018 | Business logic | Automatic closing off; turned on days later | Medium | No reminder while off (AC-018.3); once on, counted from the Automatic comment | Task 32 |
| 90 | STORY-018 | Environment | Workspace Suspended for two days in mid-countdown; Suspended and Jira lost overlapping | High | `WorkspaceSuspended` sets the marker; when the last cause clears, due times shift by the working time since `paused_since` (AC-018.6) | Task 32 |
| 91 | STORY-018 | Environment | Jira App token missing or Jira answers 401 | High | `jira_lost_at` set, nothing posted or closed; cleared by a 2xx `/myself`, then resumes with the remaining time (AC-018.6, OD7) | Task 32 |
| 92 | STORY-018 | Environment | X crosses a weekend; Workspace time zone | Medium | Friday 16:00 + 8 h → Monday 15:00 with the default hours (AC-018.7) | Task 32 |
| 93 | STORY-018 | State transitions | Reporter answers SOLVED while the close step runs | High | Conditional update changes nothing; outcome stays SOLVED_AUTOMATICALLY | Task 35 |
| 94 | STORY-018 | Integration | The workflow has no transition to the Done category | High | Issue left open, HANDED_TO_PERSON, reason `NO_DONE_TRANSITION`, PMs told (AC-018.8) | Task 35 |
| 95 | STORY-018 | Error cascades | Transition answers 503 three ticks running | High | AC-018.8 after the third attempt | Task 35 |
| 96 | STORY-018 | State transitions | A person closed the Issue in Jira before the step | Medium | STOPPED, reason `ISSUE_NOT_OPEN`, no comment | Task 33 |
| 97 | STORY-018 | Business logic | Priority raised to Highest after the comment | Medium | STOPPED, reason `PRIORITY_URGENT` (AC-018.5) | Task 33 |
| 98 | STORY-018 | Business logic | Jira's default assignee set at creation; T-Solve's own hand-over assignment | High | Not "assigned by a person": countdown continues (OD5) | Task 33 |
| 99 | STORY-018 | User types | Reporter commented before the Automatic comment; a non-Resolver commented after | High | Neither stops the countdown | Task 33 |
| 100 | STORY-018 | Integration | Jira Service Management project | Medium | Reminder posted customer-visible (TR9) | Task 34 |
| 101 | STORY-018 | Compliance | Comment bodies in the countdown reads | Critical | Only author and time mapped; nothing stored or logged (AC-021.7) | Task 31 |
| 102 | STORY-018 | Scale | More than 100 comments or changelog entries since the comment | Low | Pages read until older than `since`, at most 10 | Task 31 |
| 103 | STORY-018 | Error cascades | One Issue's step throws | High | Other Issues of the tick still run; key + exception class logged | Task 36 |
| 104 | STORY-018 | Environment | Worker disabled (local development) | Low | No countdown; documented | Task 36 |
| 105 | STORY-018 | Error cascades | Reporter commented (or the close failed) and `handOver` meets Jira 503 | High | Nothing recorded, the row stays REMINDER_DUE / CLOSE_DUE, the next tick retries; never STOPPED without a hand-over | Tasks 33, 35 |
| 106 | STORY-021 | Environment | No project-integration, workspace, identity-adapter or KAN-543 bean in the context | High | The app starts; each consumer uses its inline default (`@SpringBootTest`) | Tasks 25, 32 |
| 107 | STORY-018 | Environment | Worker down for an hour while the Workspace is Active and Jira is fine | Medium | No shift (not a pause under AC-018.6); due steps run at the next tick | Task 32 |

Open questions for the spec owner: none — OD1–OD11 decided by the user 09/12; OD9's spec change follows in a separate PR.

Risks: the inline defaults make hand-over to a default Resolver always take the AC-021.5 path until OD4 lands, keep
automatic closing off until project-integration Task 18 lands, and keep the countdown idle until workspace Task 18
lands; the suspension pause waits for platform's events (KAN-240); with OD6 (a) a Reporter comment is acted on at the
next step, not at once.
