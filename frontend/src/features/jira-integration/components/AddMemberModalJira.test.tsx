import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Button } from 'antd';
import { http, HttpResponse } from 'msw';
import { useState } from 'react';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { ITSUP_ID } from '../mocks/data';
import { AddMemberModal } from './AddMemberModal';
import { JIRA_TAB_TEXTS } from './jiraTabTexts';

/** Retired popup harness kept passing until Task 26 removes AddMemberModal. */
function AddMemberHarness() {
  const [isOpen, setOpen] = useState(false);
  return (
    <>
      <Button onClick={() => setOpen(true)}>Add member</Button>
      {isOpen && <AddMemberModal projectId={ITSUP_ID} onClose={() => setOpen(false)} />}
    </>
  );
}

const BAO = '00000000-0000-4000-8000-000000000301';
const MAI = '00000000-0000-4000-8000-000000000302';

async function openPopup() {
  const user = userEvent.setup();
  renderWithProviders(<AddMemberHarness />, { role: 'PROJECT_MANAGER' });
  await user.click(await screen.findByRole('button', { name: 'Add member' }, { timeout: 5000 }));
  const dialog = await screen.findByRole('dialog', { name: 'Add member' });
  await within(dialog).findByRole('row', { name: /Bảo Phạm/ });
  return { user, dialog };
}

/** Records the body of every add request of this test. */
function recordAdds() {
  const adds: unknown[] = [];
  server.events.on('request:start', async ({ request }) => {
    const url = new URL(request.url);
    if (url.pathname.endsWith('/members') && request.method === 'POST') {
      adds.push(await request.clone().json());
    }
  });
  return adds;
}

describe('AddMemberModal — From Jira', () => {
  afterEach(() => server.events.removeAllListeners());

  it('AC-011.6 AC-011.8 AC-011.9 opens on From Jira next to Search, names the groups and lets only addable people be ticked', async () => {
    const { dialog } = await openPopup();

    expect(within(dialog).getByRole('tab', { name: 'From Jira' })).toHaveAttribute(
      'aria-selected',
      'true',
    );
    expect(within(dialog).getByRole('tab', { name: 'Search' })).toBeInTheDocument();
    expect(
      within(dialog).getByText(JIRA_TAB_TEXTS.groups(['it-support-team'])),
    ).toBeInTheDocument();
    expect(within(dialog).getByRole('checkbox', { name: 'Select Bảo Phạm' })).toBeEnabled();
    const lan = within(dialog).getByRole('row', { name: /Lan Trần/ });
    expect(within(lan).getByText(JIRA_TAB_TEXTS.reasons.ALREADY_MEMBER)).toBeInTheDocument();
    expect(within(lan).getByRole('checkbox')).toBeDisabled();
    const guest = within(dialog).getByRole('row', { name: /Guest Contractor/ });
    expect(within(guest).getByText(JIRA_TAB_TEXTS.reasons.NOT_LINKED)).toBeInTheDocument();
    expect(within(guest).getByRole('checkbox')).toBeDisabled();
  });

  it('AC-011.7 selects the Member role and loads another role when it is chosen', async () => {
    const { user, dialog } = await openPopup();

    expect(within(dialog).getByText('Member')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('combobox', { name: 'Jira role' }));
    await user.click(await screen.findByTitle('Administrator'));

    expect(await within(dialog).findByRole('row', { name: /Quân Admin/ })).toBeInTheDocument();
  });

  it('AC-011.8 shows the email of an addable person who has no full name', async () => {
    server.use(
      http.get('*/api/v1/projects/:projectId/jira-roles/:roleId/people', () =>
        HttpResponse.json({
          people: [
            {
              jiraAccountId: 'acc-nameless',
              displayName: 'Bảo Phạm',
              status: 'ADDABLE',
              userId: BAO,
              fullName: null,
              email: 'bao.pham@company.example',
            },
          ],
          groups: [],
        }),
      ),
    );
    const { dialog } = await openPopup();
    const row = within(dialog).getByRole('row', { name: /Bảo Phạm/ });
    expect(within(row).getByText('bao.pham@company.example')).toBeInTheDocument();
  });

  it('AC-011.10 shows MSG04 when the project has no Jira role to suggest from', async () => {
    server.use(http.get('*/api/v1/projects/:projectId/jira-roles', () => HttpResponse.json([])));
    const user = userEvent.setup();
    renderWithProviders(<AddMemberHarness />, { role: 'PROJECT_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Add member' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Add member' });

    expect(await within(dialog).findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-011.10 says suggestions are not available and keeps the Search tab working', async () => {
    server.use(http.get('*/api/v1/projects/:projectId/jira-roles', () => problem(503, 'MSG06')));
    const user = userEvent.setup();
    renderWithProviders(<AddMemberHarness />, { role: 'PROJECT_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Add member' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Add member' });

    expect(await within(dialog).findByText(JIRA_TAB_TEXTS.notAvailable)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('tab', { name: 'Search' }));
    expect(await within(dialog).findByRole('row', { name: /Phạm Quốc Bảo/ })).toBeInTheDocument();
  });

  it('AC-011.6 AC-011.11 adds the people ticked on both tabs in one request', async () => {
    const adds = recordAdds();
    const { user, dialog } = await openPopup();

    // Ticking on From Jira keeps the person already ticked on Search.
    await user.click(within(dialog).getByRole('tab', { name: 'Search' }));
    await user.click(await within(dialog).findByRole('checkbox', { name: 'Select Ngô Thị Mai' }));
    await user.click(within(dialog).getByRole('tab', { name: 'From Jira' }));
    await user.click(within(dialog).getByRole('checkbox', { name: 'Select Bảo Phạm' }));
    expect(within(dialog).getByRole('checkbox', { name: 'Select Bảo Phạm' })).toBeChecked();
    await user.click(within(dialog).getByRole('button', { name: 'Add' }));

    await waitFor(() => expect(adds).toHaveLength(1));
    expect([...(adds[0] as { userIds: string[] }).userIds].sort()).toEqual([BAO, MAI].sort());
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
  });
});
