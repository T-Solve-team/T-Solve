---
name: project-integration
owner: Đặng Tấn Bình
repos: [default]
dependencies: [workspace, tracker, identity, worker]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/project/**
  - backend/src/test/java/vn/tsolve/project/**
  - frontend/src/features/jira-integration/**
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
  - backend/src/main/java/vn/tsolve/common/audit/AuditAction.java
  - frontend/src/features/audit-log/hooks/audit-filters.ts
  - frontend/src/features/audit-log/mocks/data.ts
  - frontend/src/features/audit-log/mocks/handlers.test.ts
---

# Module: project-integration

**Owner:** Đặng Tấn Bình

## Description
Ticket tracker integration (UC-16–18): a Project Manager adds a Project linked to a tracker project (Jira in the MVP), configures it, and adds or removes Ticket Resolvers. The backend package `vn.tsolve.project` exists on `main`, with the Project entity, repository and `ProjectService.findActivePublicIdByJiraProjectKey` lookup. KAN-127 extends it for UC-16; UC-17 and UC-18 follow separately.

## Responsibilities
Issue Assist redesign (WP-07, KAN-506, 06/12/2026) — replaces the Project Manager's add flow and member edits:
- The Jira site's projects for the Admin; Activate and Deactivate (an immediate Jira sync on Activate).
- A Project's Department (Jira category, else its Project Managers') and its state "Waiting to complete".
- Project Detail Settings: Issue Assist on/off, confidence threshold, automatic closing, default Resolver, the four Needs update thresholds, review deadline.
- The ports `AssistSettings`, `AutoCloseSettings`, `ProjectResolvers`, `NeedsUpdateThresholds`.

Before the redesign:
- Projects: link and test the connection, field mapping, Done statuses, review range.
- Project members (Ticket Resolvers) and the Project's Project Manager.
- The Admin's Jira site address.
- Screens 3.1, 3.2.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Projects | Service interface + REST | Projects, members (read-only, from Jira), settings |
| AssistSettings | Service interface | Issue Assist on/off and confidence threshold of a Project (triage) |
| AutoCloseSettings | Service interface | Automatic closing on/off, X, Y of a Project (tracker) |
| ProjectResolvers | Service interface | Resolvers, Project Managers and default Resolver of a Project (tracker) |
| NeedsUpdateThresholds | Service interface | The four Needs update thresholds of a Project (ticket-review) |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| workspace | Departments | A Project belongs to a Department |
| tracker | `TrackerProjectService.findProject` | Browse check, canonical Jira key and project statuses; Project does not call the tracker client directly |
| identity | `ProjectRoles`, `ProjectCategoryDepartments`, `JiraSync.requestRun()`, event `JiraSyncFinished` | Project Managers, Resolvers, Department (WP-07) |
| notification | `NotificationService.notify` | Default Resolver cleared (WP-07) |
| identity | `TenantScope` and signed-in caller | Bound Workspace and caller id; own Department is read from existing tables through Project's repository |
| worker | Workspace execution boundary | Retained dependency; UC-16 schedules no job |

## Target Repos
- default: backend/ (existing `project` package), frontend/ (`jira-integration`).

## Related Artifacts
- Spec: `artifacts/03-modules/project-integration/spec.md` (UC-16, KAN-127)
- Map: `artifacts/03-modules/module-map.md`
