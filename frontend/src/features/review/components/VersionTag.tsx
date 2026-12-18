import { Link } from 'react-router';
import { paths } from '@/shared/routing';
import styles from './VersionTag.module.css';

type VersionTagProps = {
  version: number;
  replacesTicketId?: string | null;
};

/** Version badge ("v2") and link to the replaced version for Update Tickets (STORY-016, AC-016.6). */
export function VersionTag({ version, replacesTicketId }: VersionTagProps) {
  const previousLabel = version > 1 ? `Replaces v${version - 1}` : 'Previous version';
  return (
    <span className={styles.root}>
      <span className={styles.badge}>v{version}</span>
      {replacesTicketId && (
        <Link className={styles.link} to={paths.ticketDetail(replacesTicketId)}>
          {previousLabel}
        </Link>
      )}
    </span>
  );
}
