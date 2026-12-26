---
name: platform-console
owner: Đặng Tấn Bình
repos: [default]
dependencies: [platform, identity, worker, fe-foundation]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/console/**
  - backend/src/test/java/vn/tsolve/console/**
  - frontend/src/features/platform-console/**
  - frontend/src/features/signup/**
  - .env.example
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
---

# Module: platform-console

> **Restored (4/11).** The multi-tenant HLA brings the Platform Console on `admin.` back (HLA Q1 = A), which reverses
> the cancellation of 31/10. The module has its owner again; KAN-113…116 and KAN-184 are reopened, KAN-233 (identity
> Task 11, Console sign-in) is reopened, and KAN-244 no longer removes the Console route tree or sign-in screen.
> Workspace provisioning is a service of `platform` that the Console and the ops script (KAN-240) both call; the first
> Admin is invited. Report 3 numbers these use cases UC-60, UC-61 and UC-77 to UC-80; UC-54…56 are not used.

**Owner:** Đặng Tấn Bình

## Description
The Platform Console on `admin.tsolve.io.vn`, where Platform Operators manage Workspaces (UC-60, UC-61, UC-77 to UC-80;
D2, D21). A Platform Operator signs in through `login.` against an allow-list of Operator emails in
the deployment configuration; that session is valid only on `admin.` (D13). The Console holds no Workspace data: it
works on the Workspace registry of `platform` and never runs in a Workspace's context, except the user count of
the Workspace list and the first Admin account (GBR-37). The backend package `console` and the web folder
`features/platform-console/` are *proposed*; the web app chooses the Console's route tree by host (`fe-foundation`).

## Responsibilities
- UC-77 Sign up a company: work email with a code, company name and site name (MSG125, MSG126, MSG139).
- UC-78 Approve or reject a sign-up; an approval creates the Workspace (UC-60) and invites its first Admin.
- UC-79 Monitor Workspaces: status, load and health, number of users (KAN-113).
- UC-61 Suspend / Reactivate a Workspace with a reason (KAN-115); resend the first-Admin invitation (KAN-116).
- UC-80 View Operator Audit.
- Platform Console access: only a Platform Operator (MSG135); no delete, no editing of Admins (D2).
- Platform Console screens.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Platform Console | REST on `admin.` | View, create, suspend, reactivate Workspaces; invite the first Admin |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| platform | Workspace registry | Create, list, suspend and reactivate Workspaces and their Jira sites |
| identity | Accounts | Create the first Admin Account inside the target Workspace; user count per Workspace |
| worker | Job queue, email | Send the invitation email |
| fe-foundation | Web app base | Routes by host, guards, kit, MSG catalog |

## Target Repos
- default: backend/ (`console`, proposed), frontend/ (`platform-console`, proposed).

## Related Artifacts
- Spec: `artifacts/03-modules/platform-console/spec.md` (written when the module is planned)
- Map: `artifacts/03-modules/module-map.md`
- Stories: KAN-113, KAN-114, KAN-115, KAN-116
