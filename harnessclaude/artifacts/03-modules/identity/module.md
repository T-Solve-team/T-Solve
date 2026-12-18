---
name: identity
owner: Trần Trung Hiếu (UC-01–03) · Phạm Tùng Dương (UC-04–09, RBAC rules)
repos: [default]
dependencies: [platform, be-foundation, fe-foundation]
complexity: large
paths:
  - backend/src/main/java/vn/tsolve/identity/**
  - backend/src/test/java/vn/tsolve/identity/**
  - frontend/src/features/auth/**
  - frontend/src/features/my-profile/**
  - frontend/src/features/users/**
  - frontend/src/mocks/session.ts
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
  - frontend/src/app/dev/**
  - frontend/src/shared/auth/sign-in.ts
  - frontend/src/app/router/routes.tsx
---

# Module: identity

**Owner:** Trần Trung Hiếu (UC-01–03) · Phạm Tùng Dương (UC-04–09, RBAC rules)

## Description
Role-Based Access Control (UC-01–09, UC-59): sign in with the company account through the OIDC Provider and log out, my profile, linking the user's Jira account, the user list, adding users (fallback to the Jira synchronisation), account status, roles and Department, and handing over Spaces.

## Responsibilities
- OIDC sign-in (Google in the MVP) on the central `login.` site for a Workspace site, the Platform Console on `admin.` (allow-listed Platform Operators) and the Jira account link; logout; the session cookie and the sessions in Redis (HLA, 3/11).
- User accounts: synchronised from Jira every 15 minutes and on "Sync now", matched by email (Issue Assist redesign, STORY-012..016, ADR-0005); Active / Deactivated (also "Removed from Jira"); Admin and Knowledge Manager assigned by hand, Project Manager and Resolver derived from Jira project roles; the Department from Jira groups; the Spaces of a Knowledge Manager. "Add user" stays as a fallback; an Account added by hand is taken over by the synchronisation when its email appears in Jira. A Project's only Active Project Manager cannot be deactivated until the change is made in Jira.
- The Jira mapping: Jira project role → Project role, Jira group → Department, Jira project category → Department.
- Project roles: who the Project Managers and Resolvers of a Project are (`ProjectRoles`), and the hand-over and notice when a Project Manager changes (`ProjectHandedOver`, `NotificationService.notify` PROJECT_HANDED_OVER).
- Hand Over Responsibilities (Spaces) before a role change or deactivation (D3), and the hand-over a synchronisation opens.
- UC-59 Link ticket tracker account: tie the Account to its Jira account (recorded by the Jira synchronisation since 05/12; the manual confirmation is retired).
- Screens 1.1.1, 1.2.1, 1.3.1–1.3.3.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Users | Service interface + REST | User accounts, roles, status |
| ProjectRoles | Service interface | Project Managers and Resolvers of a Project (Active Accounts); `project-integration` builds `ProjectResolvers` from it |
| ProjectCategoryDepartments | Service interface | The Department a Jira project category maps to, for Project discovery |
| ProjectHandedOver | Spring event | A Project Manager change: Project, previous Project Manager, recipients |
| FirstAdminCreator | Service interface (declared by `platform`, implemented here) | `UUID createFirstAdmin(UUID workspaceId, String email)`: creates the first Admin Account of a new Workspace, Active, and returns its id (platform AC-013.14; identity STORY-010) |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| platform | Tenant Context, Registry, Database Router | The Workspace record and status, `runIn` in a Workspace's own database, the Registry database for sign-in states and hand-off codes, `workspace_email` (HLA, 3/11) |
| be-foundation | Roles, session, errors | Security and `/me` |
| workspace | Departments, `JiraServiceAccount`, `WorkspaceLookup` | The Departments; the Jira App token and site for the synchronisation; the company domain |
| worker | Tenant jobs | The recurring synchronisation and "Sync now" |
| notification | `NotificationService.notify` | PROJECT_HANDED_OVER |
| project-integration | Projects | The Active Projects and their Jira projects, read by the synchronisation |

## Target Repos
- default: backend/ (`identity`), frontend/ (`auth`, `my-profile`, `users`).

## Related Artifacts
- Spec: `artifacts/03-modules/identity/spec.md` (written when the module is planned)
- Map: `artifacts/03-modules/module-map.md`
- Stories: KAN-103…112, KAN-117, KAN-118, KAN-160, KAN-197, KAN-229…239, KAN-247 (Task 14)
