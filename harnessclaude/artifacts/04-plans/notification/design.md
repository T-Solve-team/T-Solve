---
module: notification
date: 2026-12-07
---

# Design: notification

Spec: [notification/spec.md](../../03-modules/notification/spec.md) (7 stories, 50 criteria). KAN-557. See the [iteration design](iteration-1/design.md) and [tasks](iteration-1/tasks.md) for delivery order.

## Architecture Overview

The sender selects Accounts with target access and calls `NotificationService.notify`. The service returns immediately for an empty recipient set. Otherwise it validates the call, captures the bound Workspace and stores one row per eligible recipient in its own transaction after the sender commits. After the notification commit it signals the Workspace's web replicas and queues action emails through the worker outbox. REST and SSE derive the Account and Workspace from the server session. Each destination enforces its own access when the recipient follows a link.

### Event ownership and sender ports

N1 resolves the shared event table raised in `module.md` and the redesign brief. The shared contract is the N2 catalogue (thirteen types, seven with email). Tracker TR8 owns `issue_assist_event` and exposes the Issue timeline through `IssueOutcomes`. Review history uses `ticket_decision` and the Audit Log uses `audit_log_entry`. Dashboard reporting keeps its specified inputs, including tracker TR8. Notification owns only the per-recipient `notification` table and uses direct calls. ADR-0004 leaves lifecycle transitions and version UUIDs with Solution owners. ADR-0005 leaves source synchronisation one-way and Issue Assist in charge of Jira actions.

`vn.tsolve.notification.service.NotificationService.notify(Set<UUID> recipientAccountIds, NotificationType type, NotificationTarget target, String text, String eventKey)` is the application port. Shared notification DTOs hold the N2 enum and target tuple (`targetType`, `targetId`, `title`, optional source ticket `key`, optional Solution `jiraIssueKey`, and optional `projectName`). For ISSUE, `targetId` is a Jira issue key. Other target ids are UUID strings. Wire sender ports to this service using D1. Notification depends on service contracts for identity, Workspace/platform and worker.

The Java `NotificationType` enum, OpenAPI type enum and frontend sentence mapping use the N2/N10 catalogue.

| Type | Target | Email | Sentence |
|---|---|---|---|
| `ISSUE_HANDED_OVER` | Issue | Yes | Issue handed to you |
| `ISSUE_ACTION_FAILED` | Issue | Yes | Action failed in Jira |
| `SOLUTION_WAITING_REVIEW` | Solution | No | Solution waiting for your review |
| `REVIEW_DEADLINE_NEAR` | Solution | Yes | Review deadline is near |
| `SOLUTION_CHANGES_REQUESTED` | Solution | Yes | Changes requested |
| `SOLUTION_REJECTED` | Solution | Yes | Solution rejected |
| `SOLUTION_APPROVED` | Solution | No | Solution approved |
| `SOLUTION_NEEDS_UPDATE` | Solution | Yes | Solution needs update |
| `SOLUTION_UPDATE_ASSIGNED` | Solution | Yes | Solution update assigned to you |
| `KNOWLEDGE_GAP_ASSIGNED` | Knowledge gap | No | Knowledge gap assigned to you |
| `KNOWLEDGE_GAP_REOPENED` | Knowledge gap | No | Knowledge gap reopened |
| `PROJECT_HANDED_OVER` | Project | No | Project handed over |
| `DEFAULT_RESOLVER_CLEARED` | Project | No | Default Resolver cleared |

| Sender contract | Mapping and ownership |
|---|---|
| Tracker | Replace the “tell a person” log stand-in at hand-over and Jira failure branches. Send ISSUE_HANDED_OVER to the assigned/default Resolver, or all Project Resolvers when neither exists. Send ISSUE_ACTION_FAILED to Project Managers. See [tracker/spec.md](../../03-modules/tracker/spec.md), Required from other modules, AC-021.1–021.2, AC-021.5, AC-017.6, AC-018.8 and AC-019.5, and notification N2. |
| Ticket review | Send SOLUTION_CHANGES_REQUESTED / SOLUTION_REJECTED to the author with comment or reason, the decided version UUID, the source ticket `key` and the Ticket's `jiraIssueKey` when available. Send SOLUTION_WAITING_REVIEW on entry to Pending review and SOLUTION_APPROVED on approval. Send SOLUTION_UPDATE_ASSIGNED at assignment. Use N2 recipients. Disable `ReviewNotificationEnqueuer.onDecided` in the same cutover to prevent duplicates. See notification N2, N3 and Proposed shared changes, [ticket-review/spec.md](../../03-modules/ticket-review/spec.md), AC-009.4, AC-010.1, AC-012.2 and AC-018.2, and [ticket-repository/spec.md](../../03-modules/ticket-repository/spec.md), AC-013.6. |
| Ticket review JOB-02 (N4) | Review detects Pending review Solutions due in `REVIEW_DEADLINE_NOTICE_DAYS` working days (default 1), passes the review due date as event key per Ticket and calls REVIEW_DEADLINE_NEAR for Project Managers. The inbox has no review scheduling or review-table queries. |
| Ticket repository and review signals | Use the one committed “tickets need update” event from the repository transition to call SOLUTION_NEEDS_UPDATE for the author and eligible Project Managers. The manual report reaches that transition with its stored reason. Rating and wrong-mark signals reach it through the same repository step with the review signal as the reason. Pass the recorded reason when available. See [ticket-repository/spec.md](../../03-modules/ticket-repository/spec.md), AC-012.1, AC-012.4, AC-012.8 and Required from other modules, [ticket-review/spec.md](../../03-modules/ticket-review/spec.md), D-R7 and AC-017.1–017.3, and notification N2 and Exposed by this module. |
| Identity handover | Identity calls PROJECT_HANDED_OVER with the previous Manager plus Managers added in the run, or remaining Managers if nobody was added. The PROJECT target uses the public Project UUID, Jira project key as title and Department name as `projectName`. Use “Handed over from <previous full name, else email> to <recipients' full names, else emails, comma-separated>” and the stable `<run id>:<previous Account id>` key, including on retry. Identity defers handover until successors exist. Notification applies its Active Account check. See [identity/spec.md](../../03-modules/identity/spec.md), AC-016.1–016.6 and Required from other modules, and notification AC-001.3–001.4. |
| Knowledge gap assignment, hand-over and reopening | After commit, send KNOWLEDGE_GAP_ASSIGNED to the new assignee with `assign:<assignment time>` or to the hand-over assignee with `handover:<previous Account id>:<event time>`. On reopening, send KNOWLEDGE_GAP_REOPENED to the retained Active assignee with “Reopened after <n> new signals” and `reopen:<reopening time>`. Both use the topic UUID and title with the Department name as `projectName`. See [knowledge-gap/spec.md](../../03-modules/knowledge-gap/spec.md), AC-004.2–004.3, AC-006.2–006.3 and AC-008.2–008.5. |
| Project integration default Resolver clearing | When handling `JiraSyncFinished` clears a default Resolver who is no longer a Resolver of that Project, send DEFAULT_RESOLVER_CLEARED to every Project Manager with the Project UUID and event key `<run id>:<project id>`. The sender supplies the short reason and owns the audit entry. See [project-integration/spec.md](../../03-modules/project-integration/spec.md), AC-020.3 and Proposed shared changes. |

### Design decisions

| Decision | Choice and reason |
|---|---|
| D1. Producer wiring | Keep producers' domain logic and port interfaces in their modules. Put bridges that would create a reverse dependency in application wiring (`vn.tsolve.integration`), including the tracker sender adapter and the `ProjectHandedOver` subscriber. They call the notification port while notification uses only published read interfaces. Use one after-commit bridge for the repository's Needs update event. Suspend any still-bound originating transaction at an after-commit bridge so `notify` writes immediately in its new transaction without registering a second callback on the finished transaction. This keeps one producer per transition and follows [backend/AGENTS.md](../../../../backend/AGENTS.md) §1. |
| D2. Event keys | Use the decision UUID for review decisions and an existing persisted occurrence ID for tracker or other review events when the same committed occurrence can be replayed. Reuse it on retry. Pass null when no stable occurrence ID is available. This avoids collapsing distinct actions on the same target and uses the optional key defined by notification AC-001.3 and Exposed by this module. Use the specified deadline, identity, knowledge-gap and project-integration keys. |
| D3. Stream session validation | Expose a narrow identity service for read-only validation of the authenticated session against the Workspace and Account. Reuse `WebSessionStore.find` and `isWithinLimits` behind it. Close on a matching local `SessionEnded`, and check shared Redis before each count send and heartbeat to catch ends on other replicas without touching the idle timer. See [architecture.md](../../03-modules/architecture.md), Sessions, and [identity/spec.md](../../03-modules/identity/spec.md), AC-001.23–001.27 and AC-002.1–002.4. |
| D4. Missed signal recovery | Keep LISTEN/NOTIFY on the normal path and reconcile active subscribers' counts from PostgreSQL every two seconds in bounded Workspace batches. Send corrections through the same serialized send path. This leaves time for querying and sending within AC-002.8 after an isolated missed signal. Verify the five-second budget with a deliberately suppressed publish and an open stream. |
| D5. Nightly retention | Use a single worker recurring registration with a fixed id at 00:00 Asia/Ho_Chi_Minh. This follows `backend/src/main/java/vn/tsolve/review/service/impl/ReviewExpiryRegistration.java` (`CRON`, `ZONE`; ticket-review AC-014.1) and meets notification AC-006.1 without a new setting. |
| D6. Recipient storage | Keep the required scalar Account UUID without an FK or delete cascade. Identity's supported deactivation keeps the Account and its history, and notification retention governs cleanup. This avoids coupling the schema to identity. See [backend/AGENTS.md](../../../../backend/AGENTS.md) §1, [identity/spec.md](../../03-modules/identity/spec.md) AC-006.9 and notification AC-007.4. |

## Data Model and Liquibase

| Columns | Representation |
|---|---|
| `notification_id`, `recipient_account_id` | UUID primary key with `DEFAULT gen_random_uuid()` and JPA UUID generation. Required recipient UUID is a scalar resolved with the Workspace-bound identity service. |
| `type`, `target_type`, `target_id`, `target_title` | Required, enums stored by name and id stored as text for Issue keys and UUIDs. Title limited to 255 characters including the ellipsis on truncation. |
| `target_key`, `jira_issue_key`, `project_name`, `text`, `event_key` | Nullable. `target_key` holds the source ticket key for display and subjects. `jira_issue_key` holds a Solution's optional `NotificationTarget.jiraIssueKey` for AC-005.10. Text max 1,000 characters. Solution, Issue and Knowledge gap content stays with its owner. |
| `created_at`, `read_at` | `TIMESTAMPTZ` / `Instant`. Creation time required. Read time starts null and records the first mark. |

Add `NNN-create-notification.sql` under `backend/src/main/resources/db/changelog/changes/` and include it in `db.changelog-master.xml`. Choose the next number against the implementation base. Apply the tenant row guard and runtime grants under the platform convention, with no Workspace-id column. Verify fresh install, upgrade and guarded access using shared PostgreSQL test infrastructure. See D6 for recipient storage.

Use the partial unique index `(recipient_account_id, type, target_id, event_key) WHERE event_key IS NOT NULL` and count index `(recipient_account_id, read_at, created_at)`. Use a PostgreSQL conflict-targeted insert with `RETURNING` to distinguish inserted rows from concurrent/replayed keys. List in `created_at DESC, notification_id DESC` order. Benchmark the HTTP count p95 below 200 ms for an Account with 10,000 notifications and inspect the index plan. Review list and retention query plans before adding supplementary indexes.

### Write and delivery boundaries

1. Return immediately for an empty recipient set before checking the Workspace or validating any other argument (AC-001.7). With a nonempty set, validate the bound Workspace, catalogue type, target id, nonblank title and text length before writes (AC-001.5). Preserve text and Unicode; truncate a long title with room for `…`. Snapshot caller input and Workspace before deferring.
2. Use the sender's after-commit synchronization (none on rollback), or call the same write immediately outside a transaction. Rebind the captured Workspace before entering a separate transaction through a transactional collaborator or template. Restore the previous binding on exit. Resolve Accounts under that binding through identity's `AccountDirectory` contract ([identity/spec.md](../../03-modules/identity/spec.md), AC-015.5). The current active-only lookup is `AccountLookupService.findActive` in `backend/src/main/java/vn/tsolve/identity/account/service/AccountLookupService.java`. Skip missing or inactive Accounts. Store once per distinct recipient. A write failure after commit is contained and logged with only type, target id and recipient count.
3. After the new commit, signal and queue independently, using only successful inserts. Recheck active status and address in the same Workspace before queueing. Missing address skips only email. Outbox successes and failures are per recipient; errors or a disabled queue log type and notification UUID only. Omit exception text and causes containing mail or row data. The inbox write survives, including when SMTP retries fail. A replay of the same keyed call suppresses another email even after a failed queue call. A process crash between the two databases can leave a committed inbox row without its email; the spec defines no replay for that handoff.

## API and Real-Time Updates

Update `frontend/openapi/tsolve-api.yaml` first per HTTP slice and regenerate via orval. Use existing Problem, paging, session principal, tenant and `@PreAuthorize` conventions. Every signed-in Workspace role can use the endpoints. Account and Workspace always come from the session.

| Endpoint | Proposed operationId and response |
|---|---|
| `GET /api/v1/notifications` | `listNotifications`. Optional boolean `unread`, page min/default 0, size 1–100 default 20. Only true filters. `NotificationPage {content, page}` uses shared page metadata. Item fields are UUID `id`, `type`, `targetType`, string `targetId`, `targetTitle`, nullable `text`, `createdAt`, nullable `readAt`, nullable `link`. Invalid input → 400 MSG06. |
| `GET /api/v1/notifications/unread-count` | `getNotificationUnreadCount`. `{count}` counts current Account rows with null read time. |
| `POST /api/v1/notifications/{notificationId}/read` | `markNotificationRead`. Own existing UUID → 204, with the first read time preserved on repeat. Missing and foreign IDs give identical 404 MSG04. |
| `POST /api/v1/notifications/read-all` | `markAllNotificationsRead`. `{count}` is the number of caller-owned unread rows changed. |
| `GET /api/v1/notifications/stream` | `streamNotificationUnreadCount`. `text/event-stream`, immediate named `unread-count` event with JSON `{count}`, and a comment every 25 seconds. Invalid session → 401 MSG07 before opening an emitter. REST also requires the session. |

Mark-one conditionally updates by recipient and UUID where `read_at IS NULL` and checks ownership for an already-read 204 in the same transaction. Mark-all updates the caller's unread rows atomically, preserving prior read times. Rollback and no-op updates produce no change signal.

### Targets and links

Build relative links from controlled path builders and encoded ids. Use the resolved path for both in-app surfaces and for “Open in T-Solve” in email. Return null while the destination screen is unavailable (AC-004.4).

| Target | In-app path |
|---|---|
| Issue | `/issue-assist/<issueKey>` ([triage/spec.md](../../03-modules/triage/spec.md), AC-009.10) |
| Solution | `/tickets/<uuid>` |
| Knowledge gap | `/knowledge-gaps/<uuid>` once the detail screen ships ([knowledge-gap/spec.md](../../03-modules/knowledge-gap/spec.md), AC-010.4) |
| Project | PROJECT_HANDED_OVER → `/review-queue`. DEFAULT_RESOLVER_CLEARED → `/jira-integration/projects/<uuid>` ([project-integration/spec.md](../../03-modules/project-integration/spec.md), AC-013.9). |

### Server stream

- In web only, keep one dedicated PostgreSQL LISTEN connection per Workspace per replica while it has subscribers. Use the existing Review Queue listener lifecycle as a reference. Group emitters by Workspace and Account with a distinct session identity for each stream. Establish LISTEN before reading the initial count and serialize snapshot/change sends so stale work cannot overwrite a fresher count. Bound send work and close emitters and release listeners on error, timeout, session end, shutdown and last unsubscribe.
- From web and worker, call `pg_notify` on `notification_changed` after commit in an independent database action. Send only changed recipient UUIDs, batching below PostgreSQL's payload limit or sending one UUID per message. Listeners use the signal's local database binding, validate the payload and reread the scoped count for locally subscribed Accounts. Send only the count to their streams. Resnapshot after LISTEN reconnect or close affected streams to trigger client resnapshot. Measure the 5-second deadline from the commit for store, mark-one and mark-all across two independent web replicas and a worker writer. [PostgreSQL NOTIFY](https://www.postgresql.org/docs/16/sql-notify.html)
- Use the identity validation in D3 and exercise logout on another replica, expiry and isolation between sessions of the same Account. Stream handshakes and reconnects send `X-TSolve-Background: 1` so they preserve the idle limit under [identity/spec.md](../../03-modules/identity/spec.md) AC-001.24–001.25. Return 401 (MSG07) before starting SSE when the session is invalid.
- Platform owns the exact-path Caddy timeout/buffering exemption under its edge work. See [platform/spec.md](../../03-modules/platform/spec.md), STORY-014, AC-014.10 (timeouts) and AC-014.11 (rate limits), and notification Proposed shared changes (`GET /api/v1/notifications/stream`). Keep the existing rate limits and verify the initial event and two heartbeats through the deployed edge.

## Action Emails

Reuse the KAN-155/KAN-333 layout and `EmailOutboxService.queue(OutboundEmail)` after notification commit in the bound Workspace ([worker/spec.md](../../03-modules/worker/spec.md), STORY-004, AC-004.1–004.5 and Exposed by this module). Render from N2/N10 and the stored snapshot with the recipient's name, Workspace name and Working hours time zone (Asia/Ho_Chi_Minh stand-in). Build both English parts from the same facts. Use the T-Solve header, type badge, greeting (Hi there for no full name), target card with key or title, optional Project, local event time, sender text under “Rejection reason” for Reject, “Review comment” for Request Changes or “Reason” for other action types (notification AC-005.3 and [ticket-review/spec.md](../../03-modules/ticket-review/spec.md) AC-010.7), target buttons and automated Workspace footer. Use table layout, inline styles and no remote assets. Escape every stored HTML value, preserve sender line breaks and replace subject line breaks with spaces. Apply the general subject and retain both legacy review subject phrases, using the source ticket key in the brackets when present and the target title when missing (AC-005.2).

Reuse the Workspace site-origin builder used by identity with `TSOLVE_SITE_ORIGIN_TEMPLATE` and `{slug}`. Append the target path to the origin for “Open in T-Solve” (AC-005.5). Omit that button when the origin or destination path is unavailable.

Issue emails carry “Open in Jira” when `JiraServiceAccount.current()` provides a usable HTTPS site and the Issue's key is nonblank (AC-005.9). Reject and Request Changes emails carry “Update in Jira” before “Open in T-Solve” when the same site conditions hold and the Solution has a nonblank `jiraIssueKey` (AC-005.3, AC-005.10). Omit the Jira button when the applicable key or usable HTTPS site is missing. Build the Jira link as `<Jira site URL>/browse/<key>` with trailing site slashes removed and the key path-encoded. Carry the same available links in both parts. Worker owns leases and retry/terminal failure under worker AC-004.7.

## Retention

Read `NOTIFICATION_RETENTION_DAYS` at startup, default 90 for unset or blank. Reject other values unless whole and ≥1, with an error naming the variable. Document it in the public environment-variable example. Use the JobRunr schedule in D5 and `WorkerTenantService.activeWorkspaceIds()` ([worker/spec.md](../../03-modules/worker/spec.md), AC-003.1, AC-003.3 and Exposed by this module). Capture one run instant. Bind each Active Workspace and run its own delete of read and unread rows with `created_at < cutoff`. Keep rows exactly on the cutoff. Log a Workspace UUID and sanitized error for a failed Workspace and continue. After commit, signal the distinct Account UUIDs whose unread rows were deleted (notification N5 and AC-007.6). AC-002.8 specifies the five-second deadline for store, mark-one and mark-all.

## Frontend

- FE Lead owns the shared shell slot, route, path and mock registration. Mount one bell and stream in the signed-in Workspace shell. Keep notification UI, hooks, stateful MSW handlers and tests feature-local. Use the existing UI kit, generated REST client and TanStack Query. Use readable unread marks, keyboard and focus support, and an accessible badge/trigger. Scope cached data to the current session and clear it through the existing reset.
- Load the badge with REST, then apply each valid SSE count. Zero hides the badge; values over 99 display `99+`. Keep the prior badge on a count failure and refetch count on the next stream connection. Prevent in-flight REST results from overwriting a newer event. Each count event refreshes the open dropdown and active list through generated query keys. Fetch the newest five, including read ones, when the dropdown opens. Show unread marks, the type sentence with title, optional sender text, age, See all and MSG04 when empty.
- Retry with one timer at 3, 6, 12, 24, 48 and at most 60 seconds. Reset after a healthy connect and apply its initial count. Clean up on unmount/session change. Use the shared fetch-based SSE transport (N5, AC-002.10) with the session cookie and `X-TSolve-Background: 1` on every handshake. Read the stream response status before consuming the event body. On HTTP 401, stop reconnecting immediately and invoke the existing signed-out handling. Reuse the background convention in `frontend/src/shared/api/background.ts` and coordinate the streaming entry point with the FE Lead in the shared API layer.
- The `/notifications` page has URL-backed Unread / All, All by default, with page reset on filter change and Back/Forward restoration. Use LoadingState, MSG04 and ErrorState with retry. Render the N10 sentence, title, text and age as plain text. Following a link starts mark-one and still navigates on failure. A null link leaves a readable item with a mark-read action. On write failure keep the prior unread state and show the mapped error or MSG06. Success invalidates relevant count, dropdown and list keys independently of the next GET.
- MSW models the session-scoped GET and POST operations with stable fixtures, first-write timestamps, mark-all counts and feature reset. Test stream lifecycle with controlled fetch responses and a readable SSE body and exercise HTTP SSE in a browser against the running stack. Cover keyboard, narrow layout, startup, links, reconnect and session expiry.

## Metrics and Evidence

Use Micrometer/Actuator for unread-count latency and failure rate, insertion outcomes, active streams and listener reconnects, signal failures, outbox enqueue outcomes and retention counts/failures. Reuse existing worker delivery metrics where available. Use platform's `TenantMetrics` Workspace tag and label allow-list ([platform/spec.md](../../03-modules/platform/spec.md), AC-016.1–016.2 and AC-016.7). Record the count p95 sample and commit-to-receive latency for the replicated web/worker run.

## File Structure

```text
backend/src/main/java/vn/tsolve/notification/{controller,dto,entity,mapper,repository,service,service/impl,config,job}/
backend/src/test/java/vn/tsolve/notification/
backend/src/main/resources/db/changelog/{db.changelog-master.xml,changes/NNN-create-notification.sql}
frontend/openapi/tsolve-api.yaml
frontend/src/shared/api/generated/
frontend/src/features/notifications/{components,hooks,mocks,pages,routes.ts,index.ts}
```

Shared-file handoffs are listed in iteration 1. Apply the [backend rules](../../../../backend/AGENTS.md), [frontend rules](../../../../frontend/AGENTS.md), [architecture](../../03-modules/architecture.md) and [worker outbox design](../worker/design.md).

## Open questions for the PO

None.
