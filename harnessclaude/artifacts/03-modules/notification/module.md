---
name: notification
owner: Phạm Tùng Dương
repos: [default]
dependencies: [platform, identity, worker, fe-foundation]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/notification/**
  - backend/src/test/java/vn/tsolve/notification/**
  - frontend/src/features/notifications/**
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/tsolve-api.yaml
  - docs/bug-log.md
---

# Module: notification

**Owner:** Phạm Tùng Dương

## Description
Tells people about work that needs them (F12, brief `02-discovery/issue-assist-redesign.md` stories 61–64): an in-app
bell with unread notifications, a list to filter and mark as read, each notification opening the Issue, Solution or
review it is about, and an email for events that need action. Added by the Issue Assist redesign (decompose of
05/12/2026). Email is sent through the `worker` email outbox; no new mail mechanism.

## Responsibilities
- Store notifications per recipient in the Workspace's database; unread count, list, mark as read.
- Send an action email through the `worker` outbox for the event types that need action (a Solution near its review
  deadline, changes requested or rejected, an Issue handed to a person, a Solution moved to Needs update).
- The bell in the app header and the notification list screen (`features/notifications`); the header slot itself is
  `fe-foundation`'s.
- The shared event table named in the brief (one table feeding notifications, Audit Log, review history and the Issue
  timeline) — **to settle in the spec** with `dashboard-audit` (Audit Log), `ticket-review` (review history) and
  `tracker` (its approved spec keeps the timeline in `issue_assist_event`, TR8).

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| `NotificationService.notify(recipients, type, target, payload)` | Service interface | Store a notification for each recipient and, for an action type, queue its email. Implements the "tell a person" ports already declared by `tracker`, `ticket-review` and `ticket-repository` (stand-ins log until this module is built) |
| `GET /api/v1/notifications`, unread count, mark as read | REST | The bell and the list |

### Consumed
| Interface | From | Description |
|-----------|------|-------------|
| `TenantContext`, Workspace catalog | `platform` | Run in the recipient's Workspace only |
| Accounts, roles, active state | `identity` | Recipients exist and are active; no email to another Workspace's Accounts |
| Email outbox, job queue | `worker` | Send the action emails |
| App header, routes | `fe-foundation` | The bell's place and the list route |

## Decompose decisions (05/12/2026)
- **Dependency direction:** senders call `notification`; `notification` never calls them, so the graph stays a DAG.
- **Access check (story 63):** the sender picks only recipients who may see the target; the target's own screen still
  checks access when the notification is opened. `notification` holds no copy of restricted content (titles only
  when the recipient may see them).

## Estimated complexity
medium
