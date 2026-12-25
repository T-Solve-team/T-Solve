# Decisions: AI fill on the Import Preview (STORY-018, STORY-019, WP-03, KAN-502)

Date: 07/12/2026. Source: brief `02-discovery/issue-assist-redesign.md` stories 51–55 and the "AI drafts" decision;
`ai` STORY-008 and STORY-009 (WP-02, branch `docs/KAN-501-ai-issue-assist-spec`).

The brief does not settle the points below. Each was given a default so the spec is complete and `sdd.ts check`
passes, but **the PO decides**: every row is marked "PO to decide" and is listed in the pull request. Changing one
changes only the criteria named.

| # | Question | Options | Default written in the spec | Why | Criteria | Status |
|---|----------|---------|-----------------------------|-----|----------|--------|
| A1 | How does AI fill start? | (a) the Project Manager clicks "AI fill" · (b) it starts by itself when the preview is created | (a) | One LLM call per row on one GPU (P40, qwen2.5:14b): a 5,000-row CSV would hold the AI server for hours without anyone asking. (b) matches "rows that have none" more literally | AC-018.1, AC-019.1, Out of Scope | PO to decide |
| A2 | How many rows per run? | 100 · all Needs Solution rows · a value per Workspace | 100 (the Jira pull cap, `ticket-repository` AC-001.1); click again for the next 100 | Bounds the GPU time of one click; a Jira preview never has more | AC-018.1, Out of Scope | PO to decide |
| A3 | Which rows? | Needs Solution only · also Valid rows (overwrite the Project Manager's Solution) | Needs Solution rows that are not Drafting and not already AI drafted; a row marked "AI could not draft" is tried again | Never overwrite what a person wrote; a retry costs one click | AC-018.1, AC-018.7 | PO to decide |
| A4 | A draft without Root cause or Resolution steps (`ai` AC-004.1 leaves unknown sections empty)? | Keep the partial draft, row stays Needs Solution · discard it as failed | Keep it; the row stays Needs Solution until the Project Manager completes it | The draft still saves writing; a row is Valid only with the required sections (D1) | AC-018.5 | PO to decide |
| A5 | When does a drafted row appear? | As soon as it is drafted · when the whole run ends | As soon as it is drafted. **Contract request to the `ai` owner:** `BatchProgress.onIssueDone` also receives that issue's `BatchDraft`; until then import calls `draftBatch` one row at a time | Story 52 asks for progress the Project Manager can act on while it runs | AC-018.5, Required from other modules | PO + `ai` owner (Trần Hải Anh) to agree |
| A6 | How does the screen follow progress? | Refresh every 5 s · Server-Sent Events (as `notification` N5) | Refresh every 5 s while `RUNNING` | Few users and short runs; no new stream endpoint | AC-019.2 | PO to decide |
| A7 | Sensitive-data findings of `ai` STORY-008? | Show on the row and in the popup, warn only · block Confirm until opened | Show them (kind, section, masked excerpt); never block | `ai` AC-008.7 says the scan only warns | AC-018.5, AC-019.5, AC-019.6 | PO to decide |
| A8 | Does the Published Ticket keep an "AI drafted" mark? | No · yes, shown on Solution Detail | No: the Confirm is the Project Manager's approval (story 54) | The brief asks for the label on the preview only | AC-018.15, Out of Scope | PO to decide |
| A9 | "N AI-drafted rows not opened" before Confirm or Finish? | A confirm dialog · block until all are opened | A confirm dialog (`MSG_NEW_IMPORT_1`); "opened" = the row's popup was opened | Story 53 says "warning" | AC-018.13, AC-019.7 | PO to decide |
| A10 | Does saving a Solution by hand remove the AI mark? | Yes · keep "AI drafted (edited)" | Yes: Apply or Fill solution clears the AI mark and the findings | After a save the text is the Project Manager's | AC-018.12 | PO to decide |

Not decided here: story 55 (an Issue with a Jira security level → Solution scope PROJECT) is already
`ticket-repository` AC-011.2 and AC-011.3; a CSV row gets DEPARTMENT.
