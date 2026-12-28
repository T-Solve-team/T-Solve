/** 1.2.1 My Profile — SRS III.1.2.1 */
import { useSession } from '@/shared/auth';
import { LoadingState } from '@/shared/ui';
import { AccountSection } from '../components/AccountSection';
import styles from '../components/MyProfile.module.css';
import { ProjectsSection } from '../components/ProjectsSection';
import { SpacesSection } from '../components/SpacesSection';
import { useMyViewableSpaces } from '../hooks/useMyViewableSpaces';

export function MyProfilePage() {
  const { session } = useSession();
  const viewable = useMyViewableSpaces();
  if (!session) return <LoadingState />;
  return (
    <div className={styles.columns}>
      <div className={styles.main}>
        <AccountSection session={session} />
        <ProjectsSection projects={session.projects} />
      </div>
      <div className={styles.side}>
        <SpacesSection
          managed={session.managedSpaces}
          viewable={{
            spaces: viewable.data,
            loading: viewable.isPending,
            error: viewable.error,
          }}
        />
      </div>
    </div>
  );
}

export default MyProfilePage;
