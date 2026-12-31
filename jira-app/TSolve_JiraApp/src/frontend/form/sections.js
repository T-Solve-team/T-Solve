// The five Solution sections of the Solution Form (GBR-33): their API field, their label, and whether they are
// required. Only Root cause and Resolution steps are required (AC-002.3, KAN-474).
export const SECTIONS = [
  { field: 'symptoms', label: 'Symptoms', required: false },
  { field: 'rootCause', label: 'Root cause', required: true },
  { field: 'resolutionSteps', label: 'Resolution steps', required: true },
  { field: 'workaround', label: 'Workaround', required: false },
  { field: 'scopeOfApplicability', label: 'Scope of applicability', required: false },
];

/** The five sections together may hold this many characters (AC-002.4). */
export const MAX_SOLUTION_LENGTH = 10000;

export const EMPTY_SECTIONS = Object.fromEntries(SECTIONS.map(({ field }) => [field, '']));

/** The sections with every field present, as the API expects them. */
export function normalize(sections) {
  return Object.fromEntries(SECTIONS.map(({ field }) => [field, sections?.[field] ?? '']));
}

/** Characters counted as code points, so an emoji counts once — as the server counts (AC-002.5). */
export function solutionLength(sections) {
  return SECTIONS.reduce((total, { field }) => total + [...(sections[field] ?? '')].length, 0);
}

/**
 * Finish errors as an array of `{field, code, params}`, empty when valid. Report MSG01 for every empty required
 * section (AC-002.3). Only when all are filled, check MSG02 for the whole Solution (field null, AC-002.4).
 */
export function validateSections(sections) {
  const empty = SECTIONS.filter(({ field, required }) => required && !(sections[field] ?? '').trim());
  if (empty.length) {
    return empty.map(({ field, label }) => ({ field, code: 'MSG01', params: { field_name: label } }));
  }
  if (solutionLength(sections) > MAX_SOLUTION_LENGTH) {
    return [{ field: null, code: 'MSG02', params: { field_name: 'Solution', max_length: '10,000' } }];
  }
  return [];
}
