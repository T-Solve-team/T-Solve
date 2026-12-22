import { Link, Outlet, useLocation } from 'react-router';
import { TEXTS } from '../lib/texts';
import { BaseDomainHeader } from './BaseDomainHeader';
import s from './baseDomain.module.css';
import styles from './SignupLayout.module.css';

/** The four steps of the sign-up and the path that shows each one (STORY-001, STORY-002). */
const STEPS = [
  { no: 1, label: 'Work email', paths: ['/signup', '/signup/link'] },
  { no: 2, label: 'Six-digit code', paths: ['/signup/code'] },
  { no: 3, label: 'Company and site', paths: ['/signup/company'] },
  { no: 4, label: 'Request sent', paths: ['/signup/done'] },
] as const;

function stepOf(pathname: string): number {
  const path = pathname.replace(/\/$/, '');
  return STEPS.find((step) => (step.paths as readonly string[]).includes(path))?.no ?? 1;
}

/**
 * The public sign-up on the base domain, in the base-domain style (decision C17): the running header, an aside
 * with the four steps (the current one marked "Now", the passed ones "Done", never colour alone) and the
 * Workspace-address figure, and the step itself in the form column.
 */
export function SignupLayout() {
  const current = stepOf(useLocation().pathname);

  return (
    <div className={s.root}>
      <BaseDomainHeader chapter="Registration">
        <Link className={s.navLink} to="/">
          Back to the manual
        </Link>
      </BaseDomainHeader>
      <main className={styles.page}>
        <aside className={styles.aside} aria-label="Sign-up steps">
          <p className={`${s.head} ${styles.asideHead}`}>Start your team&apos;s manual</p>
          <p className={styles.asideLead}>
            Four steps. Afterwards your Workspace connects to your ticket tracker. Jira Cloud is
            available now.
          </p>
          <ol className={styles.steps}>
            {STEPS.map((step) => {
              const state = step.no < current ? 'done' : step.no === current ? 'now' : 'todo';
              return (
                <li
                  key={step.no}
                  data-state={state}
                  aria-current={state === 'now' ? 'step' : undefined}
                >
                  <b>{step.no}</b>
                  <span>{step.label}</span>
                  {state !== 'todo' && <em>{state === 'done' ? 'Done' : 'Now'}</em>}
                </li>
              );
            })}
          </ol>
          <figure className={`${s.fig} ${styles.siteFigure}`}>
            <svg
              viewBox="0 0 420 200"
              role="img"
              aria-label="Your Workspace address on its own host, with its own database"
            >
              <rect className={s.face} x="10" y="16" width="300" height="46" rx="5" />
              <text className={s.svgText} x="28" y="45">
                yourcompany.tsolve.io.vn
              </text>
              <path className={s.leader} d="M160 62V104" />
              <ellipse className={s.face} cx="160" cy="116" rx="54" ry="12" />
              <path className={s.face} d="M106 116V160c0 7 24 12 54 12s54-5 54-12V116" />
              <path className={s.lnThin} d="M106 138c0 7 24 12 54 12s54-5 54-12" />
              <path className={s.leader} d="M214 138H300" />
              <circle className={s.dot} cx="314" cy="138" r="12" />
              <text className={s.calloutNo} x="314" y="138">
                A
              </text>
              <text className={s.calloutSub} x="334" y="142">
                Its own
              </text>
              <text className={s.calloutSub} x="334" y="158">
                database
              </text>
            </svg>
            <figcaption className={s.caption}>A: every Workspace keeps its data apart.</figcaption>
          </figure>
        </aside>
        <section className={styles.sheet} aria-labelledby="signup-title">
          <h1 id="signup-title" className={`${s.head} ${styles.title}`}>
            {TEXTS.title}
          </h1>
          <Outlet />
        </section>
      </main>
    </div>
  );
}
