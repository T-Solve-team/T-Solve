---
name: ai
owner: Trần Hải Anh
repos: [default]
dependencies: [platform, be-foundation]
complexity: medium
paths:
  - backend/src/main/java/vn/tsolve/ai/**
  - backend/src/test/java/vn/tsolve/ai/**
  - .env.example
  - docs/bug-log.md
---

# Module: ai

**Owner:** Trần Hải Anh

## Description
The AI gateway that every AI feature goes through (GBR-12). It holds the clients of the two models, both on Ollama
on the T-Solve AI VPS (D41): a chat LLM and bge-m3 embeddings (1024 dimensions) for everything (D3); OpenRouter and
every third-party AI service are not used. The AI VPS is reachable only from the application VPS over a private,
encrypted link (`OLLAMA_BASE_URL`), and has no Internet egress; prompts and answers are not logged. PII masking
was dropped on 29/10 (KAN-138 cancelled) because no text leaves the team's own servers. AI is optional: a failure is
reported to the caller, who falls back, and never breaks the system. The module also serves the AI draft and AI
rewrite of a Solution (UC-19) used by the Solution Form, and the model benchmark. It stores no Workspace data; the
callers (`search`, `wiki`, `triage`, `chatbot`) keep their own Workspace-scoped data. The backend package `ai` is
*proposed* (`ai/client/` for the Ollama clients).

## Responsibilities
- `LlmClient` and `EmbeddingClient` with their Ollama implementations; timeouts and failure reporting (KAN-139).
- AI draft Solution and AI rewrite Solution as the Java `SolutionAiService` (UC-19; the writer reads and clicks
  Finish themselves) (KAN-142, KAN-143). `tracker` calls it from its FIT-secured Jira App endpoints (decision Q3,
  05/11); `ai` has no REST endpoint of its own.
- The benchmark of the models on CPU; its result goes to the team notes (KAN-140, assignee Đặng Nhật Minh).
- Issue Assist redesign (KAN-501): the draft on resolve with its no-draft cases, the merge suggestion through
  `search`'s `SimilarSolutions`, the sensitive-data warning, and the batch AI fill for Import.

## Interfaces

### Exposed
| Interface | Type | Description |
|-----------|------|-------------|
| LlmClient | Java (`ai/client`) | Chat completion on the Ollama LLM |
| EmbeddingClient | Java (`ai/client`) | bge-m3 embeddings, 1024 dimensions |
| SolutionAiService | Java (`ai/service`) | Draft or rewrite a Solution for the Solution Form (UC-19); draft on resolve, merge suggestion, batch AI fill; called by `tracker`, `jira-app`, `import-ticket-list` |
| SensitiveDataScanner | Java (`ai/service`) | Warnings for passwords, secrets and personal data in a Solution |

### Consumed
| Dependency | Interface | Description |
|------------|-----------|-------------|
| platform | deployment | `OLLAMA_BASE_URL`, `OLLAMA_CHAT_MODEL` and the Ollama on the AI VPS (no Workspace: `ai` stores nothing) |
| be-foundation | errors | `MessageCodeException` and the global `ProblemDetail` handler |
| search | SimilarSolutions | Port declared by `ai`: the closest Published or Needs update Solution a viewer may see (merge suggestion) |

## Target Repos
- default: backend/ (`ai`, proposed).

## Related Artifacts
- Spec: `artifacts/03-modules/ai/spec.md`; design: `artifacts/04-plans/ai/design.md`
- Map: `artifacts/03-modules/module-map.md`
- Stories: KAN-139, KAN-140, KAN-142, KAN-143 (KAN-138 PII masking cancelled)
