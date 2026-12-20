/** Landing page of the bare base domain — platform-console STORY-012 (KAN-589). */
import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { BaseDomainHeader } from '../components/BaseDomainHeader';
import { SolutionFigure } from '../components/figures/SolutionFigure';
import {
  ChatbotFigure,
  NextTicketFigure,
  ReviewQueueFigure,
  SolutionFormFigure,
} from '../components/figures/WorkflowFigures';
import { StartForm } from '../components/StartForm';
import { LANDING_TEXTS } from '../lib/landingTexts';
import s from '../components/baseDomain.module.css';
import p from './LandingPage.module.css';

/** The chapters, in the order of AC-012.4; `top` is the overview. */
const CHAPTERS = [
  { id: 'top', no: '0', tab: 'Overview', title: 'Overview' },
  { id: 'write', no: '1', tab: 'Write', title: 'Write it once' },
  { id: 'review', no: '2', tab: 'Review', title: 'Reviewed before reused' },
  { id: 'find', no: '3', tab: 'Find', title: 'Find it, ask it' },
  { id: 'tracker', no: '4', tab: 'Tracker', title: 'In your tracker' },
] as const;

type ChapterId = (typeof CHAPTERS)[number]['id'];

/** The chapter in the middle of the screen, for the running header and the thumb tabs. */
function useCurrentChapter(): ChapterId {
  const [current, setCurrent] = useState<ChapterId>('top');
  useEffect(() => {
    if (typeof IntersectionObserver === 'undefined') return undefined;
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          const chapter = CHAPTERS.find((c) => c.id === entry.target.id);
          if (entry.isIntersecting && chapter) setCurrent(chapter.id);
        }
      },
      { rootMargin: '-45% 0px -50% 0px' },
    );
    for (const chapter of CHAPTERS) {
      const element = document.getElementById(chapter.id);
      if (element) observer.observe(element);
    }
    return () => observer.disconnect();
  }, []);
  return current;
}

export function LandingPage() {
  const current = useCurrentChapter();
  const title = CHAPTERS.find((c) => c.id === current)?.title ?? 'Overview';

  return (
    <div className={s.root}>
      <BaseDomainHeader chapter={title}>
        <a className={s.navLink} href="#write">
          How it works
        </a>
        <a className={s.navLink} href="#tracker">
          In your tracker
        </a>
        <Link className={`${s.btn} ${s.btnSm}`} to="/signup">
          {LANDING_TEXTS.start}
        </Link>
      </BaseDomainHeader>

      <nav className={p.thumbs} aria-label="Chapters">
        {CHAPTERS.map((chapter) => (
          <a
            key={chapter.id}
            href={`#${chapter.id}`}
            aria-current={chapter.id === current ? 'true' : undefined}
          >
            <b>{chapter.no}</b>
            <span>{chapter.tab}</span>
          </a>
        ))}
      </nav>

      <main>
        <section id="top" className={`${p.wrap} ${p.hero}`} aria-labelledby="landing-headline">
          <div>
            <h1 id="landing-headline" className={`${s.head} ${p.headline}`}>
              The service manual your team writes by <em>closing tickets.</em>
            </h1>
            <p className={p.lead}>{LANDING_TEXTS.lead}</p>
            <div className={p.start}>
              <StartForm hint="Use your company's Google Workspace email. Personal addresses like Gmail can't create a workspace." />
              <p className={p.works}>
                <span className={s.tag}>Available now</span> Jira Cloud
                <span className={p.worksSep} aria-hidden="true" />
                <span className={p.worksMore}>The tracker layer is built for more</span>
              </p>
            </div>
          </div>
          <SolutionFigure />
        </section>

        <Chapter
          id="write"
          no="1"
          title="Written where the ticket closes"
          lead="Nobody opens a wiki after a fix. So the Solution Form opens inside your ticket tracker, at the moment the ticket is resolved."
        >
          <div>
            <p className={p.procTitle}>Capture a Solution, shown in Jira Cloud</p>
            <ol className={p.proc}>
              <li>
                <strong>Resolve the ticket.</strong>
                <p>
                  In Jira Cloud, move the issue to Done anywhere: the board, the issue view, a bulk
                  change.
                </p>
              </li>
              <li>
                <strong>The Solution Form opens on its own.</strong>
                <p>
                  Symptoms come filled from the ticket text. Root cause, Steps and Evidence wait for
                  the resolver.
                </p>
              </li>
              <li>
                <strong>Rewrite with AI, then Accept or Discard.</strong>
                <p>
                  The draft is tidied into clear steps. Nothing is submitted until the resolver says
                  so.
                </p>
              </li>
              <li>
                <strong>Finish.</strong>
                <p>
                  The Solution goes to the Project Manager&apos;s Review Queue. A half-written one
                  stays as a draft on the ticket.
                </p>
              </li>
            </ol>
          </div>
          <SolutionFormFigure />
        </Chapter>

        <Chapter
          id="review"
          no="2"
          title="Reviewed before anyone reuses it"
          lead="A Project Manager approves every Solution. What reaches your team is checked, not just written."
        >
          <ReviewQueueFigure />
          <div className={`${s.box} ${s.caution}`} role="note">
            <span className={s.boxTag}>Caution</span>
            <p>
              <strong>An unreviewed Solution never appears</strong> in search, in the chatbot, or on
              a ticket. Approve first, reuse after.
            </p>
          </div>
          <div className={`${s.box} ${s.note}`} role="note">
            <span className={s.boxTag}>Note</span>
            <p>
              Request changes needs a comment. The writer gets it by email with a link back to the
              Solution, and Review History records who decided and when.
            </p>
          </div>
        </Chapter>

        <Chapter
          id="find"
          no="3"
          title="Find it by search. Ask it in chat."
          lead="Search matches the words people use, not only the words they wrote. The Knowledge Chatbot answers in plain language and shows where each part came from."
        >
          <ChatbotFigure />
        </Chapter>

        <Chapter
          id="tracker"
          no="4"
          title="The answer arrives on the next ticket"
          lead="When a new ticket looks like one already solved, T-Solve comments the fix and asks the reporter one question: solved, or not? Shown here in Jira Cloud, the first tracker T-Solve connects to."
        >
          <NextTicketFigure />
        </Chapter>

        <section className={p.closing} aria-labelledby="landing-close">
          <div className={`${p.wrap} ${p.closingIn}`}>
            <div>
              <h2 id="landing-close" className={`${s.head} ${p.closingHead}`}>
                Your ticket history already knows the answers.
              </h2>
              <p className={p.closingText}>
                Create your Workspace with your work email. You&apos;ll get a 6-digit code, then
                choose your site name.
              </p>
            </div>
            <StartForm inverse hint="Your site will live at yourcompany.tsolve.io.vn." />
          </div>
        </section>
      </main>

      <footer className={`${p.wrap} ${p.colophon}`}>
        <span>T-Solve · Ticket Solution Repository Application</span>
        <Link to="/signup">{LANDING_TEXTS.start}</Link>
      </footer>
    </div>
  );
}

type ChapterProps = { id: string; no: string; title: string; lead: string; children: ReactNode };

function Chapter({ id, no, title, lead, children }: ChapterProps) {
  const headingId = `${id}-heading`;
  return (
    <section id={id} className={`${p.wrap} ${p.chapter}`} aria-labelledby={headingId}>
      <div className={p.side}>
        <div className={p.sticky}>
          <span className={p.chapterNo} aria-hidden="true">
            {no}
          </span>
          <h2 id={headingId} className={`${s.head} ${p.chapterHead}`}>
            {title}
          </h2>
          <p className={p.chapterLead}>{lead}</p>
        </div>
      </div>
      <div className={p.body}>{children}</div>
    </section>
  );
}
