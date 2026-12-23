import type { ReactNode } from 'react';
import { Link } from 'react-router';
import s from './baseDomain.module.css';

type BaseDomainHeaderProps = {
  /** Where the visitor is in the manual, e.g. "Overview" or "Registration". */
  chapter: string;
  /** Links and actions on the right. */
  children?: ReactNode;
};

/** The running header of the base-domain pages: the T-Solve mark, the manual's chapter, and the links (C17). */
export function BaseDomainHeader({ chapter, children }: BaseDomainHeaderProps) {
  return (
    <header className={s.runhead}>
      <div className={s.runheadIn}>
        <Link className={s.mark} to="/" aria-label="T-Solve home">
          <svg width="30" height="30" viewBox="0 0 30 30" aria-hidden="true">
            <rect className={s.markTile} x="1" y="1" width="28" height="28" rx="4" />
            <path className={s.markStroke} d="M8 9.5h14M15 9.5V22" strokeWidth="3.2" />
            <path className={s.markStroke} d="M19.5 18.5l2.5 2.5 4-5" strokeWidth="2.2" />
          </svg>
          <span className={s.markName}>T-Solve</span>
        </Link>
        <p className={s.runTitle}>
          Service manual · <strong>{chapter}</strong>
        </p>
        <nav className={s.runNav} aria-label="Main">
          {children}
        </nav>
      </div>
    </header>
  );
}
