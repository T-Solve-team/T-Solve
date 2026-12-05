---
module: wiki
feature: wiki-text-cleaning
task: 20
attempt: 1
date: 2026-11-23
iteration: 1
---

# Test report: wiki — Task 20: wiki-text-cleaning (uncommitted, worktree `t-solve-kan387`, branch `feat/KAN-387-wiki-text-cleaning`)

The reviewer ran these commands in the worktree (JBR 21 from IntelliJ, Docker on):

| Command | Result |
|---------|--------|
| `mvn -B -Dapi.version=1.44 -Dtest='vn.tsolve.wiki.**' -Dit.test='vn.tsolve.wiki.**' -Dsurefire.failIfNoSpecifiedTests=false verify` | `Tests run: 416, Failures: 0, Errors: 0, Skipped: 0` (unit), `Tests run: 416, Failures: 0, Errors: 0, Skipped: 0` (IT), `BUILD SUCCESS` |
| `mvn -B spotless:check` | exit 0 |
| `bun harnessclaude/hooks/sdd.ts trace wiki STORY-008 STORY-004 STORY-007` | `44/44 acceptance criteria have a test` |

Task 20 suites: `TextCleanerTest` 2, `TextExtractorTest` 13, `WikiUploadIT` 8, `WikiDocumentTypeMigrationIT` 2, `WikiUploadServiceImplTest` 34. All green.

The reviewer also ran a throwaway probe (scratchpad, not in the repo) against `target/classes` for edge cases: Vietnamese table-of-contents lines, hyphen joins before `đ`, CR handling, and lone surrogates. The results are in the review.

No coverage tool is set up for the backend, so there are no coverage numbers.
