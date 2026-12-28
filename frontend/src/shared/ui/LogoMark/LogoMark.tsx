import styles from './LogoMark.module.css';

/** The T-Solve mark in front of the product name of a shell. */
export function LogoMark() {
  return (
    <span className={styles.mark} aria-hidden="true">
      <svg viewBox="0 0 30 30" width="30" height="30" fill="none" stroke="currentColor">
        <path d="M7 8.5h13M13.5 8.5V22" strokeWidth="3.5" />
        <path d="m17.5 21 2.5 2.5 5-5.5" strokeWidth="2" />
      </svg>
    </span>
  );
}
