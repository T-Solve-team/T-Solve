# Wiki: clean text before indexing — decisions

Date: 2026-11-23. Feeds STORY-008 of `wiki/spec.md`. No Jira issue yet.

## Decided by the user

| # | Question | Choice |
|---|---|---|
| U1 | Is a cleaning step needed before indexing? | Yes: today only `\0` is removed (BUG-293); Markdown syntax, page headers and footers, table-of-contents lines and invisible characters reach the passages |
| U2 | Write it into the spec first? | Yes (23/11) |

## Decided by Claude (user rule: pick the best option and log it)

| # | Question | Options | Choice | Why |
|---|---|---|---|---|
| C1 | New story or more criteria in STORY-007 | (a) STORY-007 (b) new STORY-008 | (b) | Cleaning also covers the `OTHER` path and the stored text of STORY-004; one story gives one feature key (`wiki-text-cleaning`) |
| C2 | Clean the stored `content` too, or only the passages | (a) passages only (b) at extraction, so every reader gets clean text | (b) | Keyword search, the excerpt, the word count, the type classifier and the Suggestion prompt read `content`; one cleaner at one place |
| C3 | When to remove Markdown | (a) before chunking (b) after chunking, per passage | (b) | The chunker needs headings, fences, tables and list markers to cut units; cleaning after cutting only shortens a passage, so the 1,500 limit still holds |
| C4 | Page headers, footers and page numbers | (a) all paths (b) PDFBox text only; DOCX body without headers and footers | (b) | docling's Markdown export already leaves out page headers and footers; DOCX has no pages, POI adds headers and footers once, so leave them out |
| C5 | Header/footer rule | Lines among the first two and last two non-blank lines of a page, equal after digits → placeholder and case-folding, on at least half of the pages, PDF of at least 3 pages; plus page-number-only lines there | Heuristic | Common PDF layout; the 3-page and half-of-pages bounds avoid dropping a real first line of a short file. `ponytail:` ceiling: misses headers that vary by more than digits |
| C6 | Unwrap PDF line breaks inside a paragraph | (a) yes (b) no | (b) | Risky on lists and tables; embeddings tolerate single line breaks. Only a word split by a hyphen at a line end is joined |
| C7 | Legacy Vietnamese encodings (TCVN3, VNI) | (a) detect and convert (b) out of scope | (b) | Detection is unreliable; such files are rare in new company documents |
| C8 | Tables in types other than `REFERENCE` | (a) keep pipes (b) one row per line as `header: cell` pairs | (b) | Same reading as `REFERENCE` rows; pipes and `---|---` are noise to the embedding |
| C9 | List markers | keep / remove | Keep | They carry "this is a list of steps"; the splitter cuts between items |
| C10 | Which HTML to remove | all tags / comments and `<br>` | Comments and `<br>` | docling emits `<!-- image -->` and `<br>` in cells; other tags may be real text of a technical document |
| C11 | Minimum passage size | none / 10 letters or digits / 20 characters | Fewer than 10 letters or digits after the prefix → drop | Drops page numbers, lone pipes and leftover marks; a short FAQ answer still has its question |
| C12 | Duplicate passages in one document | keep / drop later copies | Drop later copies (equal ignoring case and whitespace) | Repeated disclaimers and boilerplate take slots of the 200 cap |
| C13 | Order of drop and cap | cap then drop / drop then cap | Drop, then keep the first 200 | The cap should count real passages |
| C14 | Nothing left after cleaning | docling path: fall back to the plain splitter (as AC-007.8); plain path: `INDEXED` with no passage | As stated | Matches "an AI failure does not fail an upload"; keyword search still finds the document |
| C15 | Existing documents | re-clean now / when re-indexed | When indexed again | No re-index sweep exists yet; existing passages stay valid |
