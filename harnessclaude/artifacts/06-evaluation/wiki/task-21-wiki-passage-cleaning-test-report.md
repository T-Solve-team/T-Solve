---
module: wiki
feature: wiki-passage-cleaning
task: 21
attempt: 1
date: 2026-11-23
iteration: 1
---

# Test report: wiki — Task 21: wiki-passage-cleaning (uncommitted, worktree `t-solve-kan387`, branch `feat/KAN-387-wiki-text-cleaning`)

The reviewer ran these commands in the worktree (JBR 21 from IntelliJ, Docker on):

| Command | Result |
|---------|--------|
| `mvn -B -Dapi.version=1.44 -Dtest='vn.tsolve.wiki.**' -Dit.test='vn.tsolve.wiki.**' -Dsurefire.failIfNoSpecifiedTests=false verify` | `Tests run: 416, Failures: 0, Errors: 0, Skipped: 0` (unit), `Tests run: 416, Failures: 0, Errors: 0, Skipped: 0` (IT), `BUILD SUCCESS` |
| `mvn -B spotless:check` | exit 0 |
| `bun harnessclaude/hooks/sdd.ts trace wiki STORY-008 STORY-004 STORY-007` | `44/44 acceptance criteria have a test` |

Task 21 suites: `MarkdownStripperTest` 2, `TypedChunkerTest` 32, `PassageSplitterTest` 5, `WikiIndexJobHandlerTest` 21, `WikiIndexIT` 13. All green.

The reviewer also ran a throwaway probe (scratchpad, not in the repo) against `target/classes` for edge cases: emphasis across lines, nested links, entities in code, table rows in FAQ, POLICY and whole-document types, emoji at a 1,500 cut, a link crossing a cut, and dedupe that ignores whitespace. The results are in the review.

No coverage tool is set up for the backend, so there are no coverage numbers.
