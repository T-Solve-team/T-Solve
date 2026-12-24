import { ArrowLeftOutlined } from '@ant-design/icons';
import type { MouseEvent } from 'react';
import { Link, useNavigate } from 'react-router';

type BackLinkProps = {
  /** Where to go when the page was opened directly (an email link, a new tab). */
  fallback: string;
};

/** Back to the page the user came from, with its filters and paging. */
export function BackLink({ fallback }: BackLinkProps) {
  const navigate = useNavigate();

  function handleClick(event: MouseEvent) {
    // React Router counts the entries of this tab in `idx`; 0 means that nothing of the app is behind this page.
    const index = (window.history.state as { idx?: number } | null)?.idx ?? 0;
    if (index === 0 || event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    void navigate(-1);
  }

  return (
    <Link to={fallback} onClick={handleClick}>
      <ArrowLeftOutlined aria-hidden /> Back
    </Link>
  );
}
