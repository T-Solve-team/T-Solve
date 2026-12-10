---
name: knowledge-gap
owner: Trần Trung Hiếu
repos: [default]
dependencies: [platform, identity, ai, worker, fe-foundation, chatbot, triage, notification]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/knowledgegap/**
  - backend/src/test/java/vn/tsolve/knowledgegap/**
  - frontend/src/features/knowledge-gap/**
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/tsolve-api.yaml
  - frontend/src/shared/api/generated/**
  - backend/src/main/java/vn/tsolve/integration/KnowledgeGap*.java
  - backend/src/test/java/vn/tsolve/integration/KnowledgeGap*.java
  - docs/bug-log.md
---

# Module: knowledge-gap

**Owner:** Trần Trung Hiếu

## Description
Finds the topics people asked about that T-Solve had no knowledge for (glossary: **Knowledge gap**), so a Project
Manager knows which Solution or Wiki page to write next. Added by the Issue Assist redesign (decompose of
05/12/2026); brief `02-discovery/issue-assist-redesign.md`, section "Knowledge gaps" (stories about gaps, incl. 59).

## Responsibilities
- Receive gap signals: a Chatbot question answered without a source (`chatbot`) and a new Issue with no suggestion
  (`triage`, classification NO_SUGGESTION / BELOW_THRESHOLD).
- Group signals into topics: a signal joins the topic whose centre has similarity ≥ 0.8 with it, otherwise starts a
  new topic (embeddings from `ai`).
- The Knowledge gap screen: topics with their signal count and examples; close a topic when knowledge was written;
  reopen a closed topic when 3 new signals arrive within 14 days.
- Tell the Project Manager about a new or reopened topic through `notification` (if the spec keeps it).

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Gap signal listener | Application event | Consumes the gap events published by `chatbot` and `triage`; neither calls this module |
| `GET /api/v1/knowledge-gaps`, close a topic | REST | The Knowledge gap screen |

### Consumed
| Interface | From | Description |
|-----------|------|-------------|
| `TenantContext` | `platform` | Topics stay in their Workspace |
| Roles, Project membership | `identity` | Who may see a Project's topics |
| Embeddings | `ai` | Similarity of a signal with a topic centre |
| Job queue | `worker` | Group signals in the background |
| Gap events | `chatbot`, `triage` | Signal shape to agree with WP-05 (chatbot) and triage |
| `NotificationService` | `notification` | Tell the Project Manager |
| App routes, menu | `fe-foundation` | The screen's route and menu entry |

## Decompose decisions (05/12/2026)
- `chatbot` and `triage` **publish application events**; this module listens. No arrow points from them to here, so
  the graph stays a DAG.

## Estimated complexity
medium
