---
name: triage
owner: Trần Hải Anh
repos: [default]
dependencies: [tracker, search, wiki, ai, worker]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/triage/**
  - backend/src/test/java/vn/tsolve/triage/**
  - backend/src/main/java/vn/tsolve/common/config/TriageProperties.java
  - backend/src/test/java/vn/tsolve/common/config/TriagePropertiesTest.java
  - frontend/src/features/triage/**
  - backend/src/main/resources/db/changelog/**
  - frontend/openapi/**
  - frontend/src/shared/api/generated/**
  - docs/bug-log.md
---

# Module: triage

**Owner:** Trần Hải Anh

## Description
AI Solution Suggestion (UC-36, UC-37, UC-65, UC-66; GBR-35). For a new issue of a linked Jira project, triage computes
the Confidence from the Published tickets the Project may use, looks for a possible duplicate and classifies the issue
as Simple or Complex (spec T1–T5). For a Simple issue the LLM writes a suggested solution from those tickets and the
Company-wide Wiki documents; the `tracker` posts it as a comment, records the answer (Solved / Not solved) and hands
every other issue to a Resolver. The models run on the team's own Ollama, so there is no PII masking. The Issue Assist
screen shows the result to Reporters with an account, Resolvers and Project Managers.

## Responsibilities
- The shared search call and the relevance threshold that decides whether to suggest (KAN-47).
- The suggested solution, run as a `worker` job on the tracker's `IssueRecordedEvent` (KAN-47, triage STORY-005).
- Simple / Complex, possible duplicates, wrong marks and the accuracy per threshold.
- UC-37 View Issue Assist (the comment and the answer belong to `tracker`).
- Screens 10.1, 10.2.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| Suggestion | Service interface + REST | Suggestions, answers and history |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| search | Retrieval | Sources for the suggestion |
| wiki | Wiki documents | Sources for the suggestion |

## Target Repos
- default: backend/ (`triage`, proposed), frontend/ (`triage`).

## Related Artifacts
- Spec: `artifacts/03-modules/triage/spec.md` (written when the module is planned)
- Map: `artifacts/03-modules/module-map.md`
- Stories: KAN-47, KAN-149 (KAN-126 in `project-integration`, KAN-131 in `jira-app`, KAN-244 in `fe-foundation`)
