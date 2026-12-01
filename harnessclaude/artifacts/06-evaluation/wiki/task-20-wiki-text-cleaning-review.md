---
module: wiki
feature: wiki-text-cleaning
task: 20
verdict: pass
attempt: 1
date: 2026-11-23
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 20: Clean extracted text (STORY-008)

Reviewed: the uncommitted `git diff` plus the untracked `TextCleaner.java` and `TextCleanerTest.java` in worktree `t-solve-kan387` (branch `feat/KAN-387-wiki-text-cleaning`). Contract: spec STORY-008, AC-008.1 to AC-008.4 and AC-008.10. `CODEX_REPORT.md` was treated as a claim only. Every claim below was checked against the code, the tests the reviewer ran, and a probe.

## Summary
The work meets the spec. `TextCleaner.clean` applies every rule of AC-008.2 and AC-008.3. CR is turned into LF before control characters are removed, so a CR is not lost. `TextExtractor` cleans PDF page edges only when the file has at least 3 pages, using a threshold of ceil(pages/2), which is "at least half". DOCX text comes from the body only, through `appendBodyElementText`, without the header and footer text POI adds for section-break paragraphs or for the document. All readers use one `text` value from the extractor: the excerpt, the word count, the UNREADABLE check, the classifier (`file.text()`), the stored content and search. No document text is logged. No changeset was added, which matches AC-008.10.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.1 to AC-008.4 and AC-008.10 are built as written (see the table below) |
| Completeness | pass | Every AC has a test whose name ends with its id |
| Correctness | pass | 416 unit and 416 IT pass; spotless is clean; the probe found no bug against the spec |
| Integration | pass | The `TextExtractor(TextCleaner)` constructor is wired by Spring, and every test constructor was updated. No caller outside wiki |

| AC | Implementation | Test, and is it strong enough |
|----|----------------|------------------------------|
| AC-008.1 | `TextExtractor.extract` returns `cleaner.clean(...)` for PDF and DOCX; `WikiUploadServiceImpl:283` uses that text everywhere | `WikiUploadIT.usesCleanedTextForPreviewAndPublishedContent_AC_008_1`: checks the excerpt, wordCount, READY, stored content, word_count and keyword search. It does not check what the classifier receives or the UNREADABLE result for text that is only invisible characters (minor, see 1) |
| AC-008.2 | `TextCleaner:10-31` | `normalizesUnicodeInvisiblesAndWhitespace_AC_008_2`: covers NFC (decomposed ế), NUL, C0, DEL, NEL, ZW*, WJ, BOM, SHY, tab, NBSP, CRLF, lone CR, trailing spaces and 3+ breaks. Strong |
| AC-008.3 | `TextCleaner:14-16` | `joinsOnlyHyphenatedWordsAndRemovesContentsLeaders_AC_008_3`: covers the `.`, `…` and `·` forms, the 3-dot negative, the upper-case negative and the Vietnamese join. Strong |
| AC-008.4 | `TextExtractor.pdfText` / `PdfPage`, DOCX body loop | Three tests: a 5-page PDF (repeated header and footer with varying digits and case, every page-number form, and rare edge and interior repeats kept), a 2-page PDF where nothing is removed, and a DOCX with default and section headers and footers. Strong |
| AC-008.10 | No changeset | `WikiDocumentTypeMigrationIT.retainsExistingTextPassagesAndIndexStatusWhenMigrationsRun_AC_008_10` re-applies the migrations and compares the rows. Enough for a negative criterion |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-008 STORY-004 STORY-007` gives `44/44 acceptance criteria have a test`. AC-008.1 is covered by WikiUploadIT; AC-008.2 and AC-008.3 by TextCleanerTest; AC-008.4 by TextExtractorTest; AC-008.10 by WikiDocumentTypeMigrationIT.

## Issues
No critical or important issues.

1. **Minor, test gap.** `backend/src/test/java/vn/tsolve/wiki/WikiUploadIT.java:189`. The AC-008.1 test does not prove that the classifier gets the cleaned text, or that a file whose text is only zero-width characters becomes `UNREADABLE`. The code is correct because one variable feeds every reader. Suggested fix: in `WikiUploadServiceImplTest`, add a DOCX that holds only `​`, expect UNREADABLE, and verify `classifier.classify(any(), eq(cleaned))`.
2. **Minor, design ceiling (already marked `ponytail:`).** `backend/src/main/java/vn/tsolve/wiki/service/TextExtractor.java:88-96`. A PDF of 3 or more pages is read once per page, and each `getText` call walks the whole page tree, so the work grows with pages squared. Skipping a page is cheap. This adds to the existing "no page cap" ceiling. No action is needed now.

## Assumptions made
- AC-008.3: spaces between the leader run and the number are allowed, and the number must end the line. The code does this. This means a price-list line such as `Total .... 500` is removed, as the spec words it.
- AC-008.4: an edge line of one page may match the top or the bottom edge of the other pages. The spec says "a line among the first two or last two", so either edge counts.
- Lone surrogates (category Cs) are not removed. The spec does not list them, and Java's UTF-8 encoder turns them into `?`, so they cannot break PostgreSQL.

## Test Report
See `task-20-wiki-text-cleaning-test-report.md`: wiki unit and IT `Tests run: 416, Failures: 0, Errors: 0, Skipped: 0` twice, `BUILD SUCCESS`; `spotless:check` exit 0; trace 44/44.

## Re-review (2026-11-23, after Codex's fixes; verdict still pass, attempt 1)

Scope: findings 1 and 2 above. Spec change since the first review: AC-008.2 now reads "collapse each run of spaces into one, except the spaces that indent the start of a line". It was re-approved, and a Changelog row was added. The code is still uncommitted.

| Finding | Fix | Checked |
|---------|-----|---------|
| 1 (AC-008.1 test gap) | `WikiUploadServiceImplTest.treatsZeroWidthOnlyDocxAsUnreadable_AC_008_1` and `passesCleanedDocxTextToClassifier_AC_008_1` (a spy on the classifier, verified with `eq("Wiki guide\n")`) | Closed. Both halves of the gap are now proven |
| 2 (PDF read once per page) | `TextExtractor.java:81-105`: one `getText` call with `setPageEnd("\f")`, split on `\f`; a `writeString` override drops any `\f` that comes from glyph text | Closed. `writeString(String)` is the method PDFBox's `writeString(String, List)` delegates to, so every glyph form feed passes through it. `TextExtractorTest.preservesPhysicalPageEdgesWhenTextContainsFormFeed_AC_008_4` puts `<7E> -> U+000C` into a ToUnicode CMap. It first shows that a plain stripper really emits `1\f9`, then that the extractor gives `19` and keeps the page edges, including a page with no text. My probe of a 5-page PDF with two pages that have **no content stream** also kept the page alignment |
| AC-008.2 (re-approved wording) | `TextCleaner.java:12-13`: `(?<=[^ \n]) {2,}` collapses only runs that follow text, and `(?<! ) ++(?=\n|\z)` strips trailing spaces, including on lines that hold only spaces | Correct. Tab and NBSP are still replaced first, as the spec orders. `keepsLineIndentationWhenCollapsingSpaces_AC_008_2` covers indentation, a run between words, trailing spaces and a line of only spaces |

Bug log: BUG-363 is logged for finding 2 (Low, Fixed, test listed). Its test passes before and after the fix, because a performance bug cannot be shown with an assertion. It tests the risk the fix brings instead (a glyph form feed must not split a page), which is a reasonable choice. See R1 for the test name.

### Remaining findings
- **R1, minor (convention).** `backend/src/test/java/vn/tsolve/wiki/service/TextExtractorTest.java:75` and `TextCleanerTest.java:20`. These tests carry BUG-363 and BUG-366 only in `@DisplayName`. The method names end with the AC id only. Step 4 of `docs/bug-log.md` asks for the bug id in the test name (`keepsFirstImport_BUG_004`), which is how 238 other backend tests do it, and how `keepsIndentedCodeOutOfHeadingPaths_BUG_366_AC_008_5` already does it. Some backend tests use `@DisplayName("… (BUG-…)")`, so this does not block. Fix: rename to `…_AC_008_4_BUG_363` and `…_AC_008_2_BUG_366`.

### Re-run
- `mvn -B -Dapi.version=1.44 -Dtest='vn.tsolve.wiki.**' -Dit.test='vn.tsolve.wiki.**' -Dsurefire.failIfNoSpecifiedTests=false verify` gives `Tests run: 423, Failures: 0, Errors: 0, Skipped: 0` twice (unit and IT), then `BUILD SUCCESS`
- `mvn -B -q spotless:check` exits with 0
- `bun harnessclaude/hooks/sdd.ts trace wiki STORY-008 STORY-004 STORY-007` gives `44/44`; `trace wiki` gives `131/131`
- I did not repeat Codex's full `mvn verify` (3240 unit, 968 IT). Only the wiki subset above was run.
