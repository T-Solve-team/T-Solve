import type { ReactNode } from 'react';
import styles from './UserScreens.module.css';

type SectionProps = {
  title: string;
  extra?: ReactNode;
  className?: string;
  label?: string;
  children: ReactNode;
};

/** A title with a line and no card around it, as on Review's Ticket Detail. */
export function Section({ title, extra, className, label, children }: SectionProps) {
  return (
    <section className={className} aria-label={label}>
      <div className={styles.title}>
        <h2>{title}</h2>
        {extra}
      </div>
      {children}
    </section>
  );
}
