import { useId, type ReactNode } from 'react';
import s from '../baseDomain.module.css';
import f from './figures.module.css';

type FrameProps = {
  caption: ReactNode;
  /** "Demo data" for a figure drawn with sample data, "Illustration" otherwise (AC-012.6). */
  label: 'Demo data' | 'Illustration';
  /** A wide figure keeps its size on a phone and scrolls sideways inside its frame. */
  wide?: boolean;
  size?: 'narrow' | 'medium';
  children: (titleId: string) => ReactNode;
};

/** A line-art figure on a plate, with its caption and label. */
function FigureFrame({ caption, label, wide = false, size, children }: FrameProps) {
  const id = useId();
  const sizeClass = size ? f[size] : '';
  return (
    <figure
      className={`${s.fig} ${s.plate} ${wide ? s.wide : ''} ${sizeClass}`}
      aria-labelledby={`${id}-cap`}
    >
      <div
        className={s.scroller}
        tabIndex={wide ? 0 : undefined}
        role={wide ? 'group' : undefined}
        aria-label={wide ? 'Figure, scrolls sideways on small screens' : undefined}
      >
        {children(`${id}-t`)}
      </div>
      {wide && <p className={s.scrollHint}>Scroll the figure sideways to see all of it.</p>}
      <figcaption id={`${id}-cap`} className={s.caption}>
        {caption}
        <span className={s.demo}>{label}</span>
      </figcaption>
    </figure>
  );
}

function Callout({ x, y, letter, from }: { x: number; y: number; letter: string; from: number }) {
  return (
    <g>
      <path className={s.leader} d={`M${from} ${y}H${x - 14}`} />
      <circle className={s.dot} cx={x} cy={y} r="12" />
      <text className={s.calloutNo} x={x} y={y}>
        {letter}
      </text>
    </g>
  );
}

/** The Solution Form that opens in the ticket tracker when a ticket is resolved (AC-012.4, chapter 1). */
export function SolutionFormFigure() {
  return (
    <FigureFrame
      wide
      label="Illustration"
      caption="A: filled from the ticket. B: rewrite with AI. C: send to review."
    >
      {(titleId) => (
        <svg viewBox="0 0 640 380" role="img" aria-labelledby={titleId}>
          <title id={titleId}>
            The Solution Form inside a ticket, with Rewrite with AI and Finish buttons
          </title>
          <rect className={s.face} x="20" y="16" width="600" height="348" rx="6" />
          <path className={s.ln} d="M20 58H620" />
          <text className={s.svgHead} x="42" y="43">
            Solution for DP-164
          </text>
          <path className={s.lnThin} d="M592 30l12 12M604 30l-12 12" />
          <text className={s.svgSmall} x="42" y="88">
            SYMPTOMS
          </text>
          <rect className={s.faceTint} x="42" y="96" width="556" height="44" rx="3" />
          <path className={s.lnThin} d="M56 113H420M56 127H300" />
          <text className={s.svgSmall} x="42" y="164">
            ROOT CAUSE
          </text>
          <rect className={s.face} x="42" y="172" width="556" height="34" rx="3" />
          <path className={s.lnThin} d="M56 189H340" />
          <text className={s.svgSmall} x="42" y="230">
            STEPS
          </text>
          <rect className={s.face} x="42" y="238" width="556" height="58" rx="3" />
          <path className={s.lnThin} d="M56 254H470M56 268H380M56 282H430" />
          <rect className={s.face} x="42" y="316" width="150" height="32" rx="4" />
          <text className={s.svgText} x="117" y="336" textAnchor="middle">
            Rewrite with AI
          </text>
          <rect className={s.faceInk} x="488" y="316" width="110" height="32" rx="4" />
          <text className={s.svgTextInverse} x="543" y="336" textAnchor="middle">
            Finish
          </text>
          <Callout x={574} y={113} letter="A" from={420} />
          <Callout x={254} y={332} letter="B" from={192} />
          <g>
            <path className={s.leader} d="M488 332H462" />
            <circle className={s.dot} cx="448" cy="332" r="12" />
            <text className={s.calloutNo} x="448" y="332">
              C
            </text>
          </g>
        </svg>
      )}
    </FigureFrame>
  );
}

/** The Review Queue: one Solution approved, one sent back (AC-012.4, chapter 2). Status = stamp + word. */
export function ReviewQueueFigure() {
  return (
    <FigureFrame
      size="narrow"
      label="Demo data"
      caption="Approve publishes it. Request changes sends it back with a comment."
    >
      {(titleId) => (
        <svg viewBox="0 0 440 400" role="img" aria-labelledby={titleId}>
          <title id={titleId}>
            The Review Queue with one Solution approved and one sent back with changes requested
          </title>
          <rect className={s.face} x="16" y="12" width="408" height="376" rx="6" />
          <text className={s.svgHead} x="36" y="44">
            Review Queue
          </text>
          <text className={s.svgSmall} x="404" y="44" textAnchor="end">
            Project DP · 2 waiting
          </text>
          <path className={s.ln} d="M16 60H424" />
          <rect className={s.face} x="36" y="78" width="368" height="140" rx="4" />
          <text className={s.svgText} x="54" y="106">
            Reset the VPN client profile
          </text>
          <text className={s.svgSmall} x="54" y="126">
            From DP-164 · IT Support
          </text>
          <path className={s.lnThin} d="M54 144H330" />
          <g transform="rotate(-5 120 184)">
            <rect className={s.stamp} x="56" y="164" width="128" height="38" rx="3" />
            <text className={s.stampText} x="120" y="189" textAnchor="middle">
              APPROVED
            </text>
          </g>
          <rect className={s.face} x="36" y="232" width="368" height="140" rx="4" />
          <text className={s.svgText} x="54" y="260">
            Printer queue stuck on floor 3
          </text>
          <text className={s.svgSmall} x="54" y="280">
            From DP-171 · IT Support
          </text>
          <path className={s.lnThin} d="M54 298H300" />
          <g transform="rotate(4 150 338)">
            <rect className={s.faceCaution} x="56" y="318" width="188" height="38" rx="3" />
            <text className={s.stampTextInk} x="150" y="343" textAnchor="middle">
              CHANGES REQUESTED
            </text>
          </g>
        </svg>
      )}
    </FigureFrame>
  );
}

/** A Knowledge Chatbot answer with two cited sources (AC-012.4, chapter 3). */
export function ChatbotFigure() {
  return (
    <FigureFrame size="medium" label="Demo data" caption="Knowledge Chatbot.">
      {(titleId) => (
        <svg viewBox="0 0 400 330" role="img" aria-labelledby={titleId}>
          <title id={titleId}>A chatbot answer about a dropping VPN with two cited sources</title>
          <rect className={s.faceInk} x="196" y="16" width="188" height="44" rx="6" />
          <text className={s.svgTextInverse} x="214" y="43">
            VPN keeps dropping?
          </text>
          <rect className={s.face} x="16" y="78" width="330" height="190" rx="6" />
          <path className={s.lnThin} d="M34 104H300M34 120H316M34 136H250M34 160H290M34 176H210" />
          <rect className={s.faceTint} x="34" y="196" width="150" height="26" rx="3" />
          <text className={s.svgText} x="44" y="213">
            1 · Solution: VPN profile
          </text>
          <rect className={s.faceTint} x="34" y="228" width="134" height="26" rx="3" />
          <text className={s.svgText} x="44" y="245">
            2 · Wiki: VPN guide
          </text>
          <Callout x={258} y={209} letter="A" from={184} />
          <text className={s.svgSmall} x="16" y="300">
            A: every answer cites its sources. A source the asker
          </text>
          <text className={s.svgSmall} x="16" y="318">
            may not read is never used or shown.
          </text>
        </svg>
      )}
    </FigureFrame>
  );
}

/** A new ticket in Jira Cloud with the automatic comment and the T-Solve panel (AC-012.4, chapter 4). */
export function NextTicketFigure() {
  return (
    <FigureFrame
      wide
      label="Demo data"
      caption="In Jira Cloud. A: the reporter answers from the comment, with no sign-in. Not solved hands the ticket to a resolver who fixed similar ones."
    >
      {(titleId) => (
        <svg viewBox="0 0 640 330" role="img" aria-labelledby={titleId}>
          <title id={titleId}>
            A new Jira Cloud issue with an automatic T-Solve comment, Solved and Not solved links,
            and the T-Solve panel
          </title>
          <rect className={s.face} x="16" y="14" width="608" height="302" rx="6" />
          <rect className={s.blueFill} x="34" y="34" width="14" height="14" rx="2" />
          <text className={s.svgSmall} x="56" y="46">
            DP-188
          </text>
          <text className={s.svgHead} x="34" y="78">
            VPN disconnects right after sign-in
          </text>
          <path className={s.lnThin} d="M34 100H360M34 114H300" />
          <rect className={s.faceTint} x="34" y="138" width="352" height="150" rx="5" />
          <rect className={s.blueFill} x="50" y="154" width="22" height="22" rx="4" />
          <text className={s.svgText} x="82" y="170">
            T-Solve
          </text>
          <text className={s.svgSmall} x="138" y="170">
            automatic comment
          </text>
          <path className={s.lnThin} d="M50 194H350M50 208H330M50 222H260" />
          <rect className={s.faceInk} x="50" y="240" width="86" height="30" rx="4" />
          <text className={s.svgTextInverse} x="93" y="259" textAnchor="middle">
            Solved
          </text>
          <rect className={s.face} x="146" y="240" width="104" height="30" rx="4" />
          <text className={s.svgText} x="198" y="259" textAnchor="middle">
            Not solved
          </text>
          <path className={s.lnSoft} d="M410 14V316" />
          <text className={s.svgHead} x="430" y="46">
            T-Solve
          </text>
          <text className={s.svgSmall} x="430" y="72">
            Suggested Solution
          </text>
          <rect className={s.face} x="430" y="82" width="176" height="64" rx="4" />
          <path className={s.lnThin} d="M444 102H580M444 116H560M444 130H520" />
          <text className={s.svgSmall} x="430" y="172">
            Similar tickets
          </text>
          <path className={s.lnThin} d="M430 188H600M430 206H586M430 224H560" />
          <Callout x={314} y={255} letter="A" from={250} />
        </svg>
      )}
    </FigureFrame>
  );
}
