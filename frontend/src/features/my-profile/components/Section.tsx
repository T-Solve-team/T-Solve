import type { ReactNode } from 'react';
import styles from './MyProfile.module.css';

type SectionProps = { title: string; extra?: ReactNode; children: ReactNode };

/** A region named by its title, with a line below it and no card around it. */
export function Section({ title, extra, children }: SectionProps) {
  return (
    <section aria-label={title}>
      <div className={styles.title}>
        <h2>{title}</h2>
        {extra}
      </div>
      {children}
    </section>
  );
}
