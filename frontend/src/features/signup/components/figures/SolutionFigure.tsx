import { useId, type CSSProperties } from 'react';
import s from '../baseDomain.module.css';
import f from './figures.module.css';

/** The four parts of a Solution, top to bottom, with their demo values (AC-012.6). */
const PARTS = [
  { title: 'Symptoms', sub: 'VPN drops 30 s after login' },
  { title: 'Root cause', sub: 'Expired VPN client profile' },
  { title: 'Steps', sub: 'Remove profile, reconnect' },
  { title: 'Evidence', sub: 'Resolved ticket DP-164' },
];
const CY = [120, 265, 410, 555];

/** Left and right side faces of an isometric plate centred at y = cy (x = 290, 300 × 140, 12 deep). */
function sides(cy: number) {
  const left = `99.5,${cy - 40} 359.3,${cy + 110} 359.3,${cy + 122} 99.5,${cy - 28}`;
  const right = `359.3,${cy + 110} 480.5,${cy + 40} 480.5,${cy + 52} 359.3,${cy + 122}`;
  return { left, right };
}

/** Fig. 1: a Solution taken apart into Symptoms, Root cause, Steps and Evidence (STORY-012). */
export function SolutionFigure() {
  const id = useId();
  const h1 = `${id}-h1`;
  const h2 = `${id}-h2`;
  const h3 = `${id}-h3`;
  const plate = (i: number) => ({ '--i': i }) as CSSProperties;

  return (
    <figure className={`${s.fig} ${f.solution}`} aria-labelledby={`${id}-cap`}>
      <svg viewBox="0 0 760 700" role="img" aria-labelledby={`${id}-t`}>
        <title id={`${id}-t`}>
          A Solution taken apart into Symptoms, Root cause, Steps and the resolved ticket DP-164,
          with a Reviewed stamp on top
        </title>
        <defs>
          <pattern
            id={h1}
            width="5"
            height="5"
            patternUnits="userSpaceOnUse"
            patternTransform="rotate(45)"
          >
            <line className={s.hatchLine} x1="0" y1="0" x2="0" y2="5" strokeWidth="1.1" />
          </pattern>
          <pattern
            id={h2}
            width="7"
            height="7"
            patternUnits="userSpaceOnUse"
            patternTransform="rotate(-45)"
          >
            <line className={s.hatchLine} x1="0" y1="0" x2="0" y2="7" strokeWidth="0.8" />
          </pattern>
          <pattern
            id={h3}
            width="6"
            height="6"
            patternUnits="userSpaceOnUse"
            patternTransform="rotate(45)"
          >
            <line className={s.hatchBlue} x1="0" y1="0" x2="0" y2="6" strokeWidth="1" />
          </pattern>
        </defs>

        <path className={s.lnDash} d="M99.5 92V527M480.5 172V607M359.3 242V677" />

        {[3, 2, 1, 0].map((i) => {
          const cy = CY[i] ?? 0;
          const { left, right } = sides(cy);
          return (
            <g key={i} className={f.plate} style={plate(i)}>
              <polygon className={s.side} points={left} fill={`url(#${h1})`} />
              <polygon className={s.side} points={right} fill={`url(#${h2})`} />
              <g transform={`matrix(0.866 0.5 -0.866 0.5 290 ${cy})`}>
                <rect className={s.face} x="-150" y="-70" width="300" height="140" />
                <PlateContent index={i} hatch={h3} />
              </g>
            </g>
          );
        })}

        {PARTS.map((part, i) => {
          const y = (CY[i] ?? 0) + 65;
          return (
            <g key={part.title}>
              <path className={s.leader} d={`M350.6 ${y} H 548`} />
              <circle className={s.dot} cx="350.6" cy={y} r="3.5" />
              <circle className={s.dot} cx="566" cy={y} r="14" />
              <text className={s.calloutNo} x="566" y={y}>
                {i + 1}
              </text>
              <text className={`${s.calloutTitle} ${f.calloutText}`} x="590" y={y - 4}>
                {part.title}
              </text>
              <text className={`${s.calloutSub} ${f.calloutText}`} x="590" y={y + 14}>
                {part.sub}
              </text>
            </g>
          );
        })}
      </svg>
      <ol className={f.legend} aria-hidden="true">
        {PARTS.map((part, i) => (
          <li key={part.title}>
            <b>{i + 1}</b>
            <span>
              <strong>{part.title}.</strong> {part.sub}
            </span>
          </li>
        ))}
      </ol>
      <figcaption id={`${id}-cap`} className={s.caption}>
        A Solution, taken apart. Every one is written from a real ticket and reviewed before anyone
        can reuse it.
        <span className={s.demo}>Demo data</span>
      </figcaption>
    </figure>
  );
}

function PlateContent({ index, hatch }: { index: number; hatch: string }) {
  if (index === 0)
    return (
      <>
        <text className={s.svgHead} x="-132" y="-36">
          SYMPTOMS
        </text>
        <path className={s.lnThin} d="M-132 -14H96M-132 2H118M-132 18H60" />
        <g transform="rotate(-7 70 40)">
          <rect className={s.stamp} x="18" y="26" width="112" height="34" rx="3" />
          <rect className={s.stampInner} x="22" y="30" width="104" height="26" rx="2" />
          <text className={s.stampText} x="74" y="48" textAnchor="middle">
            REVIEWED
          </text>
        </g>
      </>
    );
  if (index === 1)
    return (
      <>
        <text className={s.svgHead} x="-132" y="-8">
          ROOT CAUSE
        </text>
        <rect
          x="-132"
          y="8"
          width="250"
          height="40"
          fill={`url(#${hatch})`}
          className={s.stampInner}
        />
        <path className={s.lnThin} d="M-132 62H70" />
      </>
    );
  if (index === 2)
    return (
      <>
        <text className={s.svgHead} x="-132" y="-8">
          STEPS
        </text>
        <g className={s.lnThin}>
          <circle cx="-124" cy="14" r="6" />
          <circle cx="-124" cy="34" r="6" />
          <circle cx="-124" cy="54" r="6" />
        </g>
        <path className={s.lnThin} d="M-108 14H90M-108 34H112M-108 54H60" />
        <path className={s.tick} d="M-127 14l2.5 2.5 4.5-5M-127 34l2.5 2.5 4.5-5" />
      </>
    );
  return (
    <>
      <rect x="-150" y="-70" width="300" height="22" fill={`url(#${hatch})`} className={s.side} />
      <rect className={s.blueFill} x="-132" y="-26" width="18" height="18" rx="2" />
      <text className={s.svgHead} x="-106" y="-12">
        DP-164
      </text>
      <rect className={s.faceTint} x="68" y="-25" width="64" height="16" rx="2" />
      <text className={s.svgText} x="74" y="-13">
        RESOLVED
      </text>
      <path className={s.lnThin} d="M-132 10H118M-132 26H90M-132 42H104M-132 58H40" />
    </>
  );
}
