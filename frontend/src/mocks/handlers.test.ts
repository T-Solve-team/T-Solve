import * as chatbot from '@/features/chatbot/mocks/handlers';
import * as triage from '@/features/triage/mocks/handlers';
import * as wiki from '@/features/wiki/mocks/handlers';
import { FEATURE_MOCKS } from './handlers';

describe('mock handlers', () => {
  it('AC-005.4 registers the triage, wiki and chatbot mocks like every other feature', () => {
    for (const mocks of [triage, wiki, chatbot]) expect(FEATURE_MOCKS).toContain(mocks);
  });

  it('keeps source files out of folders named api, which the browser mock answers with 501 (BUG-580)', () => {
    const files = Object.keys(import.meta.glob('../features/**/*.{ts,tsx}'));
    expect(files.length).toBeGreaterThan(0);
    expect(files.filter((file) => file.includes('/api/'))).toEqual([]);
  });
});
