import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { ITNET_ID, ITSUP_ID, WAIT_ID } from '../mocks/data';
import { setMembersSource } from '../mocks/handlers';

async function openMembers(projectId: string, role: 'PROJECT_MANAGER' | 'ADMIN') {
  renderApp(paths.projectDetail(projectId), { role });
  return screen.findByRole('table', { name: 'Members' }, { timeout: 5000 });
}

async function openPopup(user: ReturnType<typeof userEvent.setup>) {
  await user.click(screen.getByRole('button', { name: 'Add member' }));
  return within(await screen.findByRole('dialog', { name: 'Add Member' }));
}

describe('Members chosen in T-Solve (STORY-023)', () => {
  beforeAll(async () => {
    await import('../pages/ProjectDetailPage');
  });

  beforeEach(() => setMembersSource('T_SOLVE'));

  it('AC-023.16 AC-023.17 lets an Admin search, add a Resolver and see MSG05 with the new list', async () => {
    const user = userEvent.setup();
    await openMembers(ITSUP_ID, 'ADMIN');
    expect(screen.queryByText('From Jira')).not.toBeInTheDocument();

    const popup = await openPopup(user);
    expect(popup.getByRole('radio', { name: 'Resolver' })).toBeChecked();
    expect(popup.getByRole('button', { name: 'Add' })).toBeDisabled();
    await popup.findByRole('checkbox', { name: 'Select Võ Thanh Tâm' });
    // Without a linked Jira account, so not offered as a Resolver (AC-023.2).
    expect(popup.queryByText('Ngô Thị Mai')).not.toBeInTheDocument();

    await user.type(popup.getByRole('textbox', { name: 'Search by name or email' }), 'nobody');
    expect(await popup.findByText(msg('MSG04'))).toBeInTheDocument();
    await user.clear(popup.getByRole('textbox', { name: 'Search by name or email' }));
    await user.click(await popup.findByRole('checkbox', { name: 'Select Võ Thanh Tâm' }));
    await user.click(popup.getByRole('button', { name: 'Add' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    const table = screen.getByRole('table', { name: 'Members' });
    expect(within(table).getByRole('row', { name: /Võ Thanh Tâm.*Member/ })).toBeInTheDocument();
  });

  it('AC-023.16 clears the selection when the role changes, because the candidates differ', async () => {
    const user = userEvent.setup();
    await openMembers(ITSUP_ID, 'ADMIN');
    const popup = await openPopup(user);
    await user.click(await popup.findByRole('checkbox', { name: 'Select Võ Thanh Tâm' }));
    expect(popup.getByRole('button', { name: 'Add' })).toBeEnabled();

    await user.click(popup.getByRole('radio', { name: 'Project Manager' }));
    expect(popup.getByRole('button', { name: 'Add' })).toBeDisabled();
    expect(await popup.findByRole('checkbox', { name: 'Select Ngô Thị Mai' })).toBeInTheDocument();
  });

  it('AC-023.16 offers a Project Manager the role Resolver only and Remove on Resolvers only', async () => {
    const user = userEvent.setup();
    const table = await openMembers(ITSUP_ID, 'PROJECT_MANAGER');
    expect(within(table).getByRole('button', { name: 'Remove Trần Thị Lan' })).toBeInTheDocument();
    expect(
      within(table).queryByRole('button', { name: 'Remove Đỗ Minh Quân' }),
    ).not.toBeInTheDocument();
    const popup = await openPopup(user);
    expect(popup.getAllByRole('radio')).toHaveLength(1);
  });

  it('AC-023.17 keeps the popup, its selection and the list when the add fails', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('*/api/v1/projects/:projectId/members', () => problem(409, 'MSG_NEW_PI_13')),
    );
    const table = await openMembers(ITSUP_ID, 'ADMIN');
    const popup = await openPopup(user);
    await user.click(await popup.findByRole('checkbox', { name: 'Select Võ Thanh Tâm' }));
    await user.click(popup.getByRole('button', { name: 'Add' }));

    expect(await screen.findByText(msg('MSG_NEW_PI_13'))).toBeInTheDocument();
    expect(popup.getByRole('checkbox', { name: 'Select Võ Thanh Tâm' })).toBeChecked();
    expect(within(table).queryByText('Võ Thanh Tâm')).not.toBeInTheDocument();
  });

  it('AC-023.17 asks with MSG55 before a Resolver is removed', async () => {
    const user = userEvent.setup();
    const table = await openMembers(ITSUP_ID, 'ADMIN');
    await user.click(within(table).getByRole('button', { name: 'Remove Trần Thị Lan' }));
    const question = within(await screen.findByRole('dialog'));
    expect(
      question.getByText(msg('MSG55', { user_name: 'Trần Thị Lan', project_key: 'ITSUP' })),
    ).toBeInTheDocument();
    await user.click(question.getByRole('button', { name: 'Remove' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(within(table).queryByText('Trần Thị Lan')).not.toBeInTheDocument());
  });

  it('AC-023.8 AC-023.17 says why the only Project Manager stays', async () => {
    const user = userEvent.setup();
    const table = await openMembers(ITSUP_ID, 'ADMIN');
    await user.click(within(table).getByRole('button', { name: 'Remove Đỗ Minh Quân' }));
    const question = within(await screen.findByRole('dialog'));
    expect(
      question.getByText(msg('MSG_NEW_PI_14', { user_name: 'Đỗ Minh Quân', project_key: 'ITSUP' })),
    ).toBeInTheDocument();
    await user.click(question.getByRole('button', { name: 'Remove' }));

    expect(
      await screen.findByText(msg('MSG_NEW_PI_12', { project_key: 'ITSUP' })),
    ).toBeInTheDocument();
    expect(within(table).getByText('Đỗ Minh Quân')).toBeInTheDocument();
  });

  it('AC-023.16 shows no action on a Removed Project', async () => {
    const table = await openMembers(ITNET_ID, 'ADMIN');
    expect(screen.queryByRole('button', { name: 'Add member' })).not.toBeInTheDocument();
    expect(within(table).queryByRole('button', { name: /Remove/ })).not.toBeInTheDocument();
  });

  it('AC-015.6 points a Project without a Project Manager to the Members tab', async () => {
    await openMembers(WAIT_ID, 'ADMIN');
    expect(screen.getByText(msg('MSG_NEW_PI_11'))).toBeInTheDocument();
  });
});
