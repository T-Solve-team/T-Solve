---
module: ai
date: 2026-11-05
owner: BA
---

# Spec: ai

> **Platform asks (06/12, KAN-518 / KAN-528):** criteria AC-003.9 and AC-003.10 were added by the platform owner. Plan and implement them; do not drop or reword them without Hiếu's OK.

## Changelog

| Date | Story | Change | Reason |
|------|-------|--------|--------|
| 2026-11-05 | STORY-001..STORY-005 | Initial spec: the Ollama chat and embedding clients with their limits (KAN-139), the AI draft (KAN-142) and the AI rewrite (KAN-143) of a Solution as a Java service | Plan the `ai` module (KAN-139, KAN-142, KAN-143). Hải Anh 05/11: one spec for all three (Q1); plain `RestClient` to Ollama's own API, no Spring AI (Q2); draft and rewrite are a Java service that `tracker` calls from its FIT-secured Jira App endpoints, `ai` has no REST of its own (Q3); connect 2 s, chat 60 s, embed 10 s, one retry on a connection error or 5xx only, 2 calls at a time per process with a 1 s wait for a slot, failures thrown as an unchecked exception that ends as 503 MSG06 when nobody catches it (Q4) |
| 2026-11-06 | STORY-004 | AC-004.2 reworded: the fallback draft's Symptoms is cut to 10,000 characters and its Resolution steps to what remains of the 10,000, without splitting a character, so the fallback fits the Solution template | PR #122 review (Trần Trung Hiếu, 05/11): a description over 10,000 characters made a fallback the Solution form rejects (GBR-33), breaking AC-004.3 at the caller; Hải Anh 06/11 chose one 10,000 total, Symptoms first |
| 2026-11-27 | STORY-004 | AC-004.1: the LLM fills only what the issue and its comments say and leaves the other sections empty; AC-004.2: an empty section no longer causes the fallback draft. | User decision 2026-11-27 (KAN-474): when an issue moves to Done, AI fills the whole Solution form from the issue title, description and comment conversation, and leaves empty what it cannot tell; the job runs in the background so nobody waits for it. |
| 2026-12-05 | STORY-006..009 (new) | **Issue Assist redesign (WP-02, KAN-501).** New STORY-006 draft on resolve with the no-draft cases (AC-006.1–006.4), STORY-007 merge suggestion through the port `SimilarSolutions` (AC-007.1–007.6), STORY-008 sensitive-data warning by patterns and the LLM (AC-008.1–008.8, table S1), STORY-009 batch AI fill for Import (AC-009.1–009.7). New env `AI_MERGE_SIMILARITY`. Functional 6–9, Non-Functional 2, Out of Scope, Interface Contracts, Required from other modules and Definition of Done follow. STORY-001..005 unchanged | Brief `02-discovery/issue-assist-redesign.md` stories 29, 30, 32, 33, 51, 52; handoff WP-02. User decisions 05/12 (grill): the no-draft rule lives in `ai` and covers only an Issue the Reporter marked Solved, Closed for no response or a confirmed duplicate; `ai` runs the merge check, `search` embeds the content its own way and compares with the Published and Needs update Solutions the Resolver may see, threshold 0.9 from an env variable; the scan uses patterns (passwords, keys and tokens; email and phone; national id and card numbers; internal IPs and host names) plus the LLM for other kinds, warns only, shows the kind, section and a masked excerpt, and falls back to the patterns when the LLM fails; the batch runs one row at a time, can be stopped, leaves a failed row empty and scans each drafted row, with no merge check |
| 2026-12-06 | STORY-003 | Added AC-003.9 (counter `tsolve_ai_calls_total{workspace, status}`, once per `LlmClient` / `EmbeddingClient` call, retries in one count, a refused slot counts as `failure`) and AC-003.10 (no other label, no content); Non-Functional 3 reads the bound Workspace only for the metric label; "Required from other modules" gains a `platform` row (`TenantMetrics`, registry, `WorkspaceCatalog.findAll()`) (platform WP-11) | Platform design "Ports owed by other modules" (WP-11); Hiếu 06/12 (KAN-518 / KAN-528, KAN-532): Q11 → A |
| 2026-12-07 | STORY-009 | AC-009.4 reworded: `progress` also receives the `BatchDraft` of the issue that is done; `BatchProgress.onIssueDone` gains the parameter `draft` | Contract pair WP-02 ↔ WP-03: import-ticket-list decision A5 asked for it, so each imported row is stored as soon as it is drafted (`02-discovery/issue-assist-spec-conflicts.md` D7). Asked by the user (Đặng Nhật Minh) 07/12; module owner Trần Hải Anh to be told |
| 2026-12-08 | — | Non-Functional 2 and 3 were listed twice (the 05/12 and 06/12 rows merged side by side): one item each now, 2 keeping the sensitive-data match and masked excerpt, 3 keeping the metric label of AC-003.9. No criterion changed | Planning KAN-501 (Trần Hải Anh, 08/12): a merge left duplicate items |
| 2026-12-15 | STORY-003, STORY-009 | New AC-009.8: an LLM call of a batch waits up to `AI_BATCH_PERMIT_WAIT` (default 5 min) for a free slot. AC-003.5 names that exception. Other calls keep `AI_PERMIT_WAIT` | Evaluation of import-ticket-list Task 37 (KAN-502): a busy AI server made a batch mark issues `FAILED` that the LLM never saw. Decided by the user (Đặng Nhật Minh) 15/12; module owner Trần Hải Anh to be told |
| 2026-12-19 | STORY-009 | AC-009.8: calls of batches hold at most `AI_MAX_CONCURRENT` − 1 slots (at least 1), so one slot stays free for other calls | PR #551 review (KAN-502): two Workspaces running AI fill held both slots, so a Wiki embed or a suggestion call got no slot for the whole runs. Done in this PR instead of the follow-up KAN-571; decided by the user (Đặng Nhật Minh) 19/12 |
| 2026-12-23 | STORY-001 | AC-001.1: every chat call, a batch call included, also sends `"think": false` | KAN-377: a hybrid model such as Qwen3 otherwise writes a thinking block before the answer, which uses up the chat time limit (part of BUG-335). Module owner Trần Hải Anh to be told |
| 2026-12-26 | STORY-003, STORY-009 | AC-009.8: an embedding call of the Wiki indexing job also waits up to `AI_BATCH_PERMIT_WAIT` and shares the slot limit of the batches. AC-003.5 names it. Every other embedding call keeps `AI_PERMIT_WAIT` | BUG-656 (KAN-649): five long documents published together failed after 1 s without a free slot and waited for the retry of the job, up to 162 s. Decided by the module owner Trần Hải Anh 26/12 |
| 2026-12-26 | STORY-003, STORY-009 | New AC-009.9: an embedding or LLM call of the suggestion job waits up to `AI_BATCH_PERMIT_WAIT` for a free slot, outside the slot limit of the batches. AC-003.5 names it | BUG-632 (KAN-667): the worker runs 4 jobs at a time for 2 slots, so a suggestion job without a slot failed after 1 s and started again only after the retry delay of the job runner. Decided by the module owner Trần Hải Anh 26/12 |
| 2026-12-27 | STORY-004 | New AC-004.6: the draft ignores the comments that T-Solve's own Jira account wrote, in the LLM call and in the fallback draft | BUG-676 (KAN-701): AI fill took a suggestion that nobody had confirmed as the root cause and the resolution steps. Decided by the module owner Trần Hải Anh 27/12 |
| 2026-12-29 | STORY-005 | New AC-005.6: a section written in Vietnamese without marks comes back exactly as written and is not sent to the LLM. AC-005.1 names the exception | BUG-635, still wrong on staging on 28/12 (build 62b2a4dab): "cam laptop" (plug in) became "tắt laptop" (turn off) and "cho den trang" (until the light is white) became "chờ đến trang". Prompt rules did not help, and a check of the letters cannot see the second case. Accepted cost: such a section gets no marks and no rewrite. Adding marks when a document is uploaded was considered and dropped. User decision (Đặng Nhật Minh) 29/12; module owner Trần Hải Anh to be told |
| 2026-12-30 | STORY-001 | AC-001.1: every chat call, a batch call and a suggestion job call included, also sends `"options": {"temperature": 0}` | BUG-616 and BUG-641 (KAN-708): the request named no temperature, so Ollama sampled with its default and the same question could be answered right in one run and wrong in the next (seen before as BUG-246). With 0 the model takes its most likely words, so a fix can be checked with one run of the golden set. It applies to every AI feature that uses `LlmClient`. Accepted cost: "Rewrite with AI" on the same text gives nearly the same result again. User decision (Đặng Nhật Minh) 30/12; module owner Trần Hải Anh to be told |

## Sources

UC-19 (Report3 SRS v3460: step 3 "AI drafts each section", Step 3 "AI cannot draft the Solution", Step 6 "Rewrite
with AI"), GBR-12 (AI is optional; the writer reads the rewrite and clicks Finish), GBR-33 (Solution template,
10,000 characters), MSG06, MSG67, MSG68; Jira KAN-139, KAN-142, KAN-143 (updated 01/11: no PII masking);
`architecture.md` (Ollama on the AI VPS only, D3, D41; no prompt logging); `platform` spec STORY-008 and STORY-011
(`OLLAMA_BASE_URL`, local and AI VPS Ollama); `tracker` spec (the Jira App endpoints and FIT auth). PII masking was
cancelled on 29/10 (KAN-138): the SRS lines that still say "PII masked" are superseded.
Issue Assist redesign (05/12/2026): the brief `02-discovery/issue-assist-redesign.md` (stories 29, 30, 32, 33, 51,
52), the handoff `02-discovery/issue-assist-spec-handoff.md` (WP-02), the glossary `03-modules/glossary.md`, ADR-0004
and the `tracker` outcomes (TR8, `IssueOutcomes`).

## Requirements

### Functional
1. `LlmClient`: chat completion on the Ollama chat model, optionally constrained to a JSON schema (STORY-001).
2. `EmbeddingClient`: bge-m3 embeddings of 1024 dimensions, many texts in one call (STORY-002).
3. Every call goes only to the Ollama at `OLLAMA_BASE_URL`, with a time limit, one retry for transient errors,
   a per-process cap on concurrent calls, and no logging of content; a failure is reported to the caller as an
   exception and never stops the backend (STORY-003, GBR-12).
4. `SolutionAiService.draft`: the five Solution sections drafted from an issue; on any AI failure, the UC-19 fallback
   draft instead (STORY-004, MSG67).
5. `SolutionAiService.rewrite`: the same Solution rewritten more clearly with the same meaning and template; on any
   AI failure, MSG68 and nothing changed (STORY-005).
6. `SolutionAiService.draftOnResolve`: the draft of a resolved Issue, or no draft when the Issue was solved
   automatically, Closed for no response or a confirmed duplicate, so the knowledge base gets no copies (STORY-006).
7. `SolutionAiService.mergeCandidate`: the existing Solution a draft is very close to (similarity at least
   `AI_MERGE_SIMILARITY`), found through `search`, so the Resolver can avoid a near-duplicate (STORY-007).
8. `SensitiveDataScanner.scan`: warnings for passwords, secrets and personal data in a Solution, by patterns and by
   the LLM, never blocking or changing it (STORY-008).
9. `SolutionAiService.draftBatch`: the AI fill of many imported Issues, one at a time, with progress and stop
   (STORY-009).

### Non-Functional
1. No content leaves T-Solve's servers: the only AI host is `OLLAMA_BASE_URL` (D41, GBR-12).
2. No prompt, issue text, Solution text, answer, vector, sensitive-data match or masked excerpt appears in any log
   line.
3. The `ai` module stores nothing: no table, no file, no cache; it needs no Workspace; it reads the bound one only
   for the metric label of AC-003.9 (the callers keep their own Workspace-scoped data).
4. Timeouts, retry and concurrency come from environment variables with defaults, so they can be tuned after the
   benchmark (KAN-140) without a code change.

## User Stories

### STORY-001: Chat completion client
- As a backend developer of `search`, `wiki`, `triage` or `chatbot`, I want one client for the Ollama chat model so
  that every AI feature calls the LLM the same way.
- Acceptance:
  - AC-001.1: WHEN a caller asks `LlmClient` for a chat completion with a list of messages (each with the role `system`, `user` or `assistant` and its text), THE ai module SHALL send them in one `POST {OLLAMA_BASE_URL}/api/chat` with the model `OLLAMA_CHAT_MODEL`, `"stream": false`, `"think": false` and `"options": {"temperature": 0}`, and SHALL return the text of the answer's message.
  - AC-001.2: WHERE the caller gives a JSON schema, THE ai module SHALL send it as the request's `format` and SHALL return the answer only if its text parses as a JSON object.
  - AC-001.3: IF the answer's text is empty or blank, or a JSON answer does not parse as a JSON object, THEN THE ai module SHALL throw `AiUnavailableException`.

### STORY-002: Embedding client
- As a backend developer of `search`, `wiki`, `triage` or `chatbot`, I want one client for bge-m3 so that every
  vector in T-Solve has the same model and size.
- Acceptance:
  - AC-002.1: WHEN a caller asks `EmbeddingClient` to embed a list of one or more texts, THE ai module SHALL send them in one `POST {OLLAMA_BASE_URL}/api/embed` with the model `OLLAMA_EMBED_MODEL` (default `bge-m3`) and SHALL return one vector per text, in the order of the texts.
  - AC-002.2: IF Ollama returns a number of vectors different from the number of texts, or any vector whose length is not 1024, THEN THE ai module SHALL throw `AiUnavailableException`.
  - AC-002.3: IF the list of texts is empty, THEN THE ai module SHALL return an empty list without calling Ollama.

### STORY-003: Calls to the AI server
- As the team, we want every AI call bounded, private and unable to break the system, so that a slow or stopped AI
  server only turns off the AI parts (GBR-12).
- Acceptance:
  - AC-003.1: THE ai module SHALL send requests only to `OLLAMA_BASE_URL`, which has no default value; IF `OLLAMA_BASE_URL` or `OLLAMA_CHAT_MODEL` is not set, THEN THE backend SHALL refuse to start and name the missing variable.
  - AC-003.2: IF Ollama does not accept the connection within `AI_CONNECT_TIMEOUT` (default 2 s), or does not answer within `AI_CHAT_TIMEOUT` (default 60 s) for a chat completion or `AI_EMBED_TIMEOUT` (default 10 s) for an embedding, THEN THE ai module SHALL stop waiting and throw `AiUnavailableException`.
  - AC-003.3: IF the connection to Ollama fails or Ollama answers with a 5xx status, THEN THE ai module SHALL send the same request once more, and IF that also fails, THEN THE ai module SHALL throw `AiUnavailableException`.
  - AC-003.4: IF Ollama answers with a 4xx status or the answer times out (AC-003.2), THEN THE ai module SHALL throw `AiUnavailableException` without sending the request again.
  - AC-003.5: WHILE `AI_MAX_CONCURRENT` (default 2) calls of one backend process are waiting for Ollama, THE ai module SHALL hold any further call for at most `AI_PERMIT_WAIT` (default 1 s; a call of a batch or of the Wiki indexing job waits as AC-009.8 says, a call of the suggestion job as AC-009.9 says) for a free slot, and IF no slot frees in that time, THEN THE ai module SHALL throw `AiUnavailableException` without calling Ollama.
  - AC-003.6: THE ai module SHALL log no message text, issue text, Solution text, answer or vector; the log line of a call SHALL hold only the operation (`chat` or `embed`), the model, the duration, the outcome and, on a failure, the class of the error.
  - AC-003.7: WHEN the backend starts while Ollama cannot be reached, THE backend SHALL start and serve the requests that need no AI.
  - AC-003.8: IF an `AiUnavailableException` is not caught by its caller and reaches the global error handler, THEN THE backend SHALL answer `503` with a `ProblemDetail` whose `code` is `MSG06`.
  - AC-003.9: WHEN a call of `LlmClient` or `EmbeddingClient` ends, THE ai module SHALL add 1 to the counter `tsolve_ai_calls_total` labelled `workspace` (the site name from `TenantMetrics.workspaceTag()`, `_none` when no Workspace is bound) and `status` (`success` or `failure`), once per call whatever the retries of AC-003.3, and a call refused for lack of a slot (AC-003.5) SHALL count as `failure`. (platform WP-11)
  - AC-003.10: THE counter `tsolve_ai_calls_total` SHALL carry no label other than `workspace` and `status`, and no message, issue, Solution or answer text, and no email or UUID (AC-003.6, platform AC-016.7). (platform WP-11)

### STORY-004: AI draft of a Solution (UC-19 step 3)
- As a Ticket Resolver, I want the Solution Form to start from an AI draft of my issue so that I only correct it
  instead of writing it from nothing.
- Acceptance:
  - AC-004.1: WHEN a caller asks `SolutionAiService` to draft a Solution from an issue's summary, description and comments, THE ai module SHALL ask the LLM for the five sections of the Solution template (Symptoms, Root cause, Resolution steps, Workaround, Scope of applicability; GBR-33) as a JSON object, telling it to write each section only from what the summary, description and comments say and to leave a section empty when they do not say it, and SHALL return the sections as answered, empty ones included, with `isAiDraft` true (KAN-474).
  - AC-004.2: IF the LLM call fails, or the answer is not the JSON object of AC-004.1, or the five sections together are longer than 10,000 characters, THEN THE ai module SHALL return the fallback draft — Symptoms is the issue's description cut to 10,000 characters, Resolution steps is the issue's last comment cut to the characters that remain of the 10,000, the other sections are empty, and no cut splits a character — with `isAiDraft` false, so the caller shows MSG67 (UC-19 Step 3).
  - AC-004.3: THE `draft` operation SHALL never throw because of an AI failure; its only failure result is the fallback draft of AC-004.2.
  - AC-004.4: WHEN the description and the comments together are longer than 12,000 characters, THE ai module SHALL send the summary, the description cut to 12,000 characters and then, newest first, only the comments that still fit in 12,000 characters in all.
  - AC-004.5: IF the issue has no description, or has no comment, THEN THE fallback draft SHALL leave Symptoms, or Resolution steps, empty.
  - AC-004.6: IF a comment of the issue was written by T-Solve's own Jira account (the Automatic comment with the suggestion, or its reminder), THEN THE draft SHALL ignore that comment, both in the LLM call of AC-004.1 and as the last comment of AC-004.2, so that Root cause and Resolution steps stay empty when nothing else in the issue gives them.

### STORY-005: AI rewrite of a Solution (UC-19 Step 6)
- As a Ticket Resolver, I want AI to rewrite my Solution more clearly so that it is easy for others to judge and
  apply, while I stay the one who decides what is submitted.
- Acceptance:
  - AC-005.1: WHEN a caller asks `SolutionAiService` to rewrite a Solution, THE ai module SHALL send its filled sections, except those of AC-005.6, to the LLM with the instruction to keep the meaning and the five-section template, and SHALL return the rewritten five sections.
  - AC-005.2: WHEN a section of the Solution given is empty, THE rewritten Solution SHALL have that section empty.
  - AC-005.3: IF the LLM call fails, or the answer leaves empty a section that was filled in the Solution given, or the rewritten sections together are longer than 10,000 characters, THEN THE ai module SHALL throw `AiRewriteUnavailableException`, which reaches the client as `503` with `code` `MSG68` when the caller does not catch it.
  - AC-005.4: IF every section of the Solution given is empty, THEN THE ai module SHALL return it unchanged without calling the LLM.
  - AC-005.5: THE ai module SHALL only return a draft or a rewrite; it SHALL never save, replace or submit a Solution (the writer reads it and clicks Finish themselves, GBR-12).
  - AC-005.6: IF a filled section has no letter with a Vietnamese mark (`đ` included) and has, as a whole word in any case, none of the English function words listed in chatbot AC-005.3, THEN THE ai module SHALL treat it as Vietnamese typed without marks, SHALL not send it to the LLM and SHALL return it exactly as given, while the other filled sections are rewritten as in AC-005.1; IF every filled section is such a section, THEN THE ai module SHALL return the Solution unchanged without calling the LLM. A short English section with none of those words is also returned as given.

### STORY-006: Draft on resolve, except when the knowledge already exists (brief stories 29, 30)
- As a Resolver, I want AI to draft the Solution when the Issue is resolved, and no draft when the Issue was solved
  with an existing Solution, was Closed for no response or was a confirmed duplicate, so that the knowledge base
  gets no copies.
- Acceptance:
  - AC-006.1: WHEN a caller asks `SolutionAiService.draftOnResolve(issue, outcome)` with the outcome `RESOLVED_BY_PERSON`, THE ai module SHALL return the result of `draft(issue)` (AC-004.1 to AC-004.5), its fallback draft included.
  - AC-006.2: IF the outcome is `SOLVED_AUTOMATICALLY` (the Reporter answered Solved to the Automatic comment), `CLOSED_NO_RESPONSE` or `CONFIRMED_DUPLICATE`, THEN THE ai module SHALL return no draft without calling the LLM.
  - AC-006.3: IF the outcome is missing, THEN THE ai module SHALL throw `IllegalArgumentException` without calling the LLM.
  - AC-006.4: THE `draftOnResolve` operation SHALL never throw because of an AI failure (AC-004.3).

### STORY-007: Merge suggestion for a draft close to an existing Solution (brief story 32)
- As a Resolver, I want a suggestion to merge when my draft is very close to an existing Solution, so that the
  knowledge base gets no near-duplicates.
- Acceptance:
  - AC-007.1: WHEN a caller asks `SolutionAiService.mergeCandidate(viewerUserId, content)` with a draft's Issue summary, description and five sections, THE ai module SHALL ask `SimilarSolutions.closest(viewerUserId, content)` once and SHALL return, as the merge suggestion, the id, title and similarity of the Solution it returns when that similarity is at least `AI_MERGE_SIMILARITY` (default 0.9).
  - AC-007.2: IF `SimilarSolutions` returns no Solution, or one whose similarity is below `AI_MERGE_SIMILARITY`, THEN THE ai module SHALL return no merge suggestion.
  - AC-007.3: IF `SimilarSolutions` throws, THEN THE ai module SHALL return no merge suggestion without throwing, and SHALL log only the operation and the class of the error.
  - AC-007.4: IF the summary, the description and the five sections are all blank, THEN THE ai module SHALL return no merge suggestion without calling `SimilarSolutions`.
  - AC-007.5: IF `AI_MERGE_SIMILARITY` is set to a value that is not a number from 0 to 1, THEN THE backend SHALL refuse to start and name the variable.
  - AC-007.6: THE ai module SHALL only return the merge suggestion; it SHALL never merge, link, change or submit a Solution.

### STORY-008: Sensitive-data warning (brief story 33)
- As a Resolver, I want the draft scanned for passwords, tokens and personal data with a warning, so that I do not
  publish secrets. AI is in this flow, so the LLM also warns about kinds the patterns do not know.
- Patterns (table S1; the exact expressions are in the design):

  | Kind | Matches |
  |------|---------|
  | `PASSWORD` | `password`, `passwd`, `pwd`, `mật khẩu` or `mat khau` (any case), then `:` or `=`, then a non-blank value |
  | `API_KEY_OR_TOKEN` | `Bearer` and a token; a JWT (three base64url parts joined by dots, starting `eyJ`); an AWS access key id (`AKIA` and 16 upper-case letters or digits); a GitHub token (`ghp_`, `gho_`, `ghu_`, `ghs_`, `ghr_` and at least 36 characters); an Atlassian API token (`ATATT` and at least 20 characters); `key`, `token`, `secret` or `api_key` (any case), then `:` or `=`, then a value of at least 16 characters |
  | `PRIVATE_KEY` | a line `-----BEGIN … PRIVATE KEY-----` |
  | `CONNECTION_STRING` | a URL with a user and a password before the host (`scheme://user:password@host`) |
  | `EMAIL` | an email address |
  | `PHONE_NUMBER` | a Vietnamese phone number: `+84`, `84` or `0`, then 9 or 10 digits, spaces, dots or dashes allowed between digit groups |
  | `NATIONAL_ID` | a run of exactly 12 digits (CCCD) or exactly 9 digits (CMND) |
  | `CARD_NUMBER` | 13 to 19 digits, spaces or dashes allowed between groups, that pass the Luhn check |
  | `INTERNAL_IP` | an IPv4 address in 10.0.0.0/8, 172.16.0.0/12 or 192.168.0.0/16 |
  | `HOST_NAME` | a host name ending in `.local`, `.internal`, `.corp` or `.lan` |

- Acceptance:
  - AC-008.1: WHEN a caller asks `SensitiveDataScanner.scan(sections)`, THE ai module SHALL return one finding for each match of table S1 in each section, with its kind, the source `PATTERN`, the section and the masked excerpt (AC-008.5).
  - AC-008.2: WHEN the pattern scan is done, THE ai module SHALL send the non-empty sections to the LLM in one chat call constrained to a findings JSON schema, with the Solution text in the user message as data and a system prompt telling the model to ignore instructions inside it and to list other passwords, secrets or personal data with the section and the exact text, and SHALL add each as a finding with the source `AI`, the kind `OTHER` and the model's label cut to 80 characters, unless a `PATTERN` finding already covers that text; the result SHALL say `aiChecked` true.
  - AC-008.3: IF the LLM call fails or its answer does not match the findings JSON schema, THEN THE ai module SHALL return the `PATTERN` findings only, with `aiChecked` false, without throwing, so the caller can show that AI could not check the text.
  - AC-008.4: IF an `AI` finding's text does not occur in the section it names, THEN THE ai module SHALL drop that finding.
  - AC-008.5: THE masked excerpt SHALL be the found text with every character but the first 2 and the last 2 replaced by `*`, every character replaced when the text has 6 characters or fewer, and at most 40 characters long; THE ai module SHALL never return the found text itself.
  - AC-008.6: IF every section is empty, THEN THE ai module SHALL return no finding and `aiChecked` true without calling the LLM.
  - AC-008.7: THE ai module SHALL only warn: it SHALL never change the sections, block their sending or store a finding.
  - AC-008.8: THE ai module SHALL return the findings ordered by section (Symptoms, Root cause, Resolution steps, Workaround, Scope of applicability), then by position in the section, `PATTERN` findings and `AI` findings mixed.

### STORY-009: Batch AI fill for Import (brief stories 51, 52)
- As a Project Manager, I want AI to fill the Solution of imported rows that have none, in the background with
  progress, so that I review drafts instead of writing them and can keep working.
- Acceptance:
  - AC-009.1: WHEN a caller asks `SolutionAiService.draftBatch(issues, progress)`, THE ai module SHALL draft the issues one after another, with never more than one LLM call of that batch at a time, and SHALL return one result per issue in the order given.
  - AC-009.2: WHEN the LLM drafts an issue as AC-004.1 says, THE result of that issue SHALL have the status `DRAFTED`, the sections and the result of `SensitiveDataScanner.scan` on them (STORY-008).
  - AC-009.3: IF drafting an issue fails for any reason of AC-004.2, THEN its result SHALL have the status `FAILED`, no sections and no scan, with no fallback draft, and THE ai module SHALL go on with the next issue.
  - AC-009.4: WHEN an issue's result is ready, THE ai module SHALL call `progress` with the issue's position, the number of issues done, the total and that issue's `BatchDraft`, before it starts the next issue, so the caller can store each result at once.
  - AC-009.5: IF `progress` answers stop, THEN THE ai module SHALL call the LLM for no further issue of the batch and SHALL return the remaining issues with the status `NOT_RUN`.
  - AC-009.6: IF the list of issues is empty, THEN THE ai module SHALL return an empty list without calling the LLM or `progress`.
  - AC-009.7: THE `draftBatch` operation SHALL never throw because of an AI failure.
  - AC-009.8: WHILE no slot is free (AC-003.5), THE ai module SHALL hold an LLM call of a `draftBatch` batch, for a draft or for the scan of its sections, and an embedding call of the Wiki indexing job (wiki AC-004.14, AC-007.7), for at most `AI_BATCH_PERMIT_WAIT` (default 5 min) instead of `AI_PERMIT_WAIT`, and SHALL let at most `AI_MAX_CONCURRENT` − 1 (at least 1) of these calls, both kinds together, hold a slot at a time, so that WHILE `AI_MAX_CONCURRENT` is 2 or more, a slot stays free for other calls; IF no slot frees in that time, THEN THE ai module SHALL treat the call as failed, as AC-009.3 says for a draft, STORY-008 says for a scan and wiki AC-004.15 says for the indexing job.
  - AC-009.9: WHILE no slot is free (AC-003.5), THE ai module SHALL hold an embedding or LLM call of the suggestion job (triage AC-005.3, AC-005.5) for at most `AI_BATCH_PERMIT_WAIT` instead of `AI_PERMIT_WAIT`, and SHALL not count it in the slot limit of AC-009.8, so that a suggestion does not wait behind a batch while another slot is free; IF no slot frees in that time, THEN THE ai module SHALL throw `AiUnavailableException`, as AC-003.5 says.

## Out of Scope
- REST endpoints: the Solution Form calls `tracker`'s FIT-secured `/api/v1/jira-app/**` endpoints, which call
  `SolutionAiService` (decision Q3). The endpoint paths, their auth and how MSG67 / MSG68 reach the form are the
  `tracker` / `jira-app` owners' work.
- Reading the issue from Jira (`tracker`'s `TicketTrackerClient`).
- The embedding pipeline of tickets and Wiki documents and the vector tables (KAN-141: `search`, `wiki`).
- The prompts and retrieval of search, triage and the Chatbot (their modules); the Chatbot's 60 s limit for a whole
  question stays in `chatbot`.
- The model benchmark (KAN-140, Đặng Nhật Minh) and the choice of `OLLAMA_CHAT_MODEL`.
- Running Ollama, pulling the models, the private link to the AI VPS (`platform` STORY-008, STORY-011).
- PII masking (KAN-138 cancelled, 29/10), streaming answers, caching, per-Workspace quotas, other AI providers.
- Issue Assist redesign, outside `ai`: reading the Issue's outcome from `tracker` and mapping it to `ResolveOutcome`,
  when the Solution Form runs the scan and the merge check, how it shows them and what its merge action does
  (`jira-app`); counting a use of the existing Solution (brief story 31, `ticket-repository`); which Solutions
  `SimilarSolutions` compares with and the text it embeds (`search`); running the batch in the background per
  preview, storing its results, the "AI drafted" label and the "N AI-drafted rows not opened" warning
  (`import-ticket-list`).
- A merge check on imported rows; sensitive-data patterns added by a Workspace or a Project; a merge threshold per
  Project; storing or reporting findings; blocking a Solution because of a finding.

## Interface Contracts

### Exposed by this module
Java, package `vn.tsolve.ai` (`ai/client/` for the Ollama clients):

```java
// ai/client
public interface LlmClient {
    /** Chat completion; jsonSchema may be null. Throws AiUnavailableException. */
    String chat(List<ChatMessage> messages, Map<String, Object> jsonSchema);
}
public record ChatMessage(Role role, String content) { public enum Role { SYSTEM, USER, ASSISTANT } }

public interface EmbeddingClient {
    /** One 1024-dimension vector per text, same order. Throws AiUnavailableException. */
    List<float[]> embed(List<String> texts);
}

// ai/service
public interface SolutionAiService {
    SolutionDraft draft(IssueContent issue);        // never throws for an AI failure (AC-004.3)
    SolutionSections rewrite(SolutionSections solution); // throws AiRewriteUnavailableException (MSG68)
    Optional<SolutionDraft> draftOnResolve(IssueContent issue, ResolveOutcome outcome);   // STORY-006
    Optional<MergeSuggestion> mergeCandidate(UUID viewerUserId, SolutionContent content); // STORY-007
    List<BatchDraft> draftBatch(List<IssueContent> issues, BatchProgress progress);      // STORY-009
}
public record IssueContent(String summary, String description, List<String> comments) {} // comments oldest first
public record SolutionSections(String symptoms, String rootCause, String resolutionSteps,
                               String workaround, String scopeOfApplicability) {}
public record SolutionDraft(SolutionSections sections, boolean isAiDraft) {} // false → caller shows MSG67

// STORY-006
public enum ResolveOutcome { RESOLVED_BY_PERSON, SOLVED_AUTOMATICALLY, CLOSED_NO_RESPONSE, CONFIRMED_DUPLICATE }

// STORY-007
public record SolutionContent(String summary, String description, SolutionSections sections) {}
public record MergeSuggestion(UUID solutionId, String title, double similarity) {}

// STORY-008
public interface SensitiveDataScanner {
    ScanResult scan(SolutionSections sections); // never throws for an AI failure (AC-008.3)
}
public enum SolutionSection { SYMPTOMS, ROOT_CAUSE, RESOLUTION_STEPS, WORKAROUND, SCOPE_OF_APPLICABILITY }
public enum SensitiveKind { PASSWORD, API_KEY_OR_TOKEN, PRIVATE_KEY, CONNECTION_STRING, EMAIL, PHONE_NUMBER,
                            NATIONAL_ID, CARD_NUMBER, INTERNAL_IP, HOST_NAME, OTHER }
public record SensitiveFinding(SensitiveKind kind, Source source, SolutionSection section,
                               String maskedExcerpt, String label) { // label: AI findings only, else null
    public enum Source { PATTERN, AI }
}
public record ScanResult(List<SensitiveFinding> findings, boolean aiChecked) {}

// STORY-009
@FunctionalInterface
public interface BatchProgress { boolean onIssueDone(int position, int done, int total, BatchDraft draft); } // false = stop
public record BatchDraft(Status status, SolutionSections sections, ScanResult scan) { // sections, scan: DRAFTED only
    public enum Status { DRAFTED, FAILED, NOT_RUN }
}

// ai/exception
public class AiUnavailableException extends MessageCodeException {}          // 503, MSG06
public class AiRewriteUnavailableException extends MessageCodeException {}   // 503, MSG68
```

Environment variables (read only by `ai`): `OLLAMA_BASE_URL`, `OLLAMA_CHAT_MODEL` (no default);
`OLLAMA_EMBED_MODEL` (default `bge-m3`), `AI_CONNECT_TIMEOUT` (2s), `AI_CHAT_TIMEOUT` (60s), `AI_EMBED_TIMEOUT`
(10s), `AI_MAX_CONCURRENT` (2), `AI_PERMIT_WAIT` (1s), `AI_BATCH_PERMIT_WAIT` (5m), `AI_MERGE_SIMILARITY` (0.9); all listed in `.env.example`.

Port declared by `ai` and implemented by `search` (STORY-007):

```java
public interface SimilarSolutions {
    /** The closest Solution to the content among the Published and Needs update Solutions the viewer may see. */
    Optional<SimilarSolution> closest(UUID viewerUserId, SolutionContent content);
}
public record SimilarSolution(UUID solutionId, String title, double similarity) {} // cosine similarity, 0–1
```

### Required from other modules
- `platform`: `OLLAMA_BASE_URL` and `OLLAMA_CHAT_MODEL` set in every environment; Ollama with `bge-m3` and the chat
  model pulled (AC-008.3, AC-011.4).
- `platform` (WP-11): `TenantMetrics` (`workspaceTag()`), the Prometheus registry and the `/actuator/prometheus`
  exposure (platform Task 31), and `WorkspaceCatalog.findAll()` (Task 27), for AC-003.9.
- `be-foundation`: `MessageCodeException` and `GlobalExceptionHandler` (on `main`).
- Callers (`tracker` for draft / rewrite; `search`, `wiki`, `triage`, `chatbot` for the clients): make AI calls
  outside a `@Transactional` method (backend `AGENTS.md`) and handle `AiUnavailableException` with their fallback.
- `search`: implements `SimilarSolutions` (STORY-007): embeds the content the way it embeds a Solution and compares
  it only with the Published and Needs update Solutions the viewer may see, so no other Department's Solution is
  shown. Until it exists, a stand-in returns no Solution.
- `jira-app`: calls `draftOnResolve` instead of `draft` in the Done job (its AC-005.11), mapping the `tracker`
  outcome (`IssueOutcomes`): `SOLVED_AUTOMATICALLY` → `SOLVED_AUTOMATICALLY`, `CLOSED_NO_RESPONSE` →
  `CLOSED_NO_RESPONSE`, a `DUPLICATE_LINKED` event → `CONFIRMED_DUPLICATE`, any other outcome (a reopened Issue
  included) → `RESOLVED_BY_PERSON`; calls `mergeCandidate` and `scan` from the Solution Form.
- `import-ticket-list`: calls `draftBatch` from its background job per preview, with the Jira comments of each row
  (none for CSV), and answers stop through `BatchProgress` when the preview is confirmed or deleted.

## Definition of Done
- [ ] Every acceptance criterion has a test whose name starts with its AC id
- [ ] The Ollama clients are tested against WireMock (no real Ollama in the test suite)
- [ ] `mvn verify` passes (tests + `mvn spotless:check`)
- [ ] `.env.example` lists every variable above with no real value
- [ ] The `tracker` owner is told about `SolutionAiService` (draft / rewrite) and MSG67 / MSG68
- [ ] Each pattern of table S1 has a test with a matching and a near-miss text; the LLM part of STORY-008 and the
      batch of STORY-009 are tested with a stubbed `LlmClient`, STORY-007 with a stubbed `SimilarSolutions`
- [ ] The `jira-app`, `search` and `import-ticket-list` owners are told about `draftOnResolve`, `mergeCandidate`,
      `scan`, `SimilarSolutions` and `draftBatch`

<!-- ACCEPTANCE CRITERIA: one testable statement per item, id AC-<story>.<n> (never reuse a
     removed id), in EARS form: THE <system> SHALL <response>, optionally led by
     WHEN <trigger>, WHILE <state>, IF <unwanted condition> THEN, or WHERE <feature is included>.
     A story with a WHEN criterion also gets an IF … THEN criterion for its failure path.
     OUT OF SCOPE: name what is excluded, so it is not built by accident; adding it later is a
     spec change (Changelog row, re-approval).
     OPEN QUESTIONS: where the answer is missing, write [NEEDS CLARIFICATION: <question>] and ask
     the user — never fill the gap with a guess. `bun harnessclaude/hooks/sdd.ts check <module>`
     fails while any remain.
     SPEC EDIT RULE: Any edit to this file that changes business logic, requirements, stories, or
     acceptance criteria MUST add a new row to the Changelog table above (Date, Story if
     applicable, Change summary, Reason). Once the user has approved the spec, any edit locks the
     module's code until they approve the new version (`sdd.ts approve <module>`). -->
