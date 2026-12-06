---
name: search
owner: Trần Hải Anh
repos: [default]
dependencies: [ticket-repository, ai, worker]
complexity: large
paths:
  - backend/src/main/java/vn/tsolve/search/**
  - backend/src/test/java/vn/tsolve/search/**
  - backend/src/test/resources/db/changelog/search-only.xml
  - frontend/src/features/search/**
  - frontend/src/features/feedback/**
  - frontend/src/features/tickets/pages/TicketListPage*
  - frontend/src/features/tickets/components/TicketList*
  - frontend/src/features/tickets/hooks/useTicketList*
  - frontend/src/features/tickets/mocks/**
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
---

# Module: search

**Owner:** Trần Hải Anh

## Description
Intelligent Retrieval and Reuse & Feedback (UC-26–28): the Solutions screen (search, list and "mine" in one place), semantic search of the Published and Needs update Solutions a user may use by Solution scope, and Helpful / Not helpful feedback; the retrieval interfaces shared with triage, the chatbot and ai.

## Responsibilities
- Embeddings and semantic search over the Published and Needs update Solutions a user may use by Solution scope (footnote ²; Issue Assist redesign 05/12).
- The Solutions screen: the list with no query, ranked results with one, filters Project, Department, Status, Solution scope, Source and Mine, one row per version chain, the Needs update warning (formerly 6.1 Search, 6.2 Ticket List and My Solutions; footnote ⁵).
- Feedback on Published Solutions, and the Feedback event and counts for `ticket-review`.
- The shared retrieval interfaces (KAN-38): `SolutionRetrieval` for triage and the chatbot, `SimilarSolutions` for ai.
- Screens: Solutions (6.1 + 6.2 merged), 8.1.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Retrieval | Service interface | `SolutionRetrieval`: Solutions nearest to a vector, by Solution scope |
| SimilarSolutions | Service interface (port of `ai`) | The closest Published or Needs update Solution a viewer may see |
| TicketFeedbackCounts, TicketFeedbackChangedEvent | Service interface, event | Feedback counts since a time and a Feedback-stored event, for `ticket-review` |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| ticket-repository | Tickets | What is searched: status, Solution scope, version chain |
| ai | EmbeddingClient, SimilarSolutions | Embeddings; the port this module implements |
| identity | ScopeAccessService, ProjectMembershipLookup | The user's Departments and Projects |
| wiki | Wiki documents | Documents for retrieval |

## Target Repos
- default: backend/ (`search`), frontend/ (`search`, `feedback`, the Ticket List files of `tickets`).

## Related Artifacts
- Spec: `artifacts/03-modules/search/spec.md` (written when the module is planned)
- Map: `artifacts/03-modules/module-map.md`
