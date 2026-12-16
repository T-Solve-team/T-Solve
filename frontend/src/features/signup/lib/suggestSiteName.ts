/** Legal-form words left out of a suggested site name (AC-002.1), matched as whole words. */
const LEGAL_WORDS = [
  'cong ty',
  'cty',
  'tnhh',
  'co phan',
  'cp',
  'jsc',
  'co ltd',
  'ltd',
  'llc',
  'inc',
];

const MAX = 63;

/**
 * The site name suggested from a company name (AC-002.1): Vietnamese diacritics removed, lower case, legal-form
 * words removed, every run of other characters replaced by one `-`, trimmed to 63 characters without a trailing `-`.
 */
export function suggestSiteName(companyName: string): string {
  const plain = companyName
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/gi, 'd')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
  const words = LEGAL_WORDS.reduce(
    (text, word) => text.replace(new RegExp(`(^| )${word}( |$)`, 'g'), ' '),
    ` ${plain} `,
  );
  return words.trim().replace(/ +/g, '-').slice(0, MAX).replace(/-+$/, '');
}
