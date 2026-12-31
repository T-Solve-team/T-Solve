/** Help — the user guides of the signed-in user's roles (fe-foundation STORY-014). */
import { Flex, FloatButton, Tabs, Typography } from 'antd';
import { Fragment, useEffect, useRef, type ReactNode } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router';
import { useSession } from '@/shared/auth';
import { paths } from '@/shared/routing';
import { EmptyState } from '@/shared/ui';
import { guidesFor, guideText } from '../lib/guides';
import { parseGuide, type Block } from '../lib/markdown';
import styles from './HelpPage.module.css';

const INLINE = /\*\*(.+?)\*\*|\[(.+?)\]\((.+?)\)/g;

/** "resolver.md#anchor" and "#anchor" → the same place inside Help. */
function helpLink(href: string, guideId: string): string {
  const [file = '', anchor] = href.split('#');
  const path = paths.help(file.replace(/\.md$/, '') || guideId);
  return anchor ? `${path}#${anchor}` : path;
}

function inline(text: string, guideId: string): ReactNode[] {
  const parts: ReactNode[] = [];
  let end = 0;
  for (const match of text.matchAll(INLINE)) {
    const [whole, bold, label, href] = match;
    parts.push(text.slice(end, match.index));
    parts.push(
      bold !== undefined ? (
        <strong key={match.index}>{bold}</strong>
      ) : (
        <Link key={match.index} to={helpLink(href ?? '', guideId)}>
          {label}
        </Link>
      ),
    );
    end = match.index + whole.length;
  }
  parts.push(text.slice(end));
  return parts;
}

function GuideBlock({ block, guideId }: { block: Block; guideId: string }) {
  switch (block.kind) {
    case 'heading':
      // The page title is the h1; a guide starts one level below it.
      return (
        <Typography.Title
          level={block.level === 1 ? 2 : 3}
          id={block.id}
          tabIndex={-1}
          className={styles.heading}
        >
          {block.text}
        </Typography.Title>
      );
    case 'paragraph':
      return <Typography.Paragraph>{inline(block.text, guideId)}</Typography.Paragraph>;
    case 'list': {
      const items = block.items.map((item, index) => <li key={index}>{inline(item, guideId)}</li>);
      return block.ordered ? (
        <ol start={block.start} className={styles.list}>
          {items}
        </ol>
      ) : (
        <ul className={styles.list}>{items}</ul>
      );
    }
    case 'table':
      return (
        <div className={styles.tableFrame}>
          <table className={styles.table}>
            <thead>
              <tr>
                {block.header.map((cell, index) => (
                  <th key={index} scope="col">
                    {inline(cell, guideId)}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {block.rows.map((row, rowIndex) => (
                <tr key={rowIndex}>
                  {row.map((cell, index) => (
                    <td key={index}>{inline(cell, guideId)}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      );
  }
}

export function HelpPage() {
  const { session } = useSession();
  const { guide } = useParams();
  const { hash, key } = useLocation();
  const navigate = useNavigate();
  const roles = session?.roles ?? [];
  const guideId = guide ?? guidesFor(roles)[0]?.id ?? 'getting-started';
  const guides = guidesFor(roles, guideId);
  const text = guideText(guideId);
  const articleRef = useRef<HTMLElement>(null);

  function handleBackToTop() {
    articleRef.current?.querySelector('h2')?.focus({ preventScroll: true });
  }

  useEffect(() => {
    if (!hash) return;
    const target = document.getElementById(decodeURIComponent(hash.slice(1)));
    target?.scrollIntoView();
    target?.focus({ preventScroll: true });
  }, [hash, key, guideId]);

  return (
    <Flex vertical>
      <Tabs
        type="card"
        classNames={{ header: styles.header, item: styles.tab }}
        // An unknown guide still needs one tab the keyboard can reach; onTabClick also fires on that tab.
        activeKey={text === undefined ? guides[0]?.id : guideId}
        onTabClick={(id) => void navigate(paths.help(id))}
        items={guides.map(({ id, label }) => ({ key: id, label }))}
      />
      <div className={styles.frame}>
        {text === undefined ? (
          <EmptyState code="MSG04" />
        ) : (
          <article ref={articleRef} className={styles.article}>
            {parseGuide(text).map((block, index) => (
              <Fragment key={index}>
                <GuideBlock block={block} guideId={guideId} />
              </Fragment>
            ))}
            <FloatButton.BackTop
              aria-label="Back to top"
              className={styles.backTop}
              target={() => window}
              visibilityHeight={1}
              onClick={handleBackToTop}
            />
          </article>
        )}
      </div>
    </Flex>
  );
}

export default HelpPage;
