# Landing and sign-up design: "Service manual" (KAN-589)

> The "Service manual" style on the base domain (platform-console spec decision C17). Source: the approved preview in `tsolve-landing/` (Impeccable review, verdict ship). This file covers the landing page (STORY-012) and the sign-up steps (STORY-001, STORY-002) on the bare base domain. The Workspace app and the Console use the same style at working density (KAN-666), recorded in `frontend/guidelines/07-ui-and-styling.md`.

---
name: T-Solve
description: The service manual your team writes by closing tickets.
colors:
  paper: "#ffffff"
  plate: "#f4f6fd"
  ink: "#0e1630"
  ink-2: "#3c4566"
  ink-3: "#5d6585"
  rule: "#c9cfe3"
  rule-soft: "#e4e8f4"
  blue: "#5577ff"
  blue-deep: "#2f4fe0"
  blue-ink: "#1f37b0"
  blue-wash: "#eef1ff"
  caution: "#f2c230"
  caution-wash: "#fff6d6"
  caution-ink: "#5c4300"
  danger: "#c4282d"
  ok: "#1f7a4a"
typography:
  display:
    fontFamily: "Archivo, Arial Narrow, sans-serif"
    fontSize: "clamp(52px, 6.4vw, 92px)"
    fontWeight: 800
    lineHeight: 0.98
    letterSpacing: "-0.015em"
    fontVariation: "'wdth' 68"
  headline:
    fontFamily: "Archivo, Arial Narrow, sans-serif"
    fontSize: "clamp(38px, 4.2vw, 62px)"
    fontWeight: 800
    lineHeight: 0.98
    letterSpacing: "-0.01em"
    fontVariation: "'wdth' 70"
  chapter-numeral:
    fontFamily: "Archivo, Arial Narrow, sans-serif"
    fontSize: "clamp(88px, 10vw, 150px)"
    fontWeight: 900
    lineHeight: 0.8
    fontVariation: "'wdth' 62"
  title:
    fontFamily: "Archivo, Arial Narrow, sans-serif"
    fontSize: "16px"
    fontWeight: 800
    lineHeight: 1
    letterSpacing: "0.04em"
    fontVariation: "'wdth' 80"
  stamp:
    fontFamily: "Archivo, Arial Narrow, sans-serif"
    fontSize: "22px"
    fontWeight: 800
    lineHeight: 1
    letterSpacing: "0.08em"
    fontVariation: "'wdth' 80"
  lead:
    fontFamily: "Inter, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "18px"
    fontWeight: 400
    lineHeight: 1.5
  body:
    fontFamily: "Inter, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "17px"
    fontWeight: 400
    lineHeight: 1.6
    fontFeature: "'cv11', 'ss01'"
  button:
    fontFamily: "Inter, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "16px"
    fontWeight: 600
    lineHeight: 1
  hint:
    fontFamily: "Inter, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.45
  label:
    fontFamily: "Inter, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "12px"
    fontWeight: 700
    lineHeight: 1
    letterSpacing: "0.08em"
  tag:
    fontFamily: "Inter, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "11.5px"
    fontWeight: 700
    lineHeight: 1
    letterSpacing: "0.06em"
rounded:
  none: "0px"
  hairline: "2px"
  sm: "4px"
  tab: "6px"
spacing:
  gutter: "clamp(20px, 4vw, 56px)"
  rail: "64px"
  container: "1360px"
  field-gap: "7px"
  control-gap: "8px"
  sheet-gap: "22px"
  block-gap: "32px"
  chapter-top: "clamp(64px, 8vw, 120px)"
  chapter-bottom: "clamp(48px, 6vw, 96px)"
components:
  button-primary:
    backgroundColor: "{colors.blue-deep}"
    textColor: "{colors.paper}"
    typography: "{typography.button}"
    rounded: "{rounded.sm}"
    padding: "15px 20px"
  button-primary-hover:
    backgroundColor: "{colors.blue-ink}"
    textColor: "{colors.paper}"
  button-primary-sm:
    backgroundColor: "{colors.blue-deep}"
    textColor: "{colors.paper}"
    rounded: "{rounded.sm}"
    padding: "10px 14px"
  button-line:
    backgroundColor: "transparent"
    textColor: "{colors.ink}"
    typography: "{typography.button}"
    rounded: "{rounded.sm}"
    padding: "15px 20px"
  button-line-hover:
    backgroundColor: "{colors.ink}"
    textColor: "{colors.paper}"
  input:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sm}"
    padding: "14px"
  code-cell:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sm}"
    width: "56px"
  field-label:
    textColor: "{colors.ink-2}"
    typography: "{typography.label}"
  box-caution:
    backgroundColor: "{colors.caution-wash}"
    textColor: "{colors.ink-2}"
    rounded: "{rounded.none}"
    padding: "16px 18px"
  box-caution-tag:
    backgroundColor: "{colors.caution}"
    textColor: "{colors.ink}"
    padding: "6px 8px"
  box-note:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink-2}"
    rounded: "{rounded.none}"
    padding: "16px 18px"
  box-note-tag:
    backgroundColor: "{colors.blue-wash}"
    textColor: "{colors.blue-deep}"
    padding: "6px 8px"
  tag:
    textColor: "{colors.blue-deep}"
    typography: "{typography.tag}"
    rounded: "{rounded.hairline}"
    padding: "4px 6px"
  stamp:
    textColor: "{colors.blue-deep}"
    typography: "{typography.stamp}"
    rounded: "{rounded.none}"
    padding: "6px 14px"
  thumb-tab:
    backgroundColor: "{colors.rule-soft}"
    textColor: "{colors.ink-2}"
    rounded: "{rounded.tab}"
    width: "56px"
    height: "76px"
  thumb-tab-hover:
    backgroundColor: "{colors.blue-wash}"
    textColor: "{colors.blue-deep}"
    width: "62px"
  thumb-tab-current:
    backgroundColor: "{colors.blue-deep}"
    textColor: "{colors.paper}"
    width: "64px"
  chip:
    backgroundColor: "{colors.paper}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sm}"
    padding: "7px 10px"
  plate-panel:
    backgroundColor: "{colors.plate}"
    rounded: "{rounded.none}"
    padding: "clamp(16px, 2vw, 28px)"
  closing-band:
    backgroundColor: "{colors.ink}"
    textColor: "{colors.paper}"
---

# Design System: T-Solve

## Overview

**Creative North Star: "The Service Manual"**

Every page is a page of a repair manual that the support team writes for itself. White plate paper, navy ink line drawings with diagonal hatching, numbered callouts, numbered procedures, spec tables, a running header naming the current chapter and thumb-index tabs down the right edge. The product is shown as figures, not screenshots: an isometric exploded drawing takes a Solution apart into its plates, and redrawn product screens carry the demo data openly.

The system is calm and dense in the way a good runbook is dense: strong 1.5px ink rules divide the page, type is either a condensed heavy technical head or plain Inter, and colour is rationed. Navy ink does the structural work; blue marks what you can act on and where you are; caution yellow appears only where the manual warns. Status never rides on colour alone: it is a stamp or a bordered tag carrying a word.

**Key Characteristics:**
- White paper with a cool plate tint for figure panels and side columns; one dark navy band to close.
- Condensed Archivo heads (width 62–85%) over Inter body; uppercase only at label size.
- Line drawings in navy ink with hatched faces, blue leader lines and numbered blue callout discs.
- Numbered procedures, spec tables and CAUTION / NOTE boxes as the content vocabulary.
- Running header with the chapter name; thumb-index tabs on wide screens.
- Rubber-stamp statuses (REVIEWED, APPROVED, CHANGES REQUESTED, REQUEST RECEIVED): bordered, slightly rotated, always a word.

## Colors

Navy ink on white paper, one brand blue in three strengths, and a caution yellow kept for warnings.

### Primary
- **Brand Blue** (`blue`): the brand mark tile, the hero headline's emphasis phrase, procedure step numerals, the current step numeral in the sign-up rail, figure dots and hatching on highlighted plates, the text caret, focus outlines and the input focus halo.
- **Action Blue** (`blue-deep`): every primary button fill, link text, callout number discs and leader lines in figures, the NOTE tag text and border, tag text, stamp ink, and the current thumb tab.
- **Pressed Blue** (`blue-ink`): primary button hover, the current thumb tab's border.
- **Blue Wash** (`blue-wash`): NOTE tag ground, thumb tab hover, tinted faces in drawings, chip hover.

### Secondary
- **Caution Yellow** (`caution`): the CAUTION box tag only.
- **Caution Wash** (`caution-wash`): the CAUTION box ground, the sign-up "Preview" strip, and the CHANGES REQUESTED stamp ground.
- **Caution Ink** (`caution-ink`): text on the caution wash (the Preview strip).

### Neutral
- **Plate Paper** (`paper`): the page, inputs, boxes, drawing faces.
- **Plate Tint** (`plate`): figure panels and the sign-up side column, a cool step off white.
- **Navy Ink** (`ink`): headings, all structural rules and borders, line drawings, the closing band.
- **Ink 2** (`ink-2`): body copy in secondary positions, field labels, nav links, box text.
- **Ink 3** (`ink-3`): hints, captions, table header labels, demo-data markers, inactive steps.
- **Rule** (`rule`): hairline row dividers in procedures, tables and step lists.
- **Rule Soft** (`rule-soft`): idle thumb tabs and the scrollbar track.

### Status
- **Signal Red** (`danger`): error text, invalid field borders and their halo.
- **Field Green** (`ok`): the DONE tag in the sign-up steps and the "site available" check.

### Named Rules
**The Ink Does the Work Rule.** Structure is navy ink: rules, borders, drawings, headings. Blue is reserved for actions, links, callout numbers, leader lines and the reader's current position. If blue is decorating something you cannot act on and that is not a figure callout, it is wrong.

**The Small Blue Rule.** Brand Blue (`blue`) sets text only at 24px and above (hero emphasis, procedure and step numerals) or as a fill or line in a drawing. Text under 24px and every button fill use Action Blue (`blue-deep`), because Brand Blue on white sits near 3.8:1.

**The Caution Is Yellow Rule.** Caution yellow marks warnings and preview disclaimers, nothing else. It is never a highlight, a badge or a background for emphasis.

## Typography

**Display Font:** Archivo variable, width axis 62–125% (with Arial Narrow, sans-serif)
**Body Font:** Inter (with system-ui, -apple-system, Segoe UI, sans-serif), stylistic sets cv11 and ss01

**Character:** A narrow, heavy technical grotesk for chapter heads and figure labels, like the stencilled heads of a repair manual, against a neutral, highly legible Inter for everything the reader actually reads.

### Hierarchy
- **Display** (Archivo 800, width 68%, clamp(52px, 6.4vw, 92px), line-height 0.98): the landing hero headline only. One emphasised phrase may switch to Brand Blue.
- **Headline** (Archivo 800, width 70%, clamp(38px, 4.2vw, 62px), 0.98): chapter headings. Related sizes in use: the closing band headline (width 66%, clamp(48px, 6vw, 96px)), the sign-up page head (width 68%, clamp(44px, 4.6vw, 72px)) and step sheet heads (width 70%, clamp(34px, 3.4vw, 48px)).
- **Chapter Numeral** (Archivo 900, width 62%, clamp(88px, 10vw, 150px), 0.8): the outlined chapter number above each chapter heading, drawn as a 1.5px ink outline with a transparent fill.
- **Title** (Archivo 800, width 80%, 16px, 0.04em, uppercase): procedure titles ("Procedure 1.1 · …") and spec table captions, in Ink 3.
- **Stamp** (Archivo 800, width 80%, 22px, 0.08em, uppercase): rubber-stamp status words.
- **Lead** (Inter 400, 18px, 1.5; hero clamp(17px, 1.35vw, 20px)): the line under a headline, held to 36–44ch.
- **Body** (Inter 400, 17px, 1.6; 16px under 560px): running copy, 15.5–16px inside procedures, boxes and tables.
- **Hint** (Inter 400, 14px, 1.45): field hints, captions, error text (500).
- **Label** (Inter 700, 12px, 0.08em, uppercase): field labels, the running header title, table column heads, vertical thumb-tab words.
- **Tag** (Inter 700, 11.5px, 0.06em, uppercase): bordered status tags.

Figure numbers in captions ("Fig. 1") use Archivo 800, width 80%, 15px. Numbers in tables and step counters use tabular figures.

### Named Rules
**The Condensed Head Rule.** Every head is Archivo 800–900 at a narrow width: the bigger the head, the narrower it runs (62–70% for display and chapter sizes, 78–85% for small heads, tags and figure labels). Inter never sets a heading.

**The Uppercase Is Small Rule.** Uppercase with tracking (0.04–0.08em) appears only at 16px and below: labels, tags, captions, box tags, stamps. Headlines stay in sentence case.

## Layout

A manual page on a 12-column feel, expressed as fractional grids rather than a fixed column system. The content container is 1360px wide plus the thumb rail, padded by a fluid gutter (clamp(20px, 4vw, 56px)). From 1180px up a 64px rail is reserved on the right for the thumb-index tabs, and every padded container adds the rail to its right padding so nothing runs under the tabs.

- **Hero:** 5fr / 7fr, copy left and Fig. 1 right, at least one viewport tall minus the header.
- **Chapters:** 4fr / 8fr. The side column holds the outlined numeral, the chapter heading and the lead, sticky at 104px from the top; the body column stacks procedures, figures, tables and boxes at a 32px rhythm. Chapters open with a full-width 1.5px ink rule and clamp(64px, 8vw, 120px) of top space.
- **Closing band:** full-bleed navy, 7fr / 5fr, headline left and the sign-up form right, aligned to the bottom edge.
- **Sign-up:** 5fr / 7fr, a plate-tinted side column with the step list and figure, and the active step sheet (max 560px, 22px internal rhythm) on paper.
- **Running header:** sticky, three columns (mark, chapter title, nav), 1.5px ink bottom rule, 94% paper with an 8px blur behind it.

Responsive: the chapter title leaves the header under 1080px; under 900px every split collapses to one column, sticky sides become static, nav links hide (the action button stays) and on sign-up the form moves above the step list; under 700px wide figures scroll sideways with a hint and the Fig. 1 callout labels give way to a numbered legend below the drawing; under 560px body drops to 16px and timelines stack.

**The Running Header Rule.** The sticky header always names the manual and the current chapter (or the registration step), updated as the reader scrolls. It is the page's wayfinding, not decoration.

## Elevation & Depth

Flat. There are no drop shadows anywhere. Depth comes from the paper itself: 1.5px navy rules and borders, the plate tint behind figure panels and the sign-up side column, diagonal hatching on the sides of isometric plates, and the exploded spacing of the plates in Fig. 1. The only `box-shadow` in the system is the focus halo on fields; the running header uses a light backdrop blur so content passing beneath stays legible.

### Shadow Vocabulary
- **Focus halo** (`box-shadow: 0 0 0 4px rgba(85, 119, 255, 0.22)`): inputs, code cells and the site-name field on focus.
- **Error halo** (`box-shadow: 0 0 0 4px rgba(196, 40, 45, 0.14)`): an invalid input.

### Named Rules
**The Flat Plate Rule.** Surfaces never float. If something needs to stand apart, give it a 1.5px ink border, the plate tint or hatching, never a shadow.

## Shapes

Square paper, slightly softened controls. Boxes, tables, figure panels, timelines, step sheets and the closing band have square corners. Interactive controls (buttons, inputs, code cells, chips, the site-name field) take a 4px radius; bordered tags take 2px; thumb tabs take 6px on their left corners only, flush to the screen edge. Borders are 1.5px navy for anything that holds content or takes input, 1px Rule for dividers inside it. Stamps are a 2.5px outer border with a 1px inner border, rotated about −5° (square in HTML; drawn at a 3px corner inside figures).

In drawings, strokes are round-capped and round-joined: 1.5px for object outlines, 1px for thin detail and dashed construction lines, 1.25px blue for leader lines. Faces are white or Blue Wash; hatching runs at ±45°.

**The Square Paper Rule.** Radius means "you can press this". Containers stay square; only controls round, and only to 4px.

## Components

### Buttons
Firm, inked and plain.
- **Shape:** gently squared (4px), 1.5px border matching the fill.
- **Primary:** Action Blue fill, white Inter 600 16px, 15px × 20px. The only button style used for "Create your workspace", "Send code", "Verify" and "Send request".
- **Hover / Active:** fill and border darken to Pressed Blue over 0.2s; pressing nudges it down 1px. On the navy closing band, hover inverts to a white fill with navy text.
- **Small:** 10px × 14px, 14px text, used in the running header.
- **Line:** transparent with a navy border and navy text; hover fills navy with white text. Used for secondary navigation such as "Back to the manual".
- **Link button:** underlined Action Blue text with no box, for "Resend code" and "Change email"; disabled turns Ink 3 without underline.
- **Busy:** `aria-busy` drops opacity to 0.75 with a progress cursor.

### Inputs / Fields
- **Style:** white field, 1.5px navy border, 4px radius, 14px padding, Inter 500 17px. Label above in the uppercase 12px Label style, hint below in 14px Ink 3, 7px between parts.
- **Hover:** border turns Action Blue.
- **Focus:** border turns Brand Blue with the 4px focus halo; no outline.
- **Error:** Signal Red border and halo, a red message below that starts with the problem and the fix ("Enter a valid email address, like name@company.com.").
- **Code entry:** six separate cells, up to 56px wide at a 0.82 aspect ratio, digits in Archivo 800 30px.
- **Suffixed field:** the site-name input shares one bordered box with a fixed `.tsolve.io.vn` suffix behind a 1px divider; the whole box takes the focus halo.
- **Chips:** white, 1.5px navy, 4px radius, Inter 600 14px; hover goes Blue Wash with Action Blue text. Used for suggested site names.

### Notes and Cautions
The manual's warning boxes.
- **Structure:** square box, 1.5px navy border, 16px × 18px padding, a tag in the first column and the text beside it at 15.5px in Ink 2 with the key phrase in bold Ink.
- **CAUTION:** Caution Wash ground, tag in Caution Yellow with navy text.
- **NOTE:** white ground, tag in Blue Wash with Action Blue text and border. The same style carries the "Next" tag on the sign-up confirmation.
- **Tag type:** Archivo 800, width 85%, 13px, 0.08em, uppercase, 1.5px border.

### Figures
- Every figure is a line drawing in the drawing vocabulary above, on paper or on a plate-tinted panel with a 1.5px navy border.
- **Caption:** a 1px Rule above, then "Fig. N" in Archivo 800 followed by one sentence in 14px Ink 3, and a "Demo data" marker at the right in the 12px uppercase Ink 3 style whenever the drawing shows product data.
- **Callouts:** Action Blue discs with white Archivo numerals, Action Blue leader lines, an Inter 600 14px title and a 13px Ink 3 subline.
- **Wide figures** keep a 600px minimum and scroll sideways on small screens with a one-line hint.

### Procedures and Spec Tables
- **Procedure:** a numbered list opened by a 1.5px navy rule, each step a 56px numeral column (Archivo 800, width 70%, 30px, Brand Blue) beside a bold step name and a 16px Ink 2 explanation, steps divided by 1px Rule. Titled with the Title style ("Procedure 1.1 · …").
- **Spec table:** full width, 15.5px, tabular figures. Column heads in the 12px uppercase Label style over a 1.5px navy rule; row heads Inter 650 in Ink at 38% width; cells in Ink 2; rows divided by 1px Rule. Captioned in the Title style.
- **Timeline:** a bordered strip of three cells divided by 1px Rule, each with an Archivo 26px value, a 14.5px description and a 12px uppercase note.

### Statuses: Tags and Stamps
- **Tag:** inline, transparent ground, 1.5px border in the text colour, 2px radius, 11.5px uppercase Inter 700. Action Blue for availability ("Available now"); Field Green for DONE in the step list.
- **Stamp:** a word in Archivo 800 uppercase inside a double border (2.5px outer, 1px inner) in Action Blue, rotated about −5°. On arrival it settles from 1.25× scale over 0.5s when motion is allowed. In drawings the same device carries REVIEWED and APPROVED in blue, and CHANGES REQUESTED in navy on Caution Wash.

**The Stamp and Word Rule.** Every status is a word inside a stamp or a bordered tag. Colour may reinforce it; colour never carries it alone.

### Navigation
- **Running header:** mark (blue tile plus "T-Solve" in Archivo 800, 24px, width 78%), the uppercase chapter title in Ink 3 with the live chapter name in Ink behind a 1px divider, then nav links (Inter 500 15px, Ink 2, hover Action Blue) and the small primary button.
- **Thumb-index tabs (1180px and up):** fixed to the right edge from 96px down, 56 × 76px tabs with a 1.5px navy border open on the right and 6px left corners. Each shows the chapter numeral in Archivo 800 18px over a vertical uppercase word. Idle on Rule Soft; hover widens to 62px on Blue Wash; the current chapter widens to 64px in Action Blue with white text and carries `aria-current`.
- **Sign-up step list:** numbered rows (Archivo 26px numerals) divided by 1px Rule; upcoming steps in Ink 3, the current step in Ink with a Brand Blue numeral, finished steps in Ink 2 with a green DONE tag.

### Closing Band
Full-bleed navy band near the end of the page: white condensed headline, a lead in pale blue-grey, and the sign-up form with white-bordered fields. It is the only dark surface in the system.

## Do's and Don'ts

### Do:
- **Do** draw the product as navy line figures with hatching, numbered Action Blue callouts and a "Fig. N" caption, and mark every figure that shows product data as demo data.
- **Do** use Action Blue (`blue-deep`) for every button fill and for any blue text under 24px; keep Brand Blue (`blue`) for large numerals, the hero emphasis, drawing fills and focus.
- **Do** separate content with 1.5px navy rules and borders, and dividers inside content with 1px Rule.
- **Do** show every status as a word inside a stamp or a bordered tag.
- **Do** keep heads in Archivo 800–900 at 62–85% width and set all reading text in Inter.
- **Do** keep the running header naming the current chapter or step.
- **Do** put warnings in a CAUTION box and asides in a NOTE box, with the key phrase in bold.

### Don't:
- **Don't** add drop shadows, glows or floating cards; the only box-shadow is the field focus or error halo.
- **Don't** round containers; radius is for controls only, and no more than 4px (6px on thumb tabs).
- **Don't** use caution yellow for anything but warnings, the preview strip and the CHANGES REQUESTED stamp.
- **Don't** signal a state with colour alone.
- **Don't** set headings in Inter or in uppercase; uppercase with tracking stays at 16px and below.
- **Don't** put a small uppercase label above a heading; Title-style labels caption a procedure or a table, never a headline.
- **Don't** use product screenshots or stock imagery in place of the line figures.
