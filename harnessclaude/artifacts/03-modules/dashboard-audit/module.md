---
name: dashboard-audit
owner: Trần Hải Anh (UC-34) · Phạm Tùng Dương (UC-35)
repos: [default]
dependencies: [ticket-review, search, triage, chatbot, tracker, project-integration, workspace, knowledge-gap, identity, ticket-repository, worker]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/analytics/**
  - backend/src/test/java/vn/tsolve/analytics/**
  - backend/src/main/java/vn/tsolve/common/audit/**
  - frontend/src/features/knowledge-dashboard/**
  - frontend/src/features/audit-log/**
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
---

# Module: dashboard-audit

**Owner:** Trần Hải Anh (UC-34) · Phạm Tùng Dương (UC-35)

## Description
Dashboard & Audit (UC-34–35): the knowledge dashboard for a Project Manager's Department or the whole Workspace (last 30 days by default) and the audit log for the Admin. Since the Issue Assist redesign (WP-06, KAN-505) the dashboard also shows what Issue Assist did (solved automatically, Closed for no response, handed to a person, waiting), suggestion accuracy, coverage with the thresholds, MTTR against the 3-month baseline and hours saved, Chatbot deflection, Solutions in Needs update and open Knowledge gaps, each with its formula.

## Responsibilities
- Dashboard figures (GBR-18) and the Issue Assist figures of the brief, with the formula beside each number.
- A nightly read model of Jira Issues (created and resolved times) and daily Chatbot conversation counts, written by a `worker` tenant job.
- The audit log and audit entry detail (the read side of the audit events).
- Screens 9.1–9.3.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Dashboard | REST | Figures per Department or Workspace |
| Audit log | REST | Audit entries |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| ticket-review, search, triage, chatbot, ticket-repository | Records | What the dashboard counts |
| tracker | Suggestion results and outcomes; `TrackerIssueHistory` (proposed) | Issue Assist rates; Jira Issues for MTTR |
| project-integration | `AssistSettings`, `AssistSettingsHistory` (proposed) | Thresholds, first time Issue Assist was turned on |
| workspace | `WorkingHours` | MTTR in Working hours |
| knowledge-gap | `KnowledgeGapTopics` (proposed) | Open Knowledge gap topics |
| identity | `jira_account_links` | The asker's Jira account for deflection |
| worker | Recurring tenant job | The nightly read model |
| be-foundation | Audit events | What the audit log shows |

## Target Repos
- default: backend/ (`analytics`), frontend/ (`knowledge-dashboard`, `audit-log`).

## Related Artifacts
- Spec: `artifacts/03-modules/dashboard-audit/spec.md` (written when the module is planned)
- Map: `artifacts/03-modules/module-map.md`
