import type { DashboardChatbot, DashboardIssueAssist } from '@/shared/api';
import type { DashboardFormula } from '../catalog';

const ISSUE_RATES = [
  'solvedAutomatically',
  'closedNoResponse',
  'handedToPerson',
  'waiting',
  'accuracy',
  'coverage',
  'resolverUse',
] as const;

/** The formula of every figure the cards show with a value, in the order of the cards (AC-008.2). */
export function shownFormulas(
  issueAssist: DashboardIssueAssist | null | undefined,
  chatbot: DashboardChatbot | null | undefined,
  hasNightlyFigures: boolean,
): DashboardFormula[] {
  const formulas: DashboardFormula[] = [];
  if (issueAssist) {
    formulas.push(...ISSUE_RATES.filter((key) => (issueAssist[key]?.value ?? null) !== null));
    if (hasNightlyFigures) {
      const hasBaseline = issueAssist.baselineStatus === 'AVAILABLE';
      if (hasBaseline && issueAssist.hoursSaved !== null) formulas.push('hoursSaved');
      if (hasBaseline && issueAssist.baselineMttrHours !== null) formulas.push('baselineMttr');
      if (issueAssist.mttrHours !== null) formulas.push('mttr');
      if (hasBaseline && issueAssist.mttrReduction !== null) formulas.push('mttrReduction');
    }
  }
  if (hasNightlyFigures && chatbot && chatbot.deflection.value !== null) {
    formulas.push('deflection');
  }
  return formulas;
}
