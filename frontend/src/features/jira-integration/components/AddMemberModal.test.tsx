import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Button } from 'antd';
import { http, HttpResponse } from 'msw';
import { useState } from 'react';
import { server } from '@/mocks/server';
import { useListProjectMembers } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { useSession } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { ITSUP_ID } from '../mocks/data';
import { AddMemberModal } from './AddMemberModal';
import { MembersTable } from './MembersTable';

/** Retired popup harness kept passing until Task 26 removes AddMemberModal. */
function AddMemberHarness({ projectId }: { projectId: string }) {
  const [isOpen, setOpen] = useState(false);
  const members = useListProjectMembers(projectId);
  useSession(); // the global 401 handler acts only while a session is loaded (BUG-124)
  return (
    <>
      <Button onClick={() => setOpen(true)}>Add member</Button>
      {members.data && <MembersTable members={members.data} />}
      {isOpen && <AddMemberModal projectId={projectId} onClose={() => setOpen(false)} />}
    </>
  );
}

/** Records the `q` of every candidate request and every add request of this test. */
function recordRequests() {
  const searches: string[] = [];
  const adds: unknown[] = [];
  server.events.on('request:start', ({ request }) => {
    const url = new URL(request.url);
    if (url.pathname.endsWith('/member-candidates')) searches.push(url.searchParams.get('q') ?? '');
    if (url.pathname.endsWith('/members') && request.method === 'POST') adds.push(url.pathname);
  });
  return { searches, adds };
}

async function openPopup() {
  const user = userEvent.setup();
  const { queryClient } = renderWithProviders(<AddMemberHarness projectId={ITSUP_ID} />, {
    role: 'PROJECT_MANAGER',
  });
  await user.click(await screen.findByRole('button', { name: 'Add member' }, { timeout: 5000 }));
  const dialog = await screen.findByRole('dialog', { name: 'Add member' });
  // The popup opens on "From Jira" (AC-011.6); these tests are about the Search tab (AC-002.10).
  await user.click(within(dialog).getByRole('tab', { name: 'Search' }));
  await within(dialog).findByRole('row', { name: /Phạm Quốc Bảo/ });
  return { user, dialog, queryClient };
}

/** After a 409 the "From Jira" list is reloaded too (AC-011.11): here it no longer offers anyone. */
function noLongerOfferedFromJira() {
  server.use(
    http.get('*/api/v1/projects/:projectId/jira-roles/:roleId/people', () =>
      HttpResponse.json({ people: [], groups: [] }),
    ),
  );
}

const addButton = (dialog: HTMLElement) => within(dialog).getByRole('button', { name: 'Add' });

describe('AddMemberModal', () => {
  afterEach(() => server.events.removeAllListeners());

  it('shows only the MSG07 dialog when adding a member answers 401 (BUG-124)', async () => {
    server.use(http.post('*/api/v1/projects/:projectId/members', () => problem(401)));
    const { user, dialog: form, queryClient } = await openPopup();
    await user.click(within(form).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    await user.click(addButton(form));
    await screen.findAllByText(msg('MSG07'));
    try {
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(
        screen.getAllByRole('dialog').filter((el) => el.textContent?.includes(msg('MSG07'))),
      ).toHaveLength(1);
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
      expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    } finally {
      const expired = screen
        .queryAllByRole('dialog')
        .find((el) => el.textContent?.includes(msg('MSG07')));
      if (expired) await user.click(within(expired).getByRole('button', { name: 'OK' }));
    }
  });

  it('AC-002.10 AC-002.11 retries a failed list, searches 300 ms after the last keystroke, submits nothing on Enter and shows MSG04 for no match', async () => {
    server.use(
      http.get('*/api/v1/projects/:projectId/member-candidates', () => problem(500), {
        once: true,
      }),
    );
    const requests = recordRequests();
    const user = userEvent.setup();
    renderWithProviders(<AddMemberHarness projectId={ITSUP_ID} />, { role: 'PROJECT_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Add member' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Add member' });
    await user.click(within(dialog).getByRole('tab', { name: 'Search' }));
    await user.click(await within(dialog).findByRole('button', { name: 'Try again' }));
    await within(dialog).findByRole('row', { name: /Phạm Quốc Bảo/ });
    expect(within(dialog).queryByRole('row', { name: /Trần Thị Lan/ })).not.toBeInTheDocument();
    const box = within(dialog).getByRole('textbox', { name: 'Search by name or email' });
    await user.type(box, 'mai{Enter}');
    // The 300 ms debounce plus the request fit in the shared 5 s wait (src/test/setup.ts, BUG-417).
    await waitFor(() =>
      expect(within(dialog).queryByRole('row', { name: /Phạm Quốc Bảo/ })).not.toBeInTheDocument(),
    );
    expect(within(dialog).getByRole('row', { name: /Ngô Thị Mai/ })).toBeInTheDocument();
    expect(requests.searches).toEqual(['', '', 'mai']);
    expect(requests.adds).toEqual([]);
    await user.clear(box);
    await user.type(box, 'zzz');
    expect(await within(dialog).findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-002.12 disables Add while no candidate is selected and while the add runs, and ignores Cancel meanwhile', async () => {
    let release = () => {};
    server.use(
      http.post(
        '*/api/v1/projects/:projectId/members',
        () =>
          new Promise<Response>((resolve) => {
            release = () => resolve(problem(500));
          }),
      ),
    );
    const { user, dialog } = await openPopup();
    expect(addButton(dialog)).toBeDisabled();
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    expect(addButton(dialog)).toBeEnabled();
    await user.click(addButton(dialog));
    await waitFor(() => expect(addButton(dialog)).toBeDisabled());
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.keyboard('{Escape}');
    expect(screen.getByRole('dialog', { name: 'Add member' })).toBeInTheDocument();
    release();
    await waitFor(() => expect(addButton(dialog)).toBeEnabled());
  });

  it('AC-002.13 closes the popup, shows MSG05 and the returned member list after a 201', async () => {
    const { user, dialog } = await openPopup();
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Ngô Thị Mai' }));
    await user.click(addButton(dialog));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Add member' })).not.toBeInTheDocument(),
    );
    const table = screen.getByRole('table', { name: 'Members' });
    expect(within(table).getByRole('row', { name: /Phạm Quốc Bảo/ })).toBeInTheDocument();
    expect(within(table).getByRole('row', { name: /Ngô Thị Mai/ })).toBeInTheDocument();
  });

  it('AC-002.14 keeps the popup open on 409 with MSG06, reloads the candidates and drops a selected person no longer listed', async () => {
    server.use(http.post('*/api/v1/projects/:projectId/members', () => problem(409, 'MSG06')));
    const { user, dialog } = await openPopup();
    const requests = recordRequests();
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Ngô Thị Mai' }));
    noLongerOfferedFromJira();
    server.use(
      http.get('*/api/v1/projects/:projectId/member-candidates', () =>
        HttpResponse.json([
          {
            userId: '00000000-0000-4000-8000-000000000302',
            fullName: 'Ngô Thị Mai',
            email: 'mai.ngo@company.example',
          },
        ]),
      ),
    );
    await user.click(addButton(dialog));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() =>
      expect(
        within(dialog).queryByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }),
      ).not.toBeInTheDocument(),
    );
    expect(requests.searches).toEqual(['']);
    expect(screen.getByRole('dialog', { name: 'Add member' })).toBeInTheDocument();
    expect(within(dialog).getByRole('checkbox', { name: 'Select Ngô Thị Mai' })).toBeChecked();
    expect(addButton(dialog)).toBeEnabled();
    // Only Mai is sent on the next try.
    const sent: unknown[] = [];
    server.use(
      http.post('*/api/v1/projects/:projectId/members', async ({ request }) => {
        sent.push(await request.json());
        return problem(409, 'MSG06');
      }),
    );
    await user.click(addButton(dialog));
    await waitFor(() =>
      expect(sent).toEqual([{ userIds: ['00000000-0000-4000-8000-000000000302'] }]),
    );
  });

  it('AC-002.14 disables Add when the 409 reload lists none of the selected people', async () => {
    server.use(http.post('*/api/v1/projects/:projectId/members', () => problem(409, 'MSG06')));
    const { user, dialog } = await openPopup();
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    noLongerOfferedFromJira();
    server.use(
      http.get('*/api/v1/projects/:projectId/member-candidates', () => HttpResponse.json([])),
    );
    await user.click(addButton(dialog));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(addButton(dialog)).toBeDisabled());
  });

  it('AC-002.15 sends no add request and changes nothing on Cancel or close', async () => {
    const requests = recordRequests();
    const { user, dialog } = await openPopup();
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Add member' })).not.toBeInTheDocument(),
    );
    await user.click(screen.getByRole('button', { name: 'Add member' }));
    const reopened = await screen.findByRole('dialog', { name: 'Add member' });
    await user.click(within(reopened).getByRole('tab', { name: 'Search' }));
    await within(reopened).findByRole('row', { name: /Phạm Quốc Bảo/ });
    await user.click(within(reopened).getByRole('checkbox', { name: 'Select Phạm Quốc Bảo' }));
    await user.click(within(reopened).getByRole('button', { name: 'Close' }));
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Add member' })).not.toBeInTheDocument(),
    );
    expect(requests.adds).toEqual([]);
    const table = screen.getByRole('table', { name: 'Members' });
    expect(within(table).queryByRole('row', { name: /Phạm Quốc Bảo/ })).not.toBeInTheDocument();
  });
});
