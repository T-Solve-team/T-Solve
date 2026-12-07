---
module: notification
date: 2026-12-07
---

# Design: notification — iteration 1

Master: artifacts/04-plans/notification/design.md  
Spec: artifacts/03-modules/notification/spec.md

## Scope and sequence

1. Deliver the Workspace-bound notify port, all thirteen N2 types and tenant persistence first. Persist the optional Solution `NotificationTarget.jiraIssueKey` in nullable `notification.jira_issue_key`. Senders can integrate against this contract; production action-type cutover follows email and the stream publisher so it delivers the whole contract.
2. Add the OpenAPI read and mutation slices before their controllers and generated consumers. Prove Account/Workspace isolation, then connect web and worker writes to the PostgreSQL-backed SSE endpoint.
3. Add outbox composition, move sender integrations off their stand-ins, and register nightly retention. Keep tracker timeline, review history and Audit Log under their existing owners.
4. Deliver the header bell/dropdown and Notifications page against stateful MSW. Mount the realtime connection once in the authenticated app shell, with the same count/list caches as the REST surfaces.

## Shared integration and readiness

| Owner | Handoff | Needed by |
|---|---|---|
| Tracker, ticket-review, ticket-repository | Use the master producer mappings, the single committed Needs update event and D1–D2. Cut over the legacy worker decision listener with the review producer. Pass the Ticket's `jiraIssueKey` for Reject and Request Changes when available. | Task 6 |
| Knowledge-gap, project-integration, identity | Verify the owner call sites against N2. Knowledge-gap sends KNOWLEDGE_GAP_ASSIGNED from AC-004.2 and AC-008.2 and KNOWLEDGE_GAP_REOPENED from AC-006.2. Project-integration sends DEFAULT_RESOLVER_CLEARED from AC-020.3. Identity sends PROJECT_HANDED_OVER. | Task 6 |
| Triage, fe-foundation, knowledge-gap, project-integration | Use `/issue-assist/<issueKey>` for Issues and `/knowledge-gaps/<uuid>` for Knowledge gaps when the detail screen ships, with null before then. Use `/review-queue` for PROJECT_HANDED_OVER and `/jira-integration/projects/<uuid>` for DEFAULT_RESOLVER_CLEARED. | Tasks 2, 5, 9 |
| Identity, platform | Use Workspace-bound Account and site metadata, implement D3, and ship the stream exception through platform's Caddy edge work. Verify background stream handshakes preserve the session idle limit. | Tasks 4, 5, 10 |
| FE Lead | Approve shell/route/path, API barrel and MSW registration. Review the fetch-based SSE transport in the shared API layer. | Tasks 8–10 |
| Worker | Reuse the STORY-004 outbox and STORY-003 Workspace enumeration. Run retention on D5's schedule and signal Accounts whose unread rows were deleted. | Tasks 5, 7 |

## Edge Cases & Risks

| ID | Dimension | Cases and expected behavior | Severity / task |
|---|---|---|---|
| R1 | Tenancy, roles and authorization | Same Account UUID on two sites, another user's row, no session or unsigned caller. Keep count/list/read/SSE scoped, with uniform 404 for foreign IDs and MSG07 for no session. Destination rechecks target access. | Critical / 1–4, 9 |
| R2 | Input extremes and data integrity | Empty set, inactive/missing recipients, long Unicode title, invalid tuple and oversized text. Return immediately for an empty set, even with invalid arguments. For a nonempty set validate inputs before any write, skip invalid Accounts and truncate the title safely. Concurrent duplicate key yields one insert and email. | High / 1, 5 |
| R3 | Timing and state transitions | Sender rollback, post-commit storage failure, simultaneous read/re-read/read-all. Rollback creates nothing; committed sender stays committed; original read timestamp survives. | High / 1, 3 |
| R4 | Scale and latency | More than 10,000 rows in one Account, tied timestamps at page boundaries, many recipients and subscribers. Verify index/p95, deterministic pages, bounded payloads and listener cleanup. | High / 2, 4 |
| R5 | Environment and error cascades | Listener disconnect or worker publishes from another process; logout happens on another replica; proxy holds chunks. Recover missed publishes via D4, resnapshot on reconnect, close invalid streams, stop reconnecting immediately on a stream 401 and verify the five-second budget and Caddy heartbeats. | Critical / 4, 10 |
| R6 | Integration and privacy | Outbox disabled/fails, invalid links, deactivated recipient and SMTP retries. Keep the stored row and log only specified fields. Test “Open in Jira” for Issue emails and “Update in Jira” before “Open in T-Solve” for Reject and Request Changes. Omit the Jira link for a missing key or unusable Jira account or HTTPS site. Verify the legacy path cannot send twice. | High / 5, 6 |
| R7 | Retention | Missing/invalid days, exact cutoff, one Workspace fails or is Suspended. Validate at startup, keep boundary rows and isolate Workspace runs. | High / 7 |
| R8 | UI states and accessibility | Empty/loading, failed read with link navigation, failed initial count, reconnect and stale REST response. Preserve the badge and unread state as appropriate. Test keyboard and narrow layout as well as MSW errors. | High / 8–10 |

Dimensions covered are user types, input, timing, scale, transitions, environment, error cascades, authorization, integrity, integrations, privacy/retention and catalogue business rules. Payment and quota cases do not apply to this module.

## Risk Review — 2026-12-07 — Verdict: CAUTION

| Perspective | Finding and mitigation |
|---|---|
| Architecture | Direct producer calls preserve event ownership. Sender interfaces and delivery cutover must be coordinated (R6). |
| Security | The session check and tenant guard need negative and replicated tests before enabling the stream (R1, R5). |
| Performance | A listener per active Workspace and bounded send work limit connection and work growth. Verify with the p95 and replicated push targets (R4, R5). |
| User | A failed badge fetch or reconnect is silent. A failed read preserves unread state and permits navigation (R8). |
| Failure recovery | Verify D4 recovers an isolated missed publish within five seconds (R5). The Jobs outbox is a separate commit, with the handoff failure policy documented in worker STORY-004 Out of Scope. |

Use the cited decisions and shared integration handoffs in the master design as implementation dependencies. The [tasks](tasks.md) map every current criterion to named tests in the notification-owned paths. A planned test name is a build target. `sdd.ts trace notification` is the evidence gate after the tests exist.

## Verification

Use real PostgreSQL for atomicity, migration, Workspace routing and cross-process signalling. Use worker's shared Jobs/SMTP test stack for the delivery boundary and frontend MSW for deterministic UX tests. Run each task's focused check and team gate, and verify deterministic OpenAPI generation. The implementation handoff includes the replicated stream/edge results, unread-count p95 and confirmation that each migrated review decision queues a single email with the AC-005.10 button order and fallback.
