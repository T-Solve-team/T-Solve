import { suggestSiteName } from './suggestSiteName';

describe('suggestSiteName', () => {
  it('AC-002.1 drops diacritics and legal-form words, joins words with one hyphen and keeps 63 characters', () => {
    expect(suggestSiteName('Công ty TNHH Đất Việt')).toBe('dat-viet');
    expect(suggestSiteName('ACME Co., Ltd')).toBe('acme');
    expect(suggestSiteName('Cổ phần  ABC & Sons JSC')).toBe('abc-sons');
    expect(suggestSiteName(`${'a'.repeat(62)} b`)).toBe('a'.repeat(62));
  });
});
