import { wordDiff } from './wordDiff';

describe('wordDiff', () => {
  it('returns an empty list when both texts are empty', () => {
    expect(wordDiff('', '')).toEqual([]);
  });

  it('marks identical text as a single same segment', () => {
    expect(wordDiff('Refresh the OAuth token', 'Refresh the OAuth token')).toEqual([
      { kind: 'same', text: 'Refresh the OAuth token' },
    ]);
  });

  it('marks pure additions and pure removals', () => {
    expect(wordDiff('', 'Restart the service')).toEqual([
      { kind: 'added', text: 'Restart the service' },
    ]);
    expect(wordDiff('Restart the service', '')).toEqual([
      { kind: 'removed', text: 'Restart the service' },
    ]);
  });

  it('highlights changed words while preserving surrounding text verbatim', () => {
    const before = 'Restart the old auth service and clear cache';
    const after = 'Restart the new auth service and flush cache';
    const segments = wordDiff(before, after);

    expect(segments).toEqual([
      { kind: 'same', text: 'Restart the ' },
      { kind: 'removed', text: 'old' },
      { kind: 'added', text: 'new' },
      { kind: 'same', text: ' auth service and ' },
      { kind: 'removed', text: 'clear' },
      { kind: 'added', text: 'flush' },
      { kind: 'same', text: ' cache' },
    ]);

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
  });

  it('handles multi-line Solution sections and falls back cleanly on very large inputs', () => {
    const before = Array.from({ length: 2200 }, (_, i) => `old${i}`).join(' ');
    const after = Array.from({ length: 2200 }, (_, i) => `new${i}`).join(' ');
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
  });
});
