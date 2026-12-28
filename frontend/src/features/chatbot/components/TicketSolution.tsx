import { Alert, Typography } from 'antd';
import type { CitedSolution } from '@/shared/api';
import styles from './Citations.module.css';

type TicketSolutionProps = { solution: CitedSolution };

/** Figma 12.1 (b): the Solution of a cited ticket, section by section; Workaround only when it has one. */
export function TicketSolution({ solution }: TicketSolutionProps) {
  const isNeedsUpdate = solution.status === 'NEEDS_UPDATE';
  const sections: [string, string | null][] = [
    ['Symptoms', solution.symptoms],
    ['Root cause', solution.rootCause],
    ['Resolution steps', solution.resolutionSteps],
    ['Workaround', solution.workaround],
    ['Scope', solution.scopeOfApplicability],
  ];
  return (
    <>
      {isNeedsUpdate && (
        <>
          {' '}
          <Typography.Text type="warning" strong>
            Needs update
          </Typography.Text>
        </>
      )}
      {isNeedsUpdate && (
        <Alert
          type="warning"
          showIcon
          title="This Solution may be outdated or wrong"
          className={styles.outdated}
        />
      )}
      <dl className={styles.solution}>
        {sections.map(
          ([label, text]) =>
            text !== null && (
              <div key={label}>
                <dt className={styles.sectionLabel}>{label}</dt>
                <dd className={styles.sectionText}>{text}</dd>
              </div>
            ),
        )}
      </dl>
    </>
  );
}
