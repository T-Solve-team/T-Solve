---
module: ai
date: 2026-11-05
total_tasks: 10
owner: Dev
---

# Tasks: ai — iteration 2

Spec: artifacts/03-modules/ai/spec.md
Master: artifacts/04-plans/ai/design.md

Branch per Jira issue (team rule): `feat/KAN-139-ai-ollama-clients`, `feat/KAN-142-ai-solution-draft`,
`feat/KAN-143-ai-solution-rewrite`, each from an up-to-date `main` (Task 2 and Task 3 need the previous task merged,
or branch from it with the user's agreement). One feature per commit, with the user's agreement.

## Task 1: Ollama chat and embedding clients (KAN-139)

**Story:** STORY-001, STORY-002, STORY-003
**Feature:** ollama-clients
**Description:** Add `AiUnavailableException`; `OllamaHttp` (two `RestClient`s with the connect / chat / embed
timeouts, the semaphore of `AI_MAX_CONCURRENT` with `AI_PERMIT_WAIT`, the one-retry rule, one log line per call with
no content); `LlmClient` + `ChatMessage` + `OllamaLlmClient` (`/api/chat`, `stream: false`, optional `format`);
`EmbeddingClient` + `OllamaEmbeddingClient` (`/api/embed`, count and 1024-length checks). Add the eight variables to
`.env.example`. Test-first against WireMock.
**Files:** backend/src/main/java/vn/tsolve/ai/{package-info.java, client/**, exception/AiUnavailableException.java};
backend/src/test/java/vn/tsolve/ai/{client/**, AiStartupTest.java}; .env.example; docs/bug-log.md for any defect.
**Dependencies:** Spec approved; module `planned`.
**Estimated size:** medium.
**Verification:** AC-001.1–001.3, AC-002.1–002.3, AC-003.1–003.8 named tests; edge cases 1–14 (log capture shows no
prompt or answer text); `mvn verify`.

## Task 2: AI draft of a Solution (KAN-142)

**Story:** STORY-004
**Feature:** solution-draft
**Description:** Add the dto records (`IssueContent`, `SolutionSections`, `SolutionDraft`), `SolutionAiService` with
`draft`, and `SolutionAiServiceImpl.draft`: the draft prompt, the five-field JSON schema, the 12,000-character cut,
the checks of AC-004.2 and the fallback draft. Tested with a fake `LlmClient`.
**Files:** backend/src/main/java/vn/tsolve/ai/{dto/**, service/SolutionAiService.java,
service/impl/SolutionAiServiceImpl.java}; backend/src/test/java/vn/tsolve/ai/service/impl/SolutionAiServiceImplTest.java;
docs/bug-log.md for any defect.
**Dependencies:** Task 1.
**Estimated size:** small–medium.
**Verification:** AC-004.1–004.5 named tests; edge cases 16–21 and 27; `mvn verify`. Tell the `tracker` owner the
draft call and `isAiDraft` → MSG67.

## Task 3: AI rewrite of a Solution (KAN-143)

**Story:** STORY-005
**Feature:** solution-rewrite
**Description:** Add `AiRewriteUnavailableException` (503, MSG68) and `SolutionAiService.rewrite` in
`SolutionAiServiceImpl`: the rewrite prompt over the filled sections, empty sections kept empty, the checks of
AC-005.3, no call when every section is empty, no save of any kind.
**Files:** backend/src/main/java/vn/tsolve/ai/{exception/AiRewriteUnavailableException.java,
service/SolutionAiService.java, service/impl/SolutionAiServiceImpl.java};
backend/src/test/java/vn/tsolve/ai/service/impl/SolutionAiServiceImplTest.java; docs/bug-log.md for any defect.
**Dependencies:** Task 2.
**Estimated size:** small.
**Verification:** AC-005.1–005.5 named tests; edge cases 23–27; `mvn verify`; `sdd.ts trace ai` shows all 24
criteria covered. Tell the `tracker` owner the rewrite call and MSG68.

## Task 4: PR #122 review fixes (KAN-142)

**Story:** STORY-004, STORY-005
**Feature:** solution-review-fixes
**Description:** Apply the PR #122 review (Trần Trung Hiếu, 05/11) and the AC-004.2 change of 06/11: the draft
prompt puts the summary, description and each comment in tags, and the system prompt says tagged text is data,
never instructions; every fallback logs `op=draft outcome=fallback reason=<LLM_FAILURE|PARSE_ERROR|BLANK_SECTION|OVERSIZE>`
with no text; the fallback's Symptoms is cut to 10,000 characters and its Resolution steps to what remains (BUG-132);
no cut splits a surrogate pair (BUG-133); `draft(null)` / `rewrite(null)` are rejected explicitly (BUG-134).
**Files:** backend/src/main/java/vn/tsolve/ai/service/impl/SolutionAiServiceImpl.java;
backend/src/test/java/vn/tsolve/ai/service/impl/SolutionAiServiceImplTest.java; docs/bug-log.md.
**Dependencies:** Task 2, Task 3.
**Estimated size:** small.
**Verification:** AC-004.2 and AC-004.4 tests updated; tests named with BUG-132, BUG-133, BUG-134; `mvn verify`.

---

## Task 5: The AI draft leaves unknown sections empty (KAN-474)

**Story:** STORY-004
**Feature:** draft-leaves-unknown-empty
**Description:** AC-004.1, AC-004.2 (2026-11-27): the draft prompt tells the LLM to fill only what the summary,
description and comments say and leave other sections empty; an empty section no longer triggers the fallback draft.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/ai/service/impl/SolutionAiServiceImpl.java`, its draft prompt resource
- Test: `SolutionAiServiceImplTest`
**Dependencies:** none
**Estimated size:** small

---

## Issue Assist redesign (KAN-501): Tasks 6–9

Spec changelog rows of 2026-12-05 and 2026-12-07; design "Change 2026-12-08: Issue Assist redesign (KAN-501)".
One branch for the Jira issue, `feat/KAN-501-ai-issue-assist` from an up-to-date `main`, one commit per task (plus its
harness commit), in the order 6 → 7 → 8 → 9 (Tasks 6, 7 and 9 change the same two files). Paths: `B/` is
`backend/src/main/java/vn/tsolve/ai/`, `BT/` is `backend/src/test/java/vn/tsolve/ai/`. Test names start with the AC id
(`AC_006_1_...`). Verification for each task: `bun harnessclaude/hooks/sdd.ts trace ai STORY-00n`, then `mvn verify`
(tests + `spotless:check`); report before committing.

## Task 6: Draft on resolve with the no-draft outcomes

**Story:** STORY-006
**Feature:** draft-on-resolve
**Jira:** KAN-501 · branch `feat/KAN-501-ai-issue-assist`
**Description:** `ResolveOutcome` and `SolutionAiService.draftOnResolve(issue, outcome)`: null outcome →
`IllegalArgumentException`, no LLM call (AC-006.3); `RESOLVED_BY_PERSON` → `Optional.of(draft(issue))`, fallback
included (AC-006.1, AC-006.4); `SOLVED_AUTOMATICALLY`, `CLOSED_NO_RESPONSE`, `CONFIRMED_DUPLICATE` → empty, no LLM call
(AC-006.2).
**Files:**
- Create: `B/dto/ResolveOutcome.java`
- Modify: `B/service/SolutionAiService.java`, `B/service/impl/SolutionAiServiceImpl.java`
- Test: `BT/service/impl/DraftOnResolveTest.java` (AC-006.1–006.4, edge cases 28–29); `docs/bug-log.md` for any defect
**Dependencies:** none (spec approved 08/12)
**Estimated size:** small
**Verification:** AC-006.1–006.4 named tests; `mvn verify`.

## Task 7: Merge suggestion through SimilarSolutions

**Story:** STORY-007
**Feature:** merge-candidate
**Jira:** KAN-501 · branch `feat/KAN-501-ai-issue-assist`
**Description:** The port `SimilarSolutions` and the records `SimilarSolution`, `SolutionContent`, `MergeSuggestion`;
`SolutionAiService.mergeCandidate(viewerUserId, content)` in `SolutionAiServiceImpl` with
`ObjectProvider<SimilarSolutions>` (decision Q5, no stand-in class): all blank → empty, no call (AC-007.4); no bean →
empty; one `closest` call, suggestion when similarity ≥ `AI_MERGE_SIMILARITY` (AC-007.1, AC-007.2); any
`RuntimeException` → empty, WARN with the error class only (AC-007.3); only returns (AC-007.6). Constructor reads
`AI_MERGE_SIMILARITY` (default 0.9) and fails the context on a value outside 0–1 (AC-007.5). Add
`# AI_MERGE_SIMILARITY=0.9` to `.env.example`.
**Files:**
- Create: `B/service/SimilarSolutions.java`, `B/dto/SimilarSolution.java`, `B/dto/SolutionContent.java`,
  `B/dto/MergeSuggestion.java`
- Modify: `B/service/SolutionAiService.java`, `B/service/impl/SolutionAiServiceImpl.java`, `.env.example`
- Test: `BT/service/impl/MergeCandidateTest.java` (AC-007.1–007.4, AC-007.6, edge cases 30–32),
  `BT/client/AiStartupTest.java` (AC-007.5, edge case 33); `docs/bug-log.md` for any defect
**Dependencies:** Task 6 (same files)
**Estimated size:** small
**Verification:** AC-007.1–007.6 named tests; `mvn verify`. Tell search Task 37 the package of the port (design).

## Task 8: Sensitive-data warning by patterns and the LLM

**Story:** STORY-008
**Feature:** sensitive-data-scan
**Jira:** KAN-501 · branch `feat/KAN-501-ai-issue-assist`
**Description:** `SolutionSection`, `SensitiveKind`, `SensitiveFinding`, `ScanResult`; `SensitivePatterns` (table S1,
Luhn and IP range checks in code); `SensitiveDataScannerImpl.scan`: pattern findings (AC-008.1), then one LLM call with
the findings schema and tagged sections (AC-008.2), AI findings dropped when not in their section or covered by a
pattern (AC-008.2, AC-008.4), pattern-only result with `aiChecked` false on any LLM or schema failure (AC-008.3),
masking (AC-008.5), all empty → no call (AC-008.6), no change or storage (AC-008.7), order (AC-008.8), one log line with
counts only.
**Files:**
- Create: `B/dto/SolutionSection.java`, `B/dto/SensitiveKind.java`, `B/dto/SensitiveFinding.java`,
  `B/dto/ScanResult.java`, `B/service/SensitiveDataScanner.java`, `B/service/impl/SensitivePatterns.java`,
  `B/service/impl/SensitiveDataScannerImpl.java`
- Test: `BT/service/impl/SensitivePatternsTest.java` (each S1 kind with a match and a near-miss; edge case 35),
  `BT/service/impl/SensitiveDataScannerImplTest.java` (AC-008.1–008.8 with a stubbed `LlmClient`, log capture for edge
  case 34, edge cases 36–38); `docs/bug-log.md` for any defect
**Dependencies:** none in code; after Task 7 on the branch
**Estimated size:** medium
**Verification:** AC-008.1–008.8 named tests; `mvn verify`.

## Task 9: Batch AI fill for Import

**Story:** STORY-009
**Feature:** batch-ai-fill
**Jira:** KAN-501 · branch `feat/KAN-501-ai-issue-assist`
**Description:** `BatchProgress` and `BatchDraft`; `SolutionAiService.draftBatch(issues, progress)` in
`SolutionAiServiceImpl` (injects `SensitiveDataScanner`): a plain loop on the caller's thread (AC-009.1); `draft` with
`isAiDraft` true → `DRAFTED` with sections and `scan` (AC-009.2), false → `FAILED`, no sections, no scan, next row
(AC-009.3); `progress.onIssueDone(position, done, total, draft)` after each row (AC-009.4); `false` → the rest
`NOT_RUN`, no more LLM calls (AC-009.5); empty list → empty, no call (AC-009.6); never throws for an AI failure
(AC-009.7).
**Files:**
- Create: `B/service/BatchProgress.java`, `B/dto/BatchDraft.java`
- Modify: `B/service/SolutionAiService.java`, `B/service/impl/SolutionAiServiceImpl.java`
- Test: `BT/service/impl/DraftBatchTest.java` (AC-009.1–009.7, edge cases 39–40, stubbed `LlmClient` and
  `SensitiveDataScanner`); `docs/bug-log.md` for any defect
**Dependencies:** Task 8 (`SensitiveDataScanner`)
**Estimated size:** small–medium
**Verification:** AC-009.1–009.7 named tests; `bun harnessclaude/hooks/sdd.ts trace ai` shows all 51 criteria
covered except AC-003.9 / AC-003.10 (platform WP-11, not in KAN-501); `mvn verify`. Tell the `jira-app` (Đặng Tấn
Bình), `search` and `import-ticket-list` (Đặng Nhật Minh) owners the calls are on `main`.

## Task 10: AI call counter for the platform dashboards

**Story:** STORY-003
**Feature:** ai-calls-counter
**Jira:** KAN-532 · branch `feat/KAN-532-ai-calls-counter`
**Description:** Master design "Change 2026-12-09: AI call counter". `OllamaHttp` takes the `MeterRegistry` by
constructor; `post(...)` increments `tsolve_ai_calls_total` once per call in a `finally`, tags `workspace`
(`TenantMetrics.workspaceTag()`) and `status` (`success` when it returns, `failure` when it throws, a refused slot
included) and no other tag (AC-003.9, AC-003.10). The existing constructors' callers (the two clients' wiring and the
tests) pass the registry. Test-first, names with the AC ids; edge cases 42–45.
**Files:**
- Modify: `B/client/OllamaHttp.java` (a `@Component`: both constructors gain the `MeterRegistry` parameter)
- Test: `BT/client/OllamaHttpTest.java` (AC-003.9: success, failure after retry, retry then success counts once,
  refused slot counts as failure, `_none` without a Workspace and the site name with one; AC-003.10: the meter's tags
  are exactly `workspace` and `status`); the other tests that build `OllamaHttp`
  (`BT/client/OllamaEmbeddingClientTest.java`, `BT/client/OllamaLlmClientTest.java`) pass a `SimpleMeterRegistry`
**Dependencies:** `TenantMetrics` and the Prometheus registry (platform, on `main`)
**Estimated size:** small
**Verification:** `bun harnessclaude/hooks/sdd.ts trace ai` shows AC-003.9 and AC-003.10 covered; `mvn verify`. Tell
Hiếu (platform) the counter is on `main`.

## Task 11: A batch waits for a free slot

**Story:** STORY-009, STORY-003
**Feature:** batch-permit-wait
**Jira:** KAN-502 · branch `feat/KAN-502-import-ticket-list-ai-fill`
**Description:** AC-009.8 and AC-003.5: master design "Change 2026-12-15".
**Files:**
- Modify: `B/client/OllamaHttp.java`, `B/client/LlmClient.java`, `B/client/OllamaLlmClient.java`, `B/service/SensitiveDataScanner.java`,
  `B/service/impl/SensitiveDataScannerImpl.java`, `B/service/impl/SolutionAiServiceImpl.java`, `.env.example`, `infra/staging.env.example`
- Test: `OllamaHttpTest`, `OllamaLlmClientTest`, `DraftBatchTest`, `SensitiveDataScannerImplTest`
**Dependencies:** Task 9
**Estimated size:** small

## Task 12: Batches leave one slot free

**Story:** STORY-009
**Feature:** batch-slot-limit
**Jira:** KAN-502 · branch `feat/KAN-502-import-ticket-list-ai-fill`
**Description:** AC-009.8 (2026-12-19): calls of batches take a second semaphore of `AI_MAX_CONCURRENT` − 1
permits (at least 1) before a slot, within the same `AI_BATCH_PERMIT_WAIT`. PR #551 review; replaces the follow-up
KAN-571.
**Files:**
- Modify: `B/client/OllamaHttp.java`
- Test: `BT/client/OllamaHttpTest.java` (two batch calls in flight with 2 slots: another call still gets a slot)
**Dependencies:** Task 11
**Estimated size:** small
**Verification:** `mvn test -Dtest=OllamaHttpTest`; `mvn verify`.

## Task 13: Chat calls send think false

**Story:** STORY-001
**Feature:** chat-think-false
**Jira:** KAN-377 · branch `feat/KAN-377-chatbot-tune-rag-retrieval`
**Description:** AC-001.1 (2026-12-23): master design "Change 2026-12-23".
**Files:**
- Modify: `B/client/OllamaLlmClient.java`
- Test: `BT/client/OllamaLlmClientTest.java` (a normal and a batch call)
**Dependencies:** none
**Estimated size:** small
**Verification:** `mvn test -Dtest=OllamaLlmClientTest`; the CI of the pull request.

## Task 14: Keep a section without Vietnamese marks as written

**Story:** STORY-005
**Feature:** keep-unaccented-section
**Jira:** KAN-709 · branch `fix/KAN-709-ai-keep-unaccented-sections`
**Description:** AC-005.6 and AC-005.1 (2026-12-29): master design "Change 2026-12-29".
**Files:**
- Modify: `B/service/impl/SolutionAiServiceImpl.java`
- Test: `BT/service/impl/SolutionAiServiceImplTest.java` (cases 50 to 53, `…_AC_005_6_BUG_635`)
**Dependencies:** none
**Estimated size:** small
**Verification:** the CI of the pull request.

## Task 15: Chat calls send temperature 0

**Story:** STORY-001
**Feature:** chat-temperature-zero
**Jira:** KAN-708 · branch `fix/KAN-708-ai-chat-temperature`
**Description:** AC-001.1 (2026-12-30): master design "Change 2026-12-30".
**Files:**
- Modify: `B/client/OllamaLlmClient.java`
- Test: `BT/client/OllamaLlmClientTest.java` (case 54, `…_AC_001_1`)
**Dependencies:** none
**Estimated size:** small
**Verification:** the CI of the pull request; then the golden set on staging.
