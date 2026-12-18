import type { SolutionScope } from '@/shared/api';
import styles from './SolutionScopeTag.module.css';

const SCOPE_LABELS: Record<SolutionScope, string> = {
  DEPARTMENT: 'Department',
  COMPANY: 'Whole company',
  PROJECT: 'This Project only',
};

const SCOPE_CLASSES: Record<SolutionScope, string | undefined> = {
  DEPARTMENT: styles.department,
  COMPANY: styles.company,
  PROJECT: styles.project,
};

/** Where a Solution may be used (STORY-011, AC-011.6). */
export function SolutionScopeTag({ scope }: { scope: SolutionScope }) {
  return (
    <span className={[styles.tag, SCOPE_CLASSES[scope]].filter(Boolean).join(' ')}>
      {SCOPE_LABELS[scope]}
    </span>
  );
}
