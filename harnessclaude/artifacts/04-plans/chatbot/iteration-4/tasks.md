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
