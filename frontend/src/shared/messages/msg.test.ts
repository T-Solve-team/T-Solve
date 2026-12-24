import { TRACKER_NAME } from '@/shared/config/tracker';
import { msg } from './msg';

describe('msg', () => {
  it('AC-006.4 AC-006.5 AC-006.6 fills tracker_name, replaces named placeholders and keeps missing ones', () => {
    expect(TRACKER_NAME).toBe('Jira');
    expect(msg('MSG17')).toBe(
      'Changes requested. The author will see your comment in Jira and receive it by email if their Account is Active.',
    );
    expect(msg('MSG17', { tracker_name: 'GitLab' })).toContain('your comment in GitLab');
    expect(msg('MSG14', { count: 3 })).toBe('3 ticket(s) approved and published.');
    expect(msg('MSG02', { field_name: 'Reason', max_length: 1000 })).toBe(
      'Reason must not exceed 1000 characters.',
    );
    expect(msg('MSG14')).toBe('{count} ticket(s) approved and published.');
  });
});
