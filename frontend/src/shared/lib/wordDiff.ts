export type DiffSegment = {
  kind: 'same' | 'added' | 'removed';
  text: string;
};

/** Cap the DP table (~16 MB) so pathological 10,000-char edits never stall the browser. */
const MAX_LCS_CELLS = 4_000_000;

function tokenize(text: string): string[] {
  return text.match(/\S+|\s+/g) ?? [];
}

function pushSegment(segments: DiffSegment[], kind: DiffSegment['kind'], text: string): void {
  if (!text) return;
  const last = segments[segments.length - 1];
  if (last && last.kind === kind) {
    last.text += text;
  } else {
    segments.push({ kind, text });
  }
}

/** Word-level LCS diff preserving whitespace verbatim (T7, AC-013.15). */
export function wordDiff(before: string, after: string): DiffSegment[] {
  if (before === after) {
    return before ? [{ kind: 'same', text: before }] : [];
  }
  const a = tokenize(before);
  const b = tokenize(after);
  const segments: DiffSegment[] = [];

  let prefix = 0;
  while (prefix < a.length && prefix < b.length && a[prefix] === b[prefix]) {
    prefix++;
  }
  let suffix = 0;
  while (
    suffix < a.length - prefix &&
    suffix < b.length - prefix &&
    a[a.length - 1 - suffix] === b[b.length - 1 - suffix]
  ) {
    suffix++;
  }

  for (let i = 0; i < prefix; i++) {
    pushSegment(segments, 'same', a[i] ?? '');
  }

  const aMid = a.slice(prefix, a.length - suffix);
  const bMid = b.slice(prefix, b.length - suffix);
  const m = aMid.length;
  const n = bMid.length;

  if (m === 0) {
    for (const token of bMid) pushSegment(segments, 'added', token);
  } else if (n === 0) {
    for (const token of aMid) pushSegment(segments, 'removed', token);
  } else if (m * n > MAX_LCS_CELLS) {
    for (const token of aMid) pushSegment(segments, 'removed', token);
    for (const token of bMid) pushSegment(segments, 'added', token);
  } else {
    const cols = n + 1;
    const dp = new Uint32Array((m + 1) * cols);
    for (let i = m - 1; i >= 0; i--) {
      for (let j = n - 1; j >= 0; j--) {
        if (aMid[i] === bMid[j]) {
          dp[i * cols + j] = (dp[(i + 1) * cols + (j + 1)] ?? 0) + 1;
        } else {
          const down = dp[(i + 1) * cols + j] ?? 0;
          const right = dp[i * cols + (j + 1)] ?? 0;
          dp[i * cols + j] = down >= right ? down : right;
        }
      }
    }
    let i = 0;
    let j = 0;
    while (i < m && j < n) {
      if (aMid[i] === bMid[j]) {
        pushSegment(segments, 'same', aMid[i] ?? '');
        i++;
        j++;
      } else if ((dp[(i + 1) * cols + j] ?? 0) >= (dp[i * cols + (j + 1)] ?? 0)) {
        pushSegment(segments, 'removed', aMid[i] ?? '');
        i++;
      } else {
        pushSegment(segments, 'added', bMid[j] ?? '');
        j++;
      }
    }
    while (i < m) {
      pushSegment(segments, 'removed', aMid[i++] ?? '');
    }
    while (j < n) {
      pushSegment(segments, 'added', bMid[j++] ?? '');
    }
  }

  for (let i = a.length - suffix; i < a.length; i++) {
    pushSegment(segments, 'same', a[i] ?? '');
  }

  return segments;
}
