---
module: wiki
feature: wiki-passage-cleaning
task: 21
verdict: pass
attempt: 1
date: 2026-11-23
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 21: Clean passages before embedding (STORY-008)

Reviewed: the uncommitted diff of `TypedChunker`, `PassageSplitter` and `WikiIndexJobHandler`, plus the untracked `MarkdownStripper.java` and `MarkdownStripperTest.java` (worktree `t-solve-kan387`). Contract: AC-008.5 to AC-008.9, the reworded AC-004.14 and AC-007.6, and AC-007.4 to AC-007.8.

## Summary
The work meets the spec. Docling Markdown goes through `TextCleaner.clean` before `TypedChunker.split` (AC-008.5). Tables in every typed unit except `REFERENCE` become `header: cell` lines (AC-008.6).

`MarkdownStripper.project` keeps the source length: every removed character becomes `\0`. So `PassageSplitter.append` picks the cut on the raw unit, takes the text of the passage from the cleaned copy, and then removes the `\0`s. Each passage is at most as long as its raw text, so the 1,500 limit holds. A span or fence that crosses a cut is still removed, which the probe and a test confirm. The surrogate guard still works, since every erased character is ASCII syntax.

Heading names are stripped and the title is not (AC-008.7). `keepForIndex` runs after both paths. It drops bodies with fewer than 10 letters or digits (counted by code point) and drops later copies (case-insensitive, whitespace removed). After that it applies the 200 cap. The chunker and the splitter no longer cap, so the order is drop, then cap (AC-008.8, AC-004.14, AC-007.6).

When no typed passage is left, the job throws `IllegalStateException`, which leads to the existing WARN (id and class name only) and the fallback. When no plain passage is left, nothing is embedded, and the write transaction deletes the old chunks and sets `INDEXED` (AC-008.9). The transactions have not changed. The AI call is made with no transaction open, and the status is checked again with a lock before writing. No document text is logged.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.5 to AC-008.9, AC-004.14 and AC-007.6 are built as written |
| Completeness | pass | Every AC has a test whose name ends with its id |
| Correctness | pass | All tests pass. The probe found only minor edge cases the spec leaves open (below) |
| Integration | pass | Spring wires the new constructors (`TypedChunker(MarkdownStripper)`, `WikiIndexJobHandler(..., TextCleaner, ...)`). The AC-007.4 REFERENCE behaviour is unchanged. The changes to earlier tests follow the new spec, for example `keepsTheWholeDocumentAsOneUnit_AC_007_4` now expects `#` removed, as AC-008.7 says |

| AC | Test, and is it strong enough |
|----|------------------------------|
| AC-008.5 | `cleansMarkdownBeforeRecognizingFaqQuestions_AC_008_5`: `Q​:` is recognised only after cleaning; it also covers the contents line, the hyphen join and NFC. Strong |
| AC-008.6 | `linearizesTableRowsInPlaceForEveryOtherTypedUnit_AC_008_6`: runs for all 8 typed types except REFERENCE; covers the separator drop, an escaped pipe and Markdown in a cell. Strong |
| AC-008.7 | Two `MarkdownStripperTest` cases (every inline and block form, including the `_` inside a word, escapes, entities and fences with code kept), `stripsSyntaxEvenWhenAnInlineSpanOrFenceCrossesACut_AC_008_7`, the multi-line comment case, and `stripsTypedHeadingNamesAndBodyButKeepsDocumentTitle_AC_008_7`. Strong |
| AC-008.8 | `dropsTypedBodiesByUnicodeLengthAndCaseIndependentWhitespaceIgnoringEquality_AC_008_8`: 9 vs 10 letters or digits, Arabic-Indic digits, Unicode case and EM SPACE. Strong |
| AC-008.9 | `fallsBackWhenMarkdownPassagesAllDropAndWarnsWithIdAndCause_AC_008_9` (checks the WARN content and that no text is logged) and `WikiIndexIT.removesPriorChunksAndMarksIndexedWhenThePlainBodyHasOnlyNoise_AC_008_9` (real DB: chunks deleted, INDEXED, no embedding call). Strong |
| AC-004.14 | `capsPlainPassagesAfterDroppingDuplicatesAndKeepsLiteralMarkdown_AC_004_14`: 202 duplicates and 200 distinct passages give 200, so the drop runs before the cap. Strong |
| AC-007.6 | `capsTypedPassagesAfterDroppingDuplicatesAndNoise_AC_007_6` and `producesCandidatesBeyondTwoHundredBeforeTheIndexCap_AC_007_6`. Strong |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-008 STORY-004 STORY-007` gives `44/44 acceptance criteria have a test`. AC-008.5 to AC-008.9, AC-004.14 and AC-007.6 are each covered by the test files listed above.

## Issues
No critical or important issues.

1. **Minor, correctness edge.** `backend/src/main/java/vn/tsolve/wiki/service/MarkdownStripper.java:151-154`. `paired(...)` compiles with `DOTALL`, so a `*x*` or `_x_` span can reach across a blank line into the next paragraph. For example, `a*b` in one paragraph and `c*d` in a later one lose both `*`, which CommonMark would not do. Within one paragraph the probe gives `2*3 = 6\nand 4*5` becoming `23 = 6\nand 45`, which matches CommonMark. Suggested fix: limit the span to one paragraph, for example `((?:(?!\n\h*\n).)+?)` in place of `(.+?)`.
2. **Minor, spec silent.** `MarkdownStripper.java:15`. A link whose text holds brackets, such as `[a [b] c](url)`, is left as it is. `CODEX_REPORT.md` notes this too. Docling rarely writes this. Fix it only if it shows up in real documents.
3. **Minor, spec ambiguity.** `MarkdownStripper.java:97-101`. Entities inside a code span or a fence are not decoded: `` `&amp;` `` stays `&amp;`. AC-008.7 lists entities without an exception for code, and also says the code is kept. Recorded under Assumptions.
4. **Minor, leftover code.** `backend/src/main/java/vn/tsolve/wiki/service/PassageSplitter.java:21-23`. `split(String)` without a prefix is called only by `PassageSplitterTest`. The new `.limit(MAX_PASSAGES)` exists only to keep `keepsOnlyTheFirstTwoHundredPassages_AC_004_14` passing, while the real 200 cap now lives in `keepForIndex`. Suggested fix: move that test to `keepForIndex` and remove the overload (AGENTS.md: no code kept only for tests). It does not block.
5. **Minor, spec observation.** AC-008.5 applies AC-008.2 to Markdown, so runs of spaces are collapsed. This flattens nested-list indentation and any code that is indented and not fenced. An indented code line such as `    # step` would become ` # step`, which `TypedChunker` then reads as an ATX heading. Docling writes fenced code, so the risk is low. If a real document hits this, the fix belongs in the spec: do not collapse leading spaces in Markdown.

## Assumptions made
- AC-008.8 "whitespace ignored" is read as removing all whitespace, so `Hello World 123` equals `helloworld123`. The comparison uses only the text after the prefix, so equal bodies under different headings count as repeats. This matches the spec's wording.
- AC-008.7: the `SETEXT` underline lines (`===`, `---` under a line of text) are also removed in whole-document units. The spec does not list them, but this matches the rule for heading `#` marks, so it is accepted.
- Entities inside code are not decoded (Issue 3). The reviewer chose to keep the code as written.
- A cut that falls inside a link can leave a short tail passage, which AC-008.8 then drops (probe: `here`). This is accepted as the cost of cutting on the raw text, which is what keeps the 1,500 limit.

## Test Report
See `task-21-wiki-passage-cleaning-test-report.md`: wiki unit and IT `Tests run: 416, Failures: 0, Errors: 0, Skipped: 0` twice, `BUILD SUCCESS`; `spotless:check` exit 0; trace 44/44.

## Re-review (2026-11-23, after Codex's fixes; verdict still pass, attempt 1)

Scope: findings 1, 2, 4 and 5 above. Finding 3 (entities inside code) was left as it is on purpose, because CommonMark also keeps entities in code as they are. AC-008.2 now keeps the indentation at the start of a line; it was re-approved. The code is still uncommitted.

| Finding | Fix | Checked |
|---------|-----|---------|
| 1 (emphasis across paragraphs) | `MarkdownStripper.java:154`: span `((?:(?!\n\h*\n).)+?)` | Closed. Probe: `**a\n\nb**` is now kept, and `**bold\nline**` is still stripped. `doesNotPairEmphasisAcrossParagraphs_AC_008_7` covers a blank line, a line of only spaces, and a single line break. BUG-364 |
| 2 (nested brackets in a link) | `MarkdownStripper.java:15`: one nested level, `(?:[^\[\]\n]|\[[^\[\]\n]*\])*`. The two alternatives cannot overlap, so the regex cannot backtrack badly | Closed for one level, as Codex claims. Probe: two levels (`[a [b [c]] d](u)`) are still left as they are, which is acceptable. `stripsLinkWithNestedBracketsInText_AC_008_7` covers a link, an image and a URL with parentheses. BUG-365 |
| 4 (test-only `split(String)`) | The overload is removed. `PassageSplitterTest` now goes through `split(type, title, content)`, and `keepsOnlyTheFirstTwoHundredPassages_AC_004_14` caps 201 candidates through `keepForIndex` | Closed. The cap lives only in `keepForIndex` |
| 5 (indented code becomes a heading) | Spec AC-008.2 reworded; `TextCleaner` keeps the indentation at the start of a line | Closed for spaces. `keepsIndentedCodeOutOfHeadingPaths_BUG_366_AC_008_5` runs the full job: `    # step` stays in the body and is not added to the heading path. Probe: a nested list keeps its 4-space level in a RUNBOOK unit, and the list-item cut still works because `LIST_ITEM` allows `^\h*`. No regression in FAQ, POLICY or heading detection: those patterns never matched an indented line, before or after this change |

### Remaining findings
- **R1, minor (spec, residual of finding 5).** AC-008.2 turns a tab into one space before the indentation rule applies. So `\t# step` becomes ` # step`, and `\t # step` becomes `  # step`, which `TypedChunker` reads as an ATX heading (probe: the heading path becomes `> step`). `TextCleanerTest.java:22` even asserts this output. In CommonMark, a tab at the start of a line counts as 4 columns, which makes the line indented code. Docling writes spaces, so the risk is low. Fix, if it shows up: a spec change ("a tab at the start of a line becomes four spaces"), then the code.
- **R2, minor (convention).** `MarkdownStripperTest.java:41` and `:49` carry BUG-364 and BUG-365 only in `@DisplayName`. The method names do not include `_BUG_364` / `_BUG_365`, which step 4 of `docs/bug-log.md` asks for and which most backend tests do. Fix: rename to `…_AC_008_7_BUG_364` and `…_AC_008_7_BUG_365`.

Bug-log rows BUG-363 to BUG-366: the ids come next in order (the last id before them was BUG-362). Every column is filled, Status is `Fixed` with the test named, and the Found-by format matches earlier rows. The only gap is the method names in R2 and in R1 of Task 20.

### Re-run
- `mvn -B -Dapi.version=1.44 -Dtest='vn.tsolve.wiki.**' -Dit.test='vn.tsolve.wiki.**' -Dsurefire.failIfNoSpecifiedTests=false verify` gives `Tests run: 423, Failures: 0, Errors: 0, Skipped: 0` twice (unit and IT), then `BUILD SUCCESS`
- `mvn -B -q spotless:check` exits with 0
- `bun harnessclaude/hooks/sdd.ts trace wiki STORY-008 STORY-004 STORY-007` gives `44/44`; `trace wiki` gives `131/131`
- I did not repeat Codex's full `mvn verify` (3240 unit, 968 IT). Only the wiki subset above was run.
