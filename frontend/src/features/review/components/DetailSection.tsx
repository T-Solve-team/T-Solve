import type { ReactNode } from 'react';
import styles from './ReviewTicketDetail.module.css';

/** A section of Ticket Detail: a title with a line below it and no card around it. */
export function DetailSection({
  title,
  className = '',
  children,
}: {
  title: string;
  className?: string;
  children: ReactNode;
}) {
  return (
    <section className={className}>
      <h2 className={styles.sectionTitle}>{title}</h2>
      {children}
    </section>
  );
}
