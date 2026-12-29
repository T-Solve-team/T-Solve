---
module: chatbot
date: 2026-11-25
iteration: 4
---

# Tasks: chatbot — iteration 4

Spec: `artifacts/03-modules/chatbot/spec.md` · Design: `artifacts/04-plans/chatbot/design.md`, section "RAG measurement (change of 2026-11-25…)"

Both tasks are one Jira issue KAN-463, one branch `feat/KAN-463-chatbot-rag-eval`
from an up-to-date `main`, one commit per task. Paths: `…/` is `backend/src/main/java/vn/tsolve/chatbot/` (tests:
`backend/src/test/java/vn/tsolve/chatbot/`).

---

## Task 27: Store the sources of each answer

**Story:** STORY-014
**Feature:** answer-sources
**Description:**
- search: `RetrievedSolution.ticketId` and the `nearest` query select `t.public_id` (search AC-010.2, reworded 25/11).
- `ChatbotSource` kind and id; `AnswerSource`; `ChatbotAnswer.sources` (JSON); fill it in `answer` as the design says.
- Changeset `056-chatbot-answer-sources.sql` and its line in `db.changelog-master.xml`.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/056-chatbot-answer-sources.sql`,
  `…/answer/entity/AnswerSource.java`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`,
  `backend/src/main/java/vn/tsolve/search/retrieval/dto/RetrievedSolution.java`,
  `backend/src/main/java/vn/tsolve/search/retrieval/repository/SolutionRetrievalRepository.java`,
  `backend/src/main/java/vn/tsolve/search/retrieval/service/impl/SolutionRetrievalImpl.java`,
  `…/answer/entity/ChatbotAnswer.java`, `…/answer/service/impl/ChatbotSource.java`,
  `…/answer/service/impl/ChatbotAnswerServiceImpl.java`
- Test: `backend/src/test/java/vn/tsolve/search/retrieval/service/impl/SolutionRetrievalImplTest.java`
  (`returnsTicketIdForServerSideOnly_AC_010_2`), `…/answer/service/impl/ChatbotAnswerServiceImplTest.java`
  (`storesKeptSourcesWithCitedFlag_AC_014_1`, `storesKeptSourcesForUncitedNoSource_AC_014_1`,
  `storesJiraAppSources_AC_014_1`, `storesEmptySourcesWithoutSearch_AC_014_2`, `responseHasNoSources_AC_014_3`,
  `failedAskStoresNoSources_AC_014_5`), `…/ChatbotSchemaIT.java` (`sourcesDefaultsToEmptyArray_AC_014_4`,
  `rollbackDropsSources_AC_014_4`)
**Covers:** AC-014.1 – AC-014.5, search AC-010.2
**Dependencies:** —
**Estimated size:** small

---

## Task 28: Offline retrieval evaluation

**Story:** STORY-015
**Feature:** rag-eval-runner
**Description:**
- Move the source merge into `ChatbotRetrieval.rank` and call it from `ask`, `askForProject` and the runner.
- `GoldFile`, `RagEvalReport` (pure), `RagEvalRunner` (`@Profile("rag-eval")`), `application-rag-eval.yml`.
- `backend/rag-eval/gold.example.jsonl`.
**Files:**
- Create: `…/answer/service/ChatbotRetrieval.java`, `…/eval/GoldFile.java`, `…/eval/RagEvalReport.java`,
  `…/eval/RagEvalRunner.java`, `backend/src/main/resources/application-rag-eval.yml`,
  `backend/rag-eval/gold.example.jsonl`
- Modify: `…/answer/service/impl/ChatbotAnswerServiceImpl.java`, `…/answer/service/impl/ChatbotSource.java`
- Modify (off switches for the `rag-eval` run, AC-015.7; see decisions.md): `identity/dev/DevAccountSeeder.java`,
  `identity/mock/MockUserListSeeder.java`, `platform/registry/RegistryDataSourceConfig.java`,
  `search/embedding/service/impl/EmbeddingCatchUpJob.java`, `ticket/service/impl/PreviewCleanupJob.java`
- Test: `…/eval/GoldFileTest.java` (`parsesLinesAndGroups_AC_015_2`, `rejectsInvalidLineByNumberOnly_AC_015_5`,
  `rejectsEmptyFile_AC_015_5`, `exampleFileIsValid_AC_015_8`), `…/eval/RagEvalReportTest.java`
  (`reportsRankSimilarityAndTop_AC_015_3`, `scoresRecallWithinKeptSources_AC_015_4`,
  `scoresMrrAndNoSourceRate_AC_015_4`, `scoresEachGroupValue_AC_015_4`), `…/eval/RagEvalRunnerTest.java`
  (`retrievesAsFirstWebQuestion_AC_015_1`, `failsBeforeAiForUnknownUser_AC_015_5`,
  `embeddingFailureWritesNoReport_AC_015_6`, `callsNoChatModelAndStoresNothing_AC_015_7`); the existing AC-005.2
  tests of `ChatbotAnswerServiceImplTest` still pass through `ChatbotRetrieval`
**Covers:** AC-015.1 – AC-015.8
**Dependencies:** Task 27 (ticket ids)
**Estimated size:** medium

---

## Task 29: Cited Solutions with null Symptoms or Scope (KAN-474)

**Story:** STORY-001
**Feature:** nullable-cited-sections
**Description:** AC-001.11, `CitedSolution` (2026-11-27): symptoms and scopeOfApplicability may be null; the LLM source
text and the web citation leave a null section out.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/chatbot/answer/service/impl/ChatbotSource.java`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/chatbot/components/TicketSolution.tsx` (if needed)
- Test: `ChatbotSourceTest`, `TicketSolution` test
**Dependencies:** search Task 27
**Estimated size:** small

---

## Task 30: Off-topic follow-ups, duplicate tickets and NO_ANSWER (KAN-492)

**Story:** STORY-001, STORY-005, STORY-009
**Feature:** answer-quality-kan-492
**Jira:** KAN-492 · branch `fix/KAN-492-chatbot-answer-quality` · BUG-420 to BUG-424
**Description:** Spec changelog 2026-12-01. AC-009.2: the classifier prompt counts questions about the chatbot itself
as `OFF_TOPIC` and decides from the new message. AC-005.3, AC-005.5: the model replies `NO_ANSWER` when the sources
do not answer, which is `NO_SOURCE` with no reminder call (and after the reminder, even with markers); every word in
the question's language. AC-005.2: fetch 3 × the limit of tickets and skip a ticket repeating a kept Solution.
AC-001.7: drop spaces before a marker.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/chatbot/answer/service/ChatbotRetrieval.java`,
  `…/service/impl/AnswerPrompt.java`, `…/service/impl/ChatbotAnswerServiceImpl.java`, `…/service/impl/ClassifierPrompt.java`,
  `frontend/src/features/chatbot/components/ChatAnswer.tsx`
- Test: `ChatbotRetrievalTest` (new), `AnswerPromptTest`, `ChatbotAnswerServiceImplTest`, `ClassifierPromptTest`,
  `KnowledgeChatbotPage.test.tsx`
**Covers:** AC-001.7, AC-005.2, AC-005.3, AC-005.5, AC-009.2
**Dependencies:** none
**Estimated size:** small

---

## Task 31: Solutions in Needs update in the Chatbot (KAN-504)

**Story:** STORY-019 (with search STORY-010)
**Feature:** needs-update-citations
**Jira:** KAN-504 · branch `feat/KAN-504-chatbot-needs-update-citations`
**Description:**
- search AC-010.2, AC-010.3 (changed 07/12): the `nearest` query keeps `t.status IN ('PUBLISHED', 'NEEDS_UPDATE')` and
  selects `t.status`; `RetrievedSolution` gains `status` (`PUBLISHED` | `NEEDS_UPDATE`). `nearestInProjectDepartment`
  is unchanged (Published only). The Solution scope filter of AC-010.3 (not `PROJECT`) waits for ticket-repository
  STORY-011: the `ticket` table has no Solution scope column yet. No ticket is in Needs update until ticket-repository
  STORY-012 lands; the code path is ready and tested before then.
- chatbot AC-019.1–019.5: `CitedSolution` gains `status`; `ChatbotSource.of(RetrievedSolution)` copies it,
  `ChatbotSource.of(RetrievedTicketSolution)` (the `askForProject` path) sets `PUBLISHED`; the prompt text is unchanged
  (no status mark); the status is stored in `chat_message.citations` as at the time of the answer, and a stored
  citation without `status` is read back as `PUBLISHED`.
- Contract: `CitedSolution.status` required, enum `PUBLISHED` | `NEEDS_UPDATE`; regenerate the client.
- Web app AC-019.6: `TicketSolution` shows a "Needs update" tag on the "[n] Solution from a ticket" line and the line
  "This Solution may be outdated or wrong" above the sections when `status` is `NEEDS_UPDATE`; neither for `PUBLISHED`.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/search/retrieval/dto/RetrievedSolution.java`,
  `backend/src/main/java/vn/tsolve/search/retrieval/repository/SolutionRetrievalRepository.java`,
  `backend/src/main/java/vn/tsolve/search/retrieval/service/impl/SolutionRetrievalImpl.java`,
  `backend/src/main/java/vn/tsolve/chatbot/answer/dto/CitedSolution.java`,
  `backend/src/main/java/vn/tsolve/chatbot/answer/service/impl/ChatbotSource.java`,
  `frontend/openapi/tsolve-api.yaml`, `frontend/src/shared/api/generated/**` (generated only),
  `frontend/src/features/chatbot/components/TicketSolution.tsx`, chatbot mock handlers if they build a citation
- Modify (constructor arguments only): tests and callers that build `RetrievedSolution` or `CitedSolution`
- Test: `SolutionRetrievalRepositoryIT` (AC-010.2, AC-010.3: a `NEEDS_UPDATE` ticket is returned with its status, a
  Draft one is not; `nearestInProjectDepartment` still Published only), `ChatbotSourceTest` / `CitationsTest`
  (AC-019.1, AC-019.2, AC-019.5), `ChatbotConversationStoreIT` (AC-019.3, AC-019.4), `TicketSolution.test.tsx` (AC-019.6)
**Covers:** search AC-010.2, AC-010.3 (status part); chatbot AC-019.1–AC-019.6
**Dependencies:** none to build; data in Needs update needs ticket-repository STORY-012
**Estimated size:** small

---

## Task 32: Issue access and the created issue on the backend (KAN-242)

**Story:** STORY-017
**Feature:** issue-access-api
**Jira:** KAN-242 · branch `feat/KAN-242-chatbot-create-issue`
**Description:**
- AC-017.1, AC-017.2: `GET /api/v1/chatbot/issue-access` (`getChatbotIssueAccess`) answers 200 `ChatbotIssueAccess`
  `{ jiraAccountMatched }`: true when the signed-in user's Account has a `jira_account_links` row (the rule of
  AC-010.7 / AC-011.4, reuse the existing lookup in `chatbot/issue`); 401 MSG07 without a session; any role; no AI,
  no Jira, nothing stored.
- AC-017.3, AC-017.4: `getChatbotConversation` adds `jiraIssue` (`ChatbotJiraIssue`: key and URL built as in AC-011.3)
  to a turn whose `chatbot_answer.jira_issue_key` is set; none otherwise and never on `askChatbot`; when
  `JiraServiceAccount.current()` is empty the conversation still answers, with no `jiraIssue`.
- Contract: the endpoint, `ChatbotIssueAccess`, `ChatbotAnswer.jiraIssue` (optional) in `tsolve-api.yaml`; regenerate
  the client; the chatbot MSW handler answers `getChatbotIssueAccess` with `jiraAccountMatched` true (AC-004.9).
**Files:** the `chatbot/issue` and `chatbot/conversation` controller, service and DTO files that the change needs
(reuse the existing ones, a new class only for the new endpoint's response), `frontend/openapi/tsolve-api.yaml`,
`frontend/src/shared/api/generated/**` (generated), `frontend/src/features/chatbot/mocks/handlers.ts`; tests below.
**Test:** controller test for the endpoint (AC-017.1, AC-017.2), service test for the match (AC-017.1), conversation
service test or IT for `jiraIssue` (AC-017.3, AC-017.4).
**Covers:** AC-017.1–AC-017.4, AC-004.9
**Dependencies:** none (KAN-241 draft and create are on main)
**Estimated size:** small

---

## Task 33: Create issue button and inline Jira issue form in the web app (KAN-242)

**Story:** STORY-016
**Feature:** create-issue-ui
**Jira:** KAN-242 · branch `feat/KAN-242-chatbot-create-issue`
**Description:** AC-016.1–016.13. Layout chosen by the user 08/12 (design variant C,
`harnessclaude/artifacts/assets/chatbot/create-issue-variants.html`, open `#C`): the form opens as an inline card directly
under its answer in the thread, no modal or drawer; one form open at a time. `getChatbotIssueAccess` once per page;
"Create issue" (primary) under `NO_SOURCE`, "Create issue anyway" (MSG145) under `ANSWERED`, none under `GREETING`,
`OFF_TOPIC`, `INJECTION`; MSG_NEW_CHATBOT_1 as one line when not matched; draft on click (button loading), the card
with MSG144, Summary, Description, Department select; validation MSG01/MSG02; "Create in Jira" disabled without a
Department; on 201/200 the card closes and the `issueKey` link (new tab) replaces the button; MSG148/149/157 in the
card, field errors under fields, MSG06 toast otherwise; 409 MSG146 closes the card and switches every answer to
MSG_NEW_CHATBOT_1; Cancel closes without sending; a reopened answer with `jiraIssue` shows the link; plain text only.
**Files:** `frontend/src/features/chatbot/**` (components, hooks, mocks, tests), messages catalog if MSG145/146/
MSG_NEW_CHATBOT_1 are missing.
**Test:** component and page tests named with the AC ids (AC-016.1–016.13).
**Covers:** AC-016.1–AC-016.13
**Dependencies:** Task 32 (contract)
**Estimated size:** medium

---

## Task 34: Publish the Knowledge gap signal for a NO_SOURCE answer (KAN-550)

**Story:** STORY-018
**Feature:** knowledge-gap-signal
**Jira:** KAN-550 · branch `feat/KAN-550-chatbot-knowledge-gap-signal`
**Description:** AC-018.1–018.6, design "Knowledge gap signal (change of 2026-12-11)". `ChatbotAnswerServiceImpl`
publishes one `ChatbotKnowledgeGapEvent` in the transaction that stores a `NO_SOURCE` row, on the web and the Jira
App paths; none for any other outcome, a failed ask or a rating. `departmentIds` holds Department `public_id`s
(decision 11/12). A listener failure after commit leaves the answer and the response unchanged; the question and
the vector are never logged. No schema, contract or frontend change.
**Files:** `backend/src/main/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImpl.java`, the
identity/project service interface the Department lookup needs (an existing one first), their tests, one chatbot IT.
**Test:** unit tests `_AC_018_1` … `_AC_018_6` in `ChatbotAnswerServiceImplTest`; one IT ask → `NO_SOURCE` →
`knowledge_gap_signal` stored, and a failing listener (AC-018.5).
**Covers:** AC-018.1–AC-018.6
**Dependencies:** none (`knowledge-gap` `ChatbotGapListener` is on main)
**Estimated size:** small

---

## Task 35: Chatbot similarity threshold 0.65 (KAN-377)

**Story:** STORY-005
**Feature:** min-similarity-065
**Jira:** KAN-377 · branch `feat/KAN-377-chatbot-tune-rag-retrieval`
**Description:** AC-005.1 (2026-12-23), design "Retrieval threshold (change of 2026-12-23)".
**Files:** `…/answer/service/impl/ChatbotAnswerServiceImpl.java`, `…/eval/RagEvalRunner.java`, `.env.example`,
`infra/staging.env.example`
**Test:** `ChatbotAnswerServiceImplTest` (the default of the setting), `RagEvalRunnerTest` (the default in the report).
**Covers:** AC-005.1
**Dependencies:** none
**Estimated size:** small

---

## Task 36: Search every Wiki document type (BUG-607, KAN-621)

**Story:** STORY-005, STORY-009
**Feature:** search-every-wiki-type
**Jira:** KAN-621 · branch `fix/KAN-621-chatbot-search-every-wiki-type`
**Description:** fix AC-005.2 and AC-009.2; no criterion changes. The classifier no longer returns `wikiTypes`, and the
Wiki search has no type filter, so a weak passage of a guessed type cannot hide a more similar one of another type.
**Files:** `…/answer/service/impl/ClassifierPrompt.java`, `QuestionClassifier.java`, `ChatbotAnswerServiceImpl.java`
**Test:** `ChatbotAnswerServiceImplTest` (`searchesEveryWikiType_AC_005_2_BUG_607`), `ClassifierPromptTest`,
`QuestionClassifierTest`.
**Covers:** AC-005.2, AC-009.2
**Dependencies:** none
**Estimated size:** small

---

## Task 37: Drop sources far below the best one (BUG-614, KAN-629)

**Story:** STORY-005, STORY-015
**Feature:** source-similarity-margin
**Jira:** KAN-629 · branch `fix/KAN-629-chatbot-source-margin`
**Description:** AC-005.2 (2026-12-25), design "Similarity margin (change of 2026-12-25)". The report of
`RagEvalRunner` stays as it is (AC-015.1, AC-015.4).
**Files:** `…/answer/service/ChatbotRetrieval.java`, `…/eval/RagEvalRunner.java`
**Test:** `ChatbotRetrievalTest` (`…_AC_005_2_BUG_614`: far below dropped, exactly 0.10 below kept, only weak sources
kept), `RagEvalRunnerTest` (a source far below the best keeps its rank and similarity, AC-015.1).
**Covers:** AC-005.2, AC-015.1, AC-015.4
**Dependencies:** none
**Estimated size:** small

## Task 38: Unanswered questions name no Department (KAN-676)

**Story:** STORY-018
**Feature:** gap-without-department
**Acceptance criteria:** AC-018.3
**Description:** A knowledge gap from the Chatbot always goes to "No Department", so only Knowledge Managers see it: the
asker's Department does not tell what the question is about. Gaps from Jira Issues do not change.
**Files:**
- Modify: `chatbot/answer/service/impl/ChatbotAnswerServiceImpl.java`, `chatbot/answer/event/ChatbotKnowledgeGapEvent.java`
- Test: `ChatbotAnswerServiceImplTest.java`, `ChatbotKnowledgeGapIT.java`
**Dependencies:** none
**Estimated size:** small

---

## Task 39: Remove a step its source does not state (BUG-616, KAN-708)

**Story:** STORY-005
**Feature:** unsupported-step-removal
**Jira:** KAN-708 · branch `fix/KAN-708-chatbot-drop-unsupported-steps`
**Description:** AC-005.12, design "Steps and sources that do not fit (change of 2026-12-29)".
**Files:** `…/answer/service/impl/StepSources.java`, `…/answer/service/impl/ChatbotAnswerServiceImpl.java`
**Test:** `ChatbotAnswerServiceImplTest` (`…_AC_005_12_BUG_616`: unsupported step removed, only step unsupported,
wrong number corrected, English step from a Vietnamese source kept, paraphrase kept)
**Covers:** AC-005.12
**Dependencies:** none
**Estimated size:** small

## Task 40: Answer only from sources about the thing asked (BUG-641, KAN-708)

**Story:** STORY-005
**Feature:** sources-about-question
**Jira:** KAN-708 · branch `fix/KAN-708-chatbot-drop-unsupported-steps`
**Description:** AC-005.13, same design section.
**Files:** `…/answer/service/impl/AnswerPrompt.java`, `…/answer/service/impl/ChatbotAnswerServiceImpl.java`
**Test:** `AnswerPromptTest`, `ChatbotAnswerServiceImplTest` (`…_AC_005_13_BUG_641`: the cases of the design table).
The three questions of the criterion and the golden set run on the real model.
**Covers:** AC-005.13
**Dependencies:** Task 39
**Estimated size:** small
