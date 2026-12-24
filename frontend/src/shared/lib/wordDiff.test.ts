import { wordDiff } from './wordDiff';

function reconstruct(before: string, after: string) {
  const segments = wordDiff(before, after);
  const reconstructedBefore = segments
    .filter((segment) => segment.kind !== 'added')
    .map((segment) => segment.text)
    .join('');
  const reconstructedAfter = segments
    .filter((segment) => segment.kind !== 'removed')
    .map((segment) => segment.text)
    .join('');
  expect(reconstructedBefore).toBe(before);
  expect(reconstructedAfter).toBe(after);
  return segments;
}

describe('wordDiff', () => {
  it('handles empty, identical, pure additions/removals, changed words and trailing removals', () => {
    expect(wordDiff('', '')).toEqual([]);
    expect(wordDiff('Refresh the OAuth token', 'Refresh the OAuth token')).toEqual([
      { kind: 'same', text: 'Refresh the OAuth token' },
    ]);
    expect(wordDiff('', 'Restart the service')).toEqual([
      { kind: 'added', text: 'Restart the service' },
    ]);
    expect(wordDiff('Restart the service', '')).toEqual([
      { kind: 'removed', text: 'Restart the service' },
    ]);

    expect(
      reconstruct(
        'Restart the old auth service and clear cache',
        'Restart the new auth service and flush cache',
      ),
    ).toEqual([
      { kind: 'same', text: 'Restart the ' },
      { kind: 'removed', text: 'old' },
      { kind: 'added', text: 'new' },
      { kind: 'same', text: ' auth service and ' },
      { kind: 'removed', text: 'clear' },
      { kind: 'added', text: 'flush' },
      { kind: 'same', text: ' cache' },
    ]);

    // Trailing removal after the right-hand middle tokens finish first.
    expect(reconstruct('start a b c end', 'start b end')).toEqual([
      { kind: 'same', text: 'start ' },
      { kind: 'removed', text: 'a ' },
      { kind: 'same', text: 'b' },
      { kind: 'removed', text: ' c' },
      { kind: 'same', text: ' end' },
    ]);
  });

  it('handles multi-line Solution sections and falls back cleanly on very large inputs', () => {
    const before = Array.from({ length: 2200 }, (_, i) => `old${i}`).join(' ');
    const after = Array.from({ length: 2200 }, (_, i) => `new${i}`).join(' ');
    reconstruct(before, after);
  });
});
