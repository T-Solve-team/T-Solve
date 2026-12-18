---
name: jira-app
owner: Đặng Tấn Bình
repos: [default]
dependencies: [project-integration, ticket-repository, ticket-review, triage, tracker, identity, ai, chatbot, worker]
complexity: large
paths:
  - jira-app/**
  - backend/src/main/java/vn/tsolve/jiraapp/**
  - backend/src/test/java/vn/tsolve/jiraapp/**
  - backend/src/test/java/vn/tsolve/ticket/**/SolutionForm*
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
---

# Module: jira-app

**Owner:** Đặng Tấn Bình

## Description
The T-Solve Jira App on Atlassian Forge: the Solution Form when an issue moves to a Done status (UC-19, with AI drafting and rewriting), the Issue Panel with the Solution's review status and, since the Issue Assist redesign (KAN-500), what T-Solve did with the issue — outcome, suggested Solution, Possible duplicate — with the Resolver's actions; the Ask T-Solve page; the daily Draft reminder.

## Responsibilities
- Solution Form, drafts banner and Issue Panel inside Jira.
- Calls to the T-Solve API (Forge Remote).

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Jira App | Forge modules | Screens inside Jira |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| ticket-repository | Submission | Sends the Solution |
| triage | Issue Assist | Issue Assist result, duplicate actions, wrong marks |
| ticket-review | Review feedback | Review status and reasons shown in the panel |
| identity | Jira account link | The T-Solve user of a Jira account, linked by the Jira synchronisation |
| project-integration | Projects | Which tracker projects are linked |

## Target Repos
- default: jira-app/.

## Related Artifacts
- Spec: `artifacts/03-modules/jira-app/spec.md` (written when the module is planned)
- Map: `artifacts/03-modules/module-map.md`
- Stories: KAN-22, KAN-23, KAN-124, KAN-130, KAN-131
