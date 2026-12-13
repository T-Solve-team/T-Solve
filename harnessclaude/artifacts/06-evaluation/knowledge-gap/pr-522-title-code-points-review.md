---
module: knowledge-gap
feature: pr-522-title-code-points (BUG-446, KAN-552)
task: 0
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: knowledge-gap — PR #522, rename title counted in code points (BUG-446)

## Summary
APPROVE. The rename title is now counted in Unicode code points in the service, the entity and the web modal. The
spec's "characters" (AC-007.1, AC-007.2) and `GapTitle` (AC-002.3) already mean code points, and the Postgres
`VARCHAR(120)` column counts code points too. The diff is small. No blocking findings; three informational notes.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-007.1 stores a 120-code-point trimmed title (emoji included). AC-007.2 answers 400 MSG01 for blank and 400 MSG02 with `max_length` 120 for 121 code points. Both are checked after strip. |
| Completeness | pass | All three layers changed: service `validateRenameRequest`, entity `KnowledgeGapTopic.rename`, web modal. Bug-log row BUG-446 matches the 14-column header (row 47) and names the test. |
| Correctness | pass | The new BUG-446 web test fails with `RenameKnowledgeGapModal.tsx` reverted to `origin/main` (1 failed, 8 passed) and passes with the fix (9/9). The worktree was restored and is clean. The backend unit and IT results come from the card (4441 unit, 34 KnowledgeGap IT, all pass). |
| Integration | pass | The API answer is unchanged. See "Contract" below. |

## Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-007.1 store trimmed title, 1 to 120 characters | PASS | `KnowledgeGapCommandServiceImpl.java:180` (`strip` then `codePointCount`); `KnowledgeGapTopic.java:106`; tests `acceptsA120CharacterTitleOutsideTheBmp_AC_007_1_BUG_446`, `entityRenameCountsUnicodeCodePointsOutsideTheBmp_...` |
| 2 | AC-007.2 blank gives MSG01 | PASS | `@NotBlank` is kept and `validateRenameRequest` has its own blank guard (`:174`); `KnowledgeGapRenameTest:206,217` |
| 3 | AC-007.2 over 120 gives MSG02, `max_length` 120, nothing stored | PASS | `:180-186`; `KnowledgeGapRenameTest:232` (ASCII 121, plain and padded), `refuses121CharactersOutsideTheBmp_AC_007_2_BUG_446` |
| 4 | AC-002.3 title in characters (`GapTitle`) | PASS | Unchanged. Rename now counts the same way. |

## Checks the card asked for
- **ASCII over-long title, MSG02:** `@Size(max = 120)` on the record is gone, so the over-long ASCII title now reaches
  the service, which throws `FieldMessageCodeException(400, MSG02, {field_name: title, max_length: 120}, "title")`.
  `KnowledgeGapRenameTest:232` covers 121 `a` and 121 `b` with padding. The IT run on the card, 34 tests, covers the
  HTTP path. I could not run Maven here (`mvn` is not on PATH) and did not re-run it, as the card said.
- **Contract:** `@Schema(maxLength = 120)` replaces `@Size`, so springdoc still emits `maxLength: 120`. The checked-in
  `frontend/openapi/tsolve-api.yaml:7388-7394` (`required: [title]`, `maxLength: 120`) is not in the diff. I did not
  regenerate it. CI and the `generate:api` no-diff gate should confirm it.
- **MSG01 for blank:** unchanged, because `@NotBlank` remains.
- **DB:** `076-knowledge-gap.sql:7` is `VARCHAR(120)`. Postgres counts characters (code points), so a 120-emoji title
  fits. The old UTF-16 check refused titles the column would have accepted.
- **Web trim and counter:** the rule validates `value.trim()` as the submit does (`:51`), and the backend strips. The
  counter uses `strategy: countCodePoints` (`[...text].length`), so the counter and the rule agree. The test checks
  121/120 and 120/120 with emoji.
- **Tests fail without the fix:** web verified by running it (above). Backend tests use `"🚀".repeat(120)`,
  which is 240 UTF-16 units, so the old `length()` check would reject it. That is a reasoned check, not a run.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-007`: 4/4 acceptance criteria have a test (AC-007.1 to
AC-007.4, all marked covered).

## Issues
CRITICAL: none.

Informational:
1. `KnowledgeGapControllerTest.java:805-830` (Low): the ASCII-121 controller test now stubs the service to throw
   MSG02. It no longer proves that the controller or validation layer produces MSG02, so this test now only proves
   the handler maps the exception. The real rule is covered by `KnowledgeGapRenameTest:232` and the ITs. Fix
   (optional): say so in the test name, or add one IT for 121 ASCII over HTTP if none exists.
2. `RenameKnowledgeGapModal.tsx:23` (Low): JS `trim()` also strips U+FEFF, while Java `strip()` does not. A title
   wrapped in BOM characters could pass the web rule and be 121 code points to the backend, which would answer 400
   MSG02 and the modal already shows that. The effect is very unlikely and harmless. No change needed.
3. `RenameKnowledgeGapModal.tsx:15-28` (Info): the local `maxCodePoints` rule duplicates the `rules.maxLength`
   helper. If another form needs the same rule, move it to the shared rules file. Not needed for this fix.

## Test Report
- Run by me: `npx vitest run .../RenameKnowledgeGapModal.test.tsx`. With the fix, 9 passed. With the component
  reverted to `origin/main`, 1 failed (the BUG-446 test) and 8 passed.
- From the card, not re-run: backend unit 4441, `KnowledgeGap*IT` 34, frontend 2315, all pass.
- Not run: Maven, because `mvn` is not on PATH. No code or test file was changed (`git status` clean).
