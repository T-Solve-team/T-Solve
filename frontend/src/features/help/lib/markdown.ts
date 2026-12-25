/** The part of Markdown the guides use. Anything else is shown as plain text, never as HTML. */
export type Block =
  | { kind: 'heading'; level: number; text: string; id: string }
  | { kind: 'paragraph'; text: string }
  | { kind: 'list'; ordered: boolean; start: number; items: string[] }
  | { kind: 'table'; header: string[]; rows: string[][] };

/** The anchor GitHub gives a heading, so that the links between the guides work in both places. */
export function headingId(text: string): string {
  return text
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s-]/gu, '')
    .trim()
    .replace(/\s/g, '-');
}

const HEADING = /^(#{1,4}) (.+)$/;
const ITEM = /^\s*(?:-|(\d+)\.) (.+)$/;
/** A note for the author of the guide, not for its reader. */
const SCREENSHOT = /^Screenshot: /;

const cells = (line: string) =>
  line
    .replace(/^\||\|$/g, '')
    .split('|')
    .map((cell) => cell.trim());

export function parseGuide(markdown: string): Block[] {
  const blocks: Block[] = [];
  let isOpen = false; // the last block takes the next line of text
  for (const line of markdown.split(/\r?\n/)) {
    const last = blocks.at(-1);
    const heading = HEADING.exec(line);
    const item = ITEM.exec(line);
    if (line.trim() === '') {
      isOpen = false;
    } else if (SCREENSHOT.test(line)) {
      isOpen = false;
    } else if (heading?.[1] && heading[2]) {
      const text = heading[2];
      blocks.push({ kind: 'heading', level: heading[1].length, text, id: headingId(text) });
      isOpen = false;
    } else if (line.startsWith('|')) {
      if (isOpen && last?.kind === 'table') {
        if (!/^[|\s:-]+$/.test(line)) last.rows.push(cells(line));
      } else {
        blocks.push({ kind: 'table', header: cells(line), rows: [] });
        isOpen = true;
      }
    } else if (item?.[2]) {
      const ordered = item[1] !== undefined;
      if (last?.kind === 'list' && last.ordered === ordered) last.items.push(item[2]);
      else {
        blocks.push({ kind: 'list', ordered, start: Number(item[1] ?? 1), items: [item[2]] });
      }
      isOpen = true;
    } else if (isOpen && last?.kind === 'list') {
      last.items.push(`${last.items.pop() ?? ''} ${line.trim()}`);
    } else if (isOpen && last?.kind === 'paragraph') {
      last.text += ` ${line.trim()}`;
    } else {
      blocks.push({ kind: 'paragraph', text: line.trim() });
      isOpen = true;
    }
  }
  return blocks;
}
