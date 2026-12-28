/** Layout of the signed-out pages (KAN-687): Login, Console sign-in and the Reporter's answer page. */
import { Flex, Typography } from 'antd';
import { Fragment, type ReactNode } from 'react';
import styles from './SignedOutLayout.module.css';

type SignedOutPageProps = { product: string; children: ReactNode };

/** The running header (mark and product name, not a link) above the page. */
export function SignedOutPage({ product, children }: SignedOutPageProps) {
  // Root is an antd component, so the --ant-* variables resolve for everything inside.
  return (
    <Flex vertical className={styles.page}>
      <header className={styles.header}>
        {/* The tab icon file holds the same drawing as LogoMark; an <img> is what AC-001.40 asks for. */}
        <img src="/favicon.svg" alt={product} className={styles.mark} />
        <span className={styles.product} aria-hidden="true">
          {product}
        </span>
      </header>
      {children}
    </Flex>
  );
}

type SignInPageProps = {
  product: string;
  title: string;
  /** Text of the sign-in error, if any; announced politely. */
  error?: string;
  /** The sign-in button. */
  children: ReactNode;
};

export function SignInPage({ product, title, error, children }: SignInPageProps) {
  return (
    <SignedOutPage product={product}>
      <main className={styles.split}>
        <div className={styles.plate}>
          <Typography.Title level={1} className={styles.display}>
            {title.split('T-Solve').map((part, index) => (
              <Fragment key={index}>
                {index > 0 && <span className={styles.nowrap}>T-Solve</span>}
                {part}
              </Fragment>
            ))}
          </Typography.Title>
          <Figure />
        </div>
        <div className={styles.sheet}>
          <Flex vertical gap="middle" className={styles.action}>
            {/* The first polite live region of the page; text only, never HTML (edge 39). */}
            <div aria-live="polite" className={styles.message}>
              {error ? <div className={styles.error}>{error}</div> : null}
            </div>
            {children}
          </Flex>
        </div>
      </main>
    </SignedOutPage>
  );
}

/** Decorative line drawing: three plates of the manual, lifted apart. */
function Figure() {
  const plate = (y: number, fill: string) => (
    <g transform={`translate(0 ${y})`}>
      <path d="M180 10 340 80 180 150 20 80Z" fill={fill} />
      <path d="M20 80v16l160 70 160-70V80M180 150v16" />
    </g>
  );
  return (
    <svg
      className={styles.figure}
      viewBox="0 0 360 310"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.5"
      strokeLinejoin="round"
      strokeLinecap="round"
      aria-hidden="true"
    >
      {plate(136, 'var(--ant-color-bg-container)')}
      {plate(68, 'var(--ant-color-info-bg)')}
      {plate(0, 'var(--ant-color-bg-container)')}
      <path d="M112 74l72-31M140 88l72-31M168 101l44-19" stroke="var(--ant-color-primary)" />
      <path d="M20 96v128M340 96v128" strokeDasharray="3 6" strokeWidth="1" />
    </svg>
  );
}
